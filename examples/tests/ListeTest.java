public final class ListeTest {
    public static void main(String[] args) {
        assert Datenelement.class.isInterface();
        Datenelement abschluss = new Abschluss();
        Datenelement knoten = abschluss.anhaengen(12);
        assert knoten instanceof Knoten;
        assert knoten.laenge() == 1 && knoten.summe() == 12;
        assert knoten.ohneErstes() == abschluss;
        assert abschluss.ohneErstes() == abschluss;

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
        liste.beispielFuellen();
        assert liste.laenge() == 3 && liste.summe() == 60;
        assert liste.einfuegenUndVergleichen(5).equals("60 → 65");
        assert liste.laenge() == 4 && liste.summe() == 65;
        liste.leeren();
        assert liste.laenge() == 0 && liste.summe() == 0;
        System.out.println("PASS: composite list, recursion, rewiring, sentinel identity and example helpers");
    }
}
