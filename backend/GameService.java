import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Random;

public class GameService {
    private static final int MAX_PLAYERS = 200;
    private static final int MAX_TRADES = 1000;
    private static final int DRAW_COST = 160;
    private final University[] universities = new University[100];
    private int universityCount;
    private final Player[] players = new Player[MAX_PLAYERS];
    private int playerCount;
    private final Trade[] trades = new Trade[MAX_TRADES];
    private int tradeCount;
    private int nextTradeId = 1;
    private final Random random = new Random();
    private final File dataDirectory;

    public GameService(File dataDirectory) throws IOException {
        this.dataDirectory = dataDirectory;
        if (!dataDirectory.exists() && !dataDirectory.mkdirs())
            throw new IOException("Could not create the data directory.");
        loadUniversities();
        loadPlayers();
        loadTrades();
        if (findPlayer("guest") == null) {
            Player guest = new Player("guest", universityCount, 3200, 0, false);
            addPlayerToArray(guest);
            savePlayers();
        }
    }

    private void loadUniversities() throws IOException {
        File file = new File(dataDirectory, "universities.txt");
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                String[] a = line.split("\\|", -1);
                if (a.length != 6 || universityCount >= universities.length) continue;
                universities[universityCount] = new University(universityCount,
                    a[0], a[1], a[2], a[3], a[4], a[5]);
                universityCount++;
            }
        }
    }

    private void loadPlayers() throws IOException {
        File file = new File(dataDirectory, "players.txt");
        if (!file.exists()) return;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] a = line.split("\\|", -1);
                if (a.length < 4 || playerCount >= MAX_PLAYERS) continue;
                Player p = new Player(a[0], universityCount,
                    parseInt(a[1], 0), parseInt(a[2], 0), "true".equals(a[3]));
                if (a.length > 4) {
                    String[] cards = a[4].split(",");
                    for (int i = 0; i < cards.length && i < universityCount; i++)
                        p.getOwned()[i] = parseInt(cards[i], 0);
                }
                players[playerCount++] = p;
            }
        }
    }

    private void loadTrades() throws IOException {
        File file = new File(dataDirectory, "trades.txt");
        if (!file.exists()) return;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] a = line.split("\\|", -1);
                if (a.length != 5 || tradeCount >= MAX_TRADES) continue;
                int id = parseInt(a[0], 0);
                trades[tradeCount++] = new Trade(id, a[1], parseInt(a[2], -1),
                    parseInt(a[3], -1), a[4]);
                if (id >= nextTradeId) nextTradeId = id + 1;
            }
        }
    }

    private int parseInt(String value, int fallback) {
        try { return Integer.parseInt(value); } catch (NumberFormatException e) { return fallback; }
    }

    private void addPlayerToArray(Player p) throws IOException {
        if (playerCount >= MAX_PLAYERS) throw new IOException("Player limit reached.");
        players[playerCount++] = p;
    }

    private Player findPlayer(String username) {
        for (int i = 0; i < playerCount; i++)
            if (players[i].getUsername().equalsIgnoreCase(username)) return players[i];
        return null;
    }

    public synchronized Player getPlayer(String username) throws GameException {
        Player p = findPlayer(username);
        if (p == null) throw new InvalidInputException("Player not found. Create an account first.");
        return p;
    }

    public synchronized Player createPlayer(String username) throws GameException, IOException {
        if (username == null || !username.matches("[A-Za-z0-9_-]{3,16}"))
            throw new InvalidInputException("Use 3–16 letters, numbers, hyphens or underscores.");
        if (findPlayer(username) != null) throw new DuplicatePlayerException();
        if (playerCount >= MAX_PLAYERS) throw new InvalidInputException("The player limit has been reached.");
        Player p = new Player(username, universityCount, 3200, 0, true);
        addPlayerToArray(p);
        savePlayers();
        return p;
    }

    private UniversityCard makeCard(University u) {
        switch (u.getRarity()) {
            case "SSR": return new SSRCard(u);
            case "SR": return new SRCard(u);
            case "R": return new RCard(u);
            default: return new NCard(u);
        }
    }

    private UniversityCard pick(String rarity) {
        int count = 0;
        for (int i = 0; i < universityCount; i++)
            if (universities[i].getRarity().equals(rarity)) count++;
        if (count == 0) return makeCard(universities[0]);
        int target = random.nextInt(count);
        for (int i = 0; i < universityCount; i++)
            if (universities[i].getRarity().equals(rarity) && target-- == 0)
                return makeCard(universities[i]);
        return makeCard(universities[0]);
    }

    private UniversityCard roll(Player player) {
        if (player.getPity() >= 19) return pick("SSR");
        double x = random.nextDouble();
        if (x < 0.03) return pick("SSR");
        if (x < 0.15) return pick("SR");
        if (x < 0.50) return pick("R");
        return pick("N");
    }

    public synchronized UniversityCard[] draw(String username, int amount) throws GameException, IOException {
        if (amount != 1 && amount != 10) throw new InvalidInputException("Choose one draw or ten draws.");
        Player p = getPlayer(username);
        if (p.getCredits() < amount * DRAW_COST) throw new InsufficientCreditsException();
        p.spendCredits(amount * DRAW_COST);
        UniversityCard[] result = new UniversityCard[amount];
        boolean hasRare = false;
        for (int i = 0; i < amount; i++) {
            result[i] = roll(p);
            p.addCard(result[i].getUniversity().getId());
            if ("SSR".equals(result[i].getRarity()) || "SR".equals(result[i].getRarity())) hasRare = true;
            if ("SSR".equals(result[i].getRarity())) p.setPity(0);
            else p.setPity(p.getPity() + 1);
        }
        if (amount == 10 && !hasRare) {
            UniversityCard guaranteed = pick("SR");
            int oldId = result[9].getUniversity().getId();
            p.removeCard(oldId);
            result[9] = guaranteed;
            p.addCard(guaranteed.getUniversity().getId());
        }
        savePlayers();
        return result;
    }

    public synchronized void collectCredits(String username) throws GameException, IOException {
        getPlayer(username).addCredits(800);
        savePlayers();
    }

    public synchronized University[] getUniversities() { return universities; }
    public synchronized int getUniversityCount() { return universityCount; }

    public synchronized Player[] getPlayers() { return players; }
    public synchronized int getPlayerCount() { return playerCount; }

    public synchronized Trade[] getTrades() { return trades; }
    public synchronized int getTradeCount() { return tradeCount; }

    public synchronized void postTrade(String username, int give, int want) throws GameException, IOException {
        Player p = getPlayer(username);
        if (give < 0 || give >= universityCount || want < 0 || want >= universityCount || give == want)
            throw new InvalidTradeException("Choose two different valid university cards.");
        if (p.countCard(give) < 1) throw new InvalidTradeException("You do not own the card you are offering.");
        if (tradeCount >= MAX_TRADES) throw new InvalidTradeException("The trade board is full.");
        p.removeCard(give);
        trades[tradeCount++] = new Trade(nextTradeId++, username, give, want, "open");
        savePlayers();
        saveTrades();
    }

    public synchronized void acceptTrade(String username, int tradeId) throws GameException, IOException {
        Player taker = getPlayer(username);
        Trade t = findTrade(tradeId);
        if (t == null || !"open".equals(t.getStatus())) throw new InvalidTradeException("This offer is no longer open.");
        if (t.getFrom().equalsIgnoreCase(username)) throw new InvalidTradeException("You cannot accept your own offer.");
        if (taker.countCard(t.getWantCard()) < 1) throw new InvalidTradeException("You do not own the requested card.");
        Player offerer = getPlayer(t.getFrom());
        taker.removeCard(t.getWantCard());
        taker.addCard(t.getGiveCard());
        offerer.addCard(t.getWantCard());
        t.setStatus("accepted");
        savePlayers();
        saveTrades();
    }

    public synchronized void cancelTrade(String username, int tradeId) throws GameException, IOException {
        Trade t = findTrade(tradeId);
        if (t == null || !"open".equals(t.getStatus()) || !t.getFrom().equalsIgnoreCase(username))
            throw new InvalidTradeException("You cannot cancel this offer.");
        Player owner = getPlayer(username);
        owner.addCard(t.getGiveCard());
        t.setStatus("cancelled");
        savePlayers();
        saveTrades();
    }

    private Trade findTrade(int id) {
        for (int i = 0; i < tradeCount; i++) if (trades[i].getId() == id) return trades[i];
        return null;
    }

    private void savePlayers() throws IOException {
        File file = new File(dataDirectory, "players.txt");
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
            for (int i = 0; i < playerCount; i++) {
                Player p = players[i];
                writer.write(p.getUsername() + "|" + p.getCredits() + "|" + p.getPity() + "|" + p.isRegistered() + "|");
                for (int j = 0; j < universityCount; j++) {
                    if (j > 0) writer.write(",");
                    writer.write(Integer.toString(p.getOwned()[j]));
                }
                writer.newLine();
            }
        }
    }

    private void saveTrades() throws IOException {
        File file = new File(dataDirectory, "trades.txt");
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
            for (int i = 0; i < tradeCount; i++) {
                Trade t = trades[i];
                writer.write(t.getId() + "|" + t.getFrom() + "|" + t.getGiveCard() + "|" +
                    t.getWantCard() + "|" + t.getStatus());
                writer.newLine();
            }
        }
    }
}
