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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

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
            } else if (path.equals("/api/ask") && method.equals("POST")) {
                int universityId = integer(value(params, "universityId"), -1);
                String question = value(params, "question");
                response = askUniversity(player, universityId, question);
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


    private static String askUniversity(String username, int universityId, String question) throws Exception {
        Player player = game.getPlayer(username);
        if (universityId < 0 || universityId >= game.getUniversityCount())
            throw new GameException("That university card does not exist.");
        if (player.countCard(universityId) < 1)
            throw new GameException("You can only ask about a university card you have collected.");
        if (question == null || question.isBlank())
            throw new GameException("Enter a question first.");
        if (question.length() > 10000)
            throw new GameException("Please keep your message under 10,000 characters.");

        String apiKey = System.getenv("OPENAI_API_KEY");
        if (apiKey == null || apiKey.isBlank())
            throw new IllegalStateException("The AI assistant is not configured yet. Add OPENAI_API_KEY in Render environment variables.");

        University u = game.getUniversities()[universityId];
        String input = "University card information (provided by the game):\n" +
            "Name: " + u.getName() + "\nAbbreviation: " + u.getAbbreviation() +
            "\nCity: " + u.getCity() + "\nEstablished: " + u.getYear() +
            "\nInstitution type: " + u.getType() + "\nCard rarity: " + u.getRarity() +
            "\n\nConversation and latest question:\n" + question;
        String model = System.getenv("OPENAI_MODEL");
        if (model == null || model.isBlank()) model = "gpt-5.4-mini";
        String body = "{\"model\":\"" + jsonEscape(model) + "\",\"instructions\":\"" +
            jsonEscape("You are the Kad Universiti university information assistant. Answer clearly and helpfully about the university in the card. Use the supplied card facts as context, but do not invent facts. If asked about current admission requirements, tuition fees, programmes, scholarships, accreditation or deadlines and you do not have reliable current information, say that it must be checked on the university's official website. Make clear when you are giving general guidance rather than confirmed university-specific facts. Keep answers suitable for university students.") +
            "\",\"input\":\"" + jsonEscape(input) + "\",\"store\":false}";

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create("https://api.openai.com/v1/responses"))
            .timeout(Duration.ofSeconds(90))
            .header("Authorization", "Bearer " + apiKey)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
            .build();
        HttpResponse<String> result = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (result.statusCode() < 200 || result.statusCode() >= 300) {
            System.err.println("OpenAI API returned HTTP " + result.statusCode() + ": " + result.body());
            throw new IllegalStateException(result.statusCode() == 401
                ? "The AI API key was rejected. Check OPENAI_API_KEY in Render."
                : "The AI service could not complete the request (HTTP " + result.statusCode() + "). Check your API billing and model settings.");
        }
        String answer = jsonStringValue(result.body(), "output_text");
        if (answer == null) answer = jsonStringValue(result.body(), "text");
        if (answer == null || answer.isBlank())
            throw new IllegalStateException("The AI service returned an empty answer. Please try again.");
        return "{\"answer\":\"" + jsonEscape(answer) + "\"}";
    }

    // Reads a JSON string value for a named property, including escaped characters.
    private static String jsonStringValue(String json, String key) {
        String marker = "\"" + key + "\"";
        int at = json.indexOf(marker);
        if (at < 0) return null;
        at = json.indexOf(':', at + marker.length());
        if (at < 0) return null;
        at++;
        while (at < json.length() && Character.isWhitespace(json.charAt(at))) at++;
        if (at >= json.length() || json.charAt(at) != '\"') return null;
        StringBuilder out = new StringBuilder();
        for (int i = at + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\"') return out.toString();
            if (c != '\\') { out.append(c); continue; }
            if (++i >= json.length()) return null;
            char escaped = json.charAt(i);
            switch (escaped) {
                case '\"': out.append('\"'); break;
                case '\\': out.append('\\'); break;
                case '/': out.append('/'); break;
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case 'n': out.append('\n'); break;
                case 'r': out.append('\r'); break;
                case 't': out.append('\t'); break;
                case 'u':
                    if (i + 4 >= json.length()) return null;
                    try { out.append((char)Integer.parseInt(json.substring(i + 1, i + 5), 16)); }
                    catch (NumberFormatException ex) { return null; }
                    i += 4; break;
                default: return null;
            }
        }
        return null;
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
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\b", "\\b").replace("\f", "\\f")
            .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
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
