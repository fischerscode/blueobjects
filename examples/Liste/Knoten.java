public class Knoten extends Listenelement {
    private int wert;
    private Listenelement nachfolger;

    public Knoten(int wert, Listenelement nachfolger) {
        this.wert = wert;
        this.nachfolger = nachfolger;
    }

    public int laenge() {
        return 1 + nachfolger.laenge();
    }

    public int summe() {
        return wert + nachfolger.summe();
    }

    public Listenelement anhaengen(int wert) {
        nachfolger = nachfolger.anhaengen(wert);
        return this;
    }

    public Listenelement ohneErstes() {
        return nachfolger;
    }

    public void setzeNachfolger(Listenelement nachfolger) {
        this.nachfolger = nachfolger;
    }
}
