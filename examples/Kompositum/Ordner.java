public class Ordner extends Eintrag {
    private final Eintrag links;
    private final Eintrag rechts;

    public Ordner(String name, Eintrag links, Eintrag rechts) {
        super(name);
        this.links = links;
        this.rechts = rechts;
    }

    public int groesse() {
        return links.groesse() + rechts.groesse();
    }
}
