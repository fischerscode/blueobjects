public class Abschluss extends Listenelement {
    public int laenge() {
        return 0;
    }

    public int summe() {
        return 0;
    }

    public Listenelement anhaengen(int wert) {
        return new Knoten(wert, this);
    }

    public Listenelement ohneErstes() {
        return this;
    }
}
