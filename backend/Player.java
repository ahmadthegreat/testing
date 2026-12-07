public class Player {
    private final String username;
    private int credits;
    private int pity;
    private final int[] owned;
    private boolean registered;

    public Player(String username, int universityCount, int credits, int pity, boolean registered) {
        this.username = username;
        this.credits = credits;
        this.pity = pity;
        this.owned = new int[universityCount];
        this.registered = registered;
    }

    public String getUsername() { return username; }
    public int getCredits() { return credits; }
    public int getPity() { return pity; }
    public int[] getOwned() { return owned; }
    public boolean isRegistered() { return registered; }
    public void setRegistered(boolean value) { registered = value; }
    public void setCredits(int value) { credits = value; }
    public void setPity(int value) { pity = value; }
    public void addCredits(int value) { credits += value; }
    public void spendCredits(int value) { credits -= value; }
    public void addCard(int id) { owned[id]++; }
    public void removeCard(int id) { owned[id]--; }
    public int countCard(int id) { return owned[id]; }
    public int uniqueCards() {
        int count = 0;
        for (int i = 0; i < owned.length; i++) if (owned[i] > 0) count++;
        return count;
    }
}
