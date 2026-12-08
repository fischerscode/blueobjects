public class Fahrrad {
    private String name;
    private boolean ausgeliehen;

    public Fahrrad(String name) {
        this.name = name;
        ausgeliehen = false;
    }

    public boolean ausleihen() {
        if (ausgeliehen) {
            return false;
        }
        ausgeliehen = true;
        return true;
    }

    public void zurueckgeben() {
        ausgeliehen = false;
    }
}
