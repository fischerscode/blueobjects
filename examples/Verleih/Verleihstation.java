public class Verleihstation {
    private Fahrrad fahrrad;
    private int anzahlAusleihen;

    public Verleihstation(Fahrrad fahrrad) {
        this.fahrrad = fahrrad;
    }

    public void verleihen() {
        if (fahrrad.ausleihen()) {
            anzahlAusleihen++;
        }
    }

    public void rueckgabe() {
        fahrrad.zurueckgeben();
    }
}
