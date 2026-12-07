import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;
import java.net.URLDecoder;
import java.util.Base64;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class Main {
    private static GameService game;
    private static Path frontendPath;

    public static void main(String[] args) throws Exception {
        String dataLocation = System.getenv("KAD_DATA_DIR");
        File dataDir = (dataLocation == null || dataLocation.isBlank())
            ? new File("data") : new File(dataLocation);
        if (!dataDir.exists() && !dataDir.mkdirs())
            throw new IOException("Could not create data directory: " + dataDir.getAbsolutePath());
        File universitySource = new File("data/universities.txt");
        File universityTarget = new File(dataDir, "universities.txt");
        if (!universityTarget.exists() && universitySource.exists())
            Files.copy(universitySource.toPath(), universityTarget.toPath());
        game = new GameService(dataDir);
        String frontendLocation = System.getenv("KAD_FRONTEND_DIR");
        frontendPath = new File(frontendLocation == null || frontendLocation.isBlank()
            ? "../frontend" : frontendLocation).toPath().toAbsolutePath().normalize();
        int port = 8080;
        String configuredPort = System.getenv("PORT");
        if (configuredPort == null || configuredPort.isBlank()) configuredPort = System.getenv("KAD_PORT");
        if (configuredPort != null && !configuredPort.isBlank()) {
            try { port = Integer.parseInt(configuredPort); }
            catch (NumberFormatException e) { throw new IllegalArgumentException("KAD_PORT must be a number."); }
        }
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Port must be between 1 and 65535.");

        // Bind to all network interfaces so other devices on the LAN can connect.
        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        server.createContext("/api/", Main::api);
        server.createContext("/", Main::staticFile);
        server.setExecutor(null);
        server.start();

        System.out.println("\nKad Universiti server is running.");
        System.out.println("On this computer: http://localhost:" + port);
        printNetworkAddresses(port);
        System.out.println("Keep this window open while people are playing.");
        System.out.println("Stop the server with Ctrl+C.\n");
    }

    private static void api(HttpExchange exchange) throws IOException {
        if (!authorized(exchange)) return;
        try {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            String params = method.equals("POST") ? readBody(exchange) : exchange.getRequestURI().getRawQuery();
            String player = value(params, "player");
            if (player == null || player.isEmpty()) player = "guest";
            String response;
            if (path.equals("/api/health") && method.equals("GET")) {
                response = "{\"status\":\"ok\",\"game\":\"Kad Universiti\"}";
            } else if (path.equals("/api/universities") && method.equals("GET")) {
                response = universitiesJson();
            } else if (path.equals("/api/state") && method.equals("GET")) {
                response = stateJson(game.getPlayer(player));
            } else if (path.equals("/api/players") && method.equals("GET")) {
                response = playersJson();
            } else if (path.equals("/api/trades") && method.equals("GET")) {
                response = tradesJson();
            } else if (path.equals("/api/player") && method.equals("POST")) {
                String name = value(params, "name");
                response = stateJson(game.createPlayer(name));
            } else if (path.equals("/api/draw") && method.equals("POST")) {
                int count = integer(value(params, "count"), 1);
                response = cardsJson(game.draw(player, count), game.getPlayer(player));
            } else if (path.equals("/api/free") && method.equals("POST")) {
                game.collectCredits(player);
                response = stateJson(game.getPlayer(player));
            } else if (path.equals("/api/trade") && method.equals("POST")) {
                game.postTrade(player, integer(value(params, "give"), -1), integer(value(params, "want"), -1));
                response = tradesJson();
            } else if (path.equals("/api/accept") && method.equals("POST")) {
                game.acceptTrade(player, integer(value(params, "id"), -1));
                response = tradesJson();
            } else if (path.equals("/api/cancel") && method.equals("POST")) {
                game.cancelTrade(player, integer(value(params, "id"), -1));
                response = tradesJson();
            } else {
                send(exchange, 404, "{\"error\":\"Endpoint not found.\"}");
                return;
            }
            send(exchange, 200, response);
        } catch (GameException e) {
            send(exchange, 400, "{\"error\":\"" + jsonEscape(e.getMessage()) + "\"}");
        } catch (Exception e) {
            send(exchange, 500, "{\"error\":\"Server error: " + jsonEscape(e.getMessage() == null ? "unknown" : e.getMessage()) + "\"}");
        }
    }

    private static String readBody(HttpExchange ex) throws IOException {
        return new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }
    private static String value(String query, String key) throws IOException {
        if (query == null) return null;
        String[] pairs = query.split("&");
        for (int i = 0; i < pairs.length; i++) {
            String[] part = pairs[i].split("=", 2);
            if (URLDecoder.decode(part[0], "UTF-8").equals(key))
                return part.length > 1 ? URLDecoder.decode(part[1], "UTF-8") : "";
        }
        return null;
    }
    private static int integer(String s, int fallback) {
        try { return Integer.parseInt(s); } catch (Exception e) { return fallback; }
    }
    private static String stateJson(Player p) {
        StringBuilder b = new StringBuilder("{\"username\":\"").append(jsonEscape(p.getUsername()))
            .append("\",\"credits\":").append(p.getCredits()).append(",\"pity\":").append(p.getPity())
            .append(",\"registered\":").append(p.isRegistered()).append(",\"owned\":[");
        for (int i = 0; i < p.getOwned().length; i++) {
            if (i > 0) b.append(",");
            b.append(p.getOwned()[i]);
        }
        return b.append("]}").toString();
    }
    private static String universitiesJson() {
        StringBuilder b = new StringBuilder("[");
        University[] all = game.getUniversities();
        for (int i = 0; i < game.getUniversityCount(); i++) {
            University u = all[i];
            if (i > 0) b.append(",");
            b.append("{\"id\":").append(u.getId()).append(",\"ab\":\"").append(jsonEscape(u.getAbbreviation()))
                .append("\",\"name\":\"").append(jsonEscape(u.getName())).append("\",\"city\":\"")
                .append(jsonEscape(u.getCity())).append("\",\"year\":\"").append(jsonEscape(u.getYear()))
                .append("\",\"type\":\"").append(jsonEscape(u.getType())).append("\",\"rarity\":\"")
                .append(u.getRarity()).append("\"}");
        }
        return b.append("]").toString();
    }
    private static String cardsJson(UniversityCard[] cards, Player p) {
        StringBuilder b = new StringBuilder("{\"state\":").append(stateJson(p)).append(",\"cards\":[");
        for (int i = 0; i < cards.length; i++) {
            UniversityCard c = cards[i];
            University u = c.getUniversity();
            if (i > 0) b.append(",");
            b.append("{\"id\":").append(u.getId()).append(",\"rarity\":\"").append(c.getRarity()).append("\"}");
        }
        return b.append("]}").toString();
    }
    private static String playersJson() {
        StringBuilder b = new StringBuilder("[");
        Player[] all = game.getPlayers();
        for (int i = 0; i < game.getPlayerCount(); i++) {
            if (i > 0) b.append(",");
            b.append("{\"username\":\"").append(jsonEscape(all[i].getUsername())).append("\",\"uniqueCards\":")
                .append(all[i].uniqueCards()).append("}");
        }
        return b.append("]").toString();
    }
    private static String tradesJson() {
        StringBuilder b = new StringBuilder("[");
        Trade[] all = game.getTrades();
        for (int i = 0; i < game.getTradeCount(); i++) {
            Trade t = all[i];
            if (i > 0) b.append(",");
            b.append("{\"id\":").append(t.getId()).append(",\"from\":\"").append(jsonEscape(t.getFrom()))
                .append("\",\"give\":").append(t.getGiveCard()).append(",\"want\":").append(t.getWantCard())
                .append(",\"status\":\"").append(t.getStatus()).append("\"}");
        }
        return b.append("]").toString();
    }
    private static String jsonEscape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }
    private static void printNetworkAddresses(int port) {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (!network.isUp() || network.isLoopback()) continue;
                Enumeration<InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof java.net.Inet4Address && !address.isLoopbackAddress())
                        System.out.println("On your Wi-Fi/LAN: http://" + address.getHostAddress() + ":" + port);
                }
            }
        } catch (Exception e) {
            System.out.println("Could not detect your LAN address. Run ipconfig to find your IPv4 address.");
        }
    }


    // Optional shared room password for private online deployments.
    // Render terminates HTTPS before forwarding requests to this application.
    private static boolean authorized(HttpExchange ex) throws IOException {
        if ("/api/health".equals(ex.getRequestURI().getPath())) return true;
        String expected = System.getenv("KAD_ROOM_PASSWORD");
        if (expected == null || expected.isBlank()) return true; // local development mode
        String header = ex.getRequestHeaders().getFirst("Authorization");
        if (header != null && header.startsWith("Basic ")) {
            try {
                String credentials = new String(Base64.getDecoder().decode(header.substring(6)), StandardCharsets.UTF_8);
                int separator = credentials.indexOf(':');
                if (separator >= 0) {
                    String password = credentials.substring(separator + 1);
                    if (MessageDigest.isEqual(password.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8)))
                        return true;
                }
            } catch (IllegalArgumentException ignored) {
                // Invalid Base64 credentials are treated as unauthorized.
            }
        }
        ex.getResponseHeaders().set("WWW-Authenticate", "Basic realm=\"Kad Universiti Private Game\", charset=\"UTF-8\"");
        byte[] body = "Private game. Enter the room password to continue.".getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        ex.sendResponseHeaders(401, body.length);
        try (OutputStream out = ex.getResponseBody()) { out.write(body); }
        return false;
    }

    private static void send(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) { out.write(bytes); }
    }
    private static void staticFile(HttpExchange ex) throws IOException {
        if (!authorized(ex)) return;
        String path = ex.getRequestURI().getPath();
        if (path.equals("/")) path = "/index.html";
        Path target = frontendPath.resolve(path.substring(1)).normalize();
        if (!target.startsWith(frontendPath) || !Files.exists(target) || Files.isDirectory(target)) {
            byte[] notFound = "Not found".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(404, notFound.length);
            try (OutputStream out = ex.getResponseBody()) { out.write(notFound); }
            return;
        }
        String type = target.toString().endsWith(".css") ? "text/css" :
            target.toString().endsWith(".js") ? "application/javascript" : "text/html";
        byte[] bytes = Files.readAllBytes(target);
        ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = ex.getResponseBody()) { out.write(bytes); }
    }
}
