public class Datei extends Eintrag {
    private final int kilobyte;

    public Datei(String name, int kilobyte) {
        super(name);
        this.kilobyte = kilobyte;
    }

    public int groesse() {
        return kilobyte;
    }
}
