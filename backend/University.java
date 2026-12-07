public class University {
    private final int id;
    private final String abbreviation;
    private final String name;
    private final String city;
    private final String year;
    private final String type;
    private final String rarity;

    public University(int id, String abbreviation, String name, String city,
                      String year, String type, String rarity) {
        this.id = id;
        this.abbreviation = abbreviation;
        this.name = name;
        this.city = city;
        this.year = year;
        this.type = type;
        this.rarity = rarity;
    }

    public int getId() { return id; }
    public String getAbbreviation() { return abbreviation; }
    public String getName() { return name; }
    public String getCity() { return city; }
    public String getYear() { return year; }
    public String getType() { return type; }
    public String getRarity() { return rarity; }
}
