public class Liste {
    private Listenelement erstes;

    public Liste() {
        Abschluss abschluss = new Abschluss();
        Knoten eins = new Knoten(10, abschluss);
        Knoten zwei = new Knoten(20, abschluss);
        Knoten drei = new Knoten(30, abschluss);
        eins.setzeNachfolger(zwei);
        zwei.setzeNachfolger(drei);
        erstes = eins;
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

    public void vorneEntfernen() {
        erstes = erstes.ohneErstes();
    }
}
