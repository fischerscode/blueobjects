package blueobjects.ui;

public final class SequenceViewportTest {
    public static void main(String[] args) {
        double offset = SequenceViewport.follow(0, 400, 112, 296, 83, 135, 267);
        check(offset == 0, "Both cards are already fully visible");

        offset = SequenceViewport.follow(0, 340, 112, 664, 83, 290, 628);
        check(offset <= 664 - 83 && offset + 340 >= 664 + 83,
            "A distant target stays fully visible even when the message label cannot entirely fit");

        offset = SequenceViewport.follow(600, 300, 848, 112, 83, 150, 490);
        check(offset <= 112 - 83 && offset + 300 >= 112 + 83,
            "The same rule applies to arrows moving left");

        offset = SequenceViewport.follow(0, 140, 112, 664, 83, 290, 628);
        check(offset == 594, "Center the receiving card when the viewport is narrower than it");
        System.out.println("PASS: sequence viewport follows whole receiving cards in both directions");
    }

    private static void check(boolean good, String message) {
        if (!good) throw new AssertionError(message);
    }
}
