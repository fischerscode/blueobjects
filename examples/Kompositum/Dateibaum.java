public class Dateibaum {
    private Eintrag wurzel;

    public Dateibaum() {
        kleinesBeispiel();
    }

    public void kleinesBeispiel() {
        Eintrag fotos = new Ordner("Fotos", new Datei("Strand", 40), new Datei("Wald", 60));
        wurzel = new Ordner("Projekt", new Datei("Notizen", 20), fotos);
    }

    public void grossesBeispiel() {
        Eintrag fotos = new Ordner("Fotos", new Datei("Strand", 40), new Datei("Wald", 60));
        Eintrag ton = new Ordner("Ton", new Datei("Interview", 80), new Datei("Musik", 120));
        Eintrag material = new Ordner("Material", fotos, ton);
        wurzel = new Ordner("Projekt", new Datei("Notizen", 20), material);
    }

    public int gesamtgroesse() {
        return wurzel.groesse();
    }

    public void dateiHinzufuegen(int kilobyte) {
        wurzel = ordnerErweitern(wurzel, kilobyte);
    }

    private Eintrag ordnerErweitern(Eintrag bisherigerBaum, int kilobyte) {
        Eintrag neueDatei = new Datei("Anhang", kilobyte);
        return new Ordner("Erweitertes Projekt", bisherigerBaum, neueDatei);
    }
}
