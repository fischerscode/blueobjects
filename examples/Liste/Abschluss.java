public class Abschluss implements Datenelement {
    @Override public int laenge() {
        return 0;
    }

    @Override public int summe() {
        return 0;
    }

    @Override public Datenelement anhaengen(int wert) {
        return new Knoten(wert, this);
    }

    @Override public Datenelement ohneErstes() {
        return this;
    }
}
