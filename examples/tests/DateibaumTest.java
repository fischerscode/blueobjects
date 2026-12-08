public final class DateibaumTest {
    public static void main(String[] args) {
        Dateibaum baum = new Dateibaum();
        assert baum.gesamtgroesse() == 120;
        baum.dateiHinzufuegen(25);
        assert baum.gesamtgroesse() == 145;
        baum.grossesBeispiel();
        assert baum.gesamtgroesse() == 320;
        baum.kleinesBeispiel();
        assert baum.gesamtgroesse() == 120;
        System.out.println("PASS: composite tree creation, recursion, extension and reset");
    }
}
