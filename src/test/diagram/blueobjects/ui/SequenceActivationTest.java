package blueobjects.ui;

public final class SequenceActivationTest {
    public static void main(String[] args) {
        SequenceActivation waiting = new SequenceActivation(100, 52, 80, 106, 134, true);
        waiting.show(0, 0);
        check(waiting.getHeight() == 28, "An open bar starts at the end of the preceding step");
        waiting.show(.5, 0);
        check(waiting.getHeight() == 41, "An outer bar grows toward the new message");
        waiting.show(1, .5);
        check(waiting.getHeight() == 68, "An outer bar keeps growing while a nested method runs");
        waiting.show(1, 1);
        check(waiting.getHeight() == 82 && !waiting.getStrokeDashArray().isEmpty(),
            "The waiting method remains open after the nested call arrives");

        SequenceActivation selfCall = new SequenceActivation(107, 119, 80, 106, 134, true);
        selfCall.show(1, 0);
        check(!selfCall.isVisible(), "A self-call starts its bar after the arrow reaches its offset lane");
        selfCall.show(1, .4);
        check(selfCall.isVisible() && selfCall.getHeight() == 6, "A new bar grows from its call's landing point");

        SequenceActivation returning = new SequenceActivation(107, 119, 134, 160, 160, false);
        returning.show(.5, 0);
        check(returning.getHeight() == 28 && !returning.getStrokeDashArray().isEmpty(),
            "A returning activation approaches its final position gradually");
        returning.show(1, 1);
        check(returning.getY() + returning.getHeight() == 160 && returning.getStrokeDashArray().isEmpty(),
            "The finished bar ends exactly at the return arrow");
        System.out.println("PASS: activation growth, waiting caller, self-call arrival, and return closure");
    }

    private static void check(boolean good, String message) {
        if (!good) throw new AssertionError(message);
    }
}
