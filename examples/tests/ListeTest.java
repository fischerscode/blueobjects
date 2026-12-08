public final class ListeTest {
    public static void main(String[] args) {
        Liste liste = new Liste();
        assert liste.laenge() == 3 && liste.summe() == 60;
        liste.anhaengen(40);
        assert liste.laenge() == 4 && liste.summe() == 100;
        liste.vorneEinfuegen(5);
        assert liste.laenge() == 5 && liste.summe() == 105;
        for (int i = 0; i < 5; i++) liste.vorneEntfernen();
        assert liste.laenge() == 0 && liste.summe() == 0;
        liste.vorneEntfernen();
        liste.anhaengen(17);
        assert liste.laenge() == 1 && liste.summe() == 17;
        System.out.println("PASS: linked list, recursion, rewiring, empty sentinel");
    }
}
