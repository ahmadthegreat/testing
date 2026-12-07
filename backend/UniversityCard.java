public abstract class UniversityCard {
    protected final University university;

    public UniversityCard(University university) {
        this.university = university;
    }

    public abstract String getRarity();
    public abstract int getBaseValue();

    public University getUniversity() { return university; }

    public int getStat(int statNumber) {
        int value = getBaseValue() + ((university.getId() * 37 + statNumber * 53) % 20);
        return Math.min(99, value);
    }
}

class SSRCard extends UniversityCard {
    public SSRCard(University u) { super(u); }
    @Override public String getRarity() { return "SSR"; }
    @Override public int getBaseValue() { return 80; }
}
class SRCard extends UniversityCard {
    public SRCard(University u) { super(u); }
    @Override public String getRarity() { return "SR"; }
    @Override public int getBaseValue() { return 68; }
}
class RCard extends UniversityCard {
    public RCard(University u) { super(u); }
    @Override public String getRarity() { return "R"; }
    @Override public int getBaseValue() { return 55; }
}
class NCard extends UniversityCard {
    public NCard(University u) { super(u); }
    @Override public String getRarity() { return "N"; }
    @Override public int getBaseValue() { return 42; }
}
