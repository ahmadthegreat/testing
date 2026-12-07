public class Trade {
    private final int id;
    private final String from;
    private final int giveCard;
    private final int wantCard;
    private String status;

    public Trade(int id, String from, int giveCard, int wantCard, String status) {
        this.id = id;
        this.from = from;
        this.giveCard = giveCard;
        this.wantCard = wantCard;
        this.status = status;
    }
    public int getId() { return id; }
    public String getFrom() { return from; }
    public int getGiveCard() { return giveCard; }
    public int getWantCard() { return wantCard; }
    public String getStatus() { return status; }
    public void setStatus(String value) { status = value; }
}
