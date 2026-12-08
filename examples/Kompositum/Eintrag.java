public abstract class Eintrag {
    protected final String name;

    protected Eintrag(String name) {
        this.name = name;
    }

    public abstract int groesse();
}
