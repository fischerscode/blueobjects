public class Liste {
    private Datenelement erstes;

    public Liste() {
        beispielFuellen();
    }

    public void beispielFuellen() {
        Datenelement ende = new Abschluss();
        Datenelement dritter = new Knoten(30, ende);
        Datenelement zweiter = new Knoten(20, dritter);
        erstes = new Knoten(10, zweiter);
    }

    public void leeren() {
        erstes = new Abschluss();
    }

    public int laenge() {
        return erstes.laenge();
    }

    public int summe() {
        return erstes.summe();
    }

    public void anhaengen(int wert) {
        erstes = erstes.anhaengen(wert);
    }

    public void vorneEinfuegen(int wert) {
        erstes = new Knoten(wert, erstes);
    }

    public String einfuegenUndVergleichen(int wert) {
        Datenelement alterKopf = erstes;
        vorneEinfuegen(wert);
        int alteSumme = alterKopf.summe();
        return alteSumme + " → " + erstes.summe();
    }

    public void vorneEntfernen() {
        erstes = erstes.ohneErstes();
    }
}
