public class Knoten implements Datenelement {
    private int wert;
    private Datenelement nachfolger;

    public Knoten(int wert, Datenelement nachfolger) {
        this.wert = wert;
        this.nachfolger = nachfolger;
    }

    @Override public int laenge() {
        return 1 + nachfolger.laenge();
    }

    @Override public int summe() {
        return wert + nachfolger.summe();
    }

    @Override public Datenelement anhaengen(int wert) {
        nachfolger = nachfolger.anhaengen(wert);
        return this;
    }

    @Override public Datenelement ohneErstes() {
        return nachfolger;
    }

    public void setzeNachfolger(Datenelement nachfolger) {
        this.nachfolger = nachfolger;
    }
}
