import bluej.runtime.ExecServer;
import java.nio.file.*;

public final class ValueScenario {
    static final class Piece {
        private final int value;
        Piece(int value) {
            this.value = value;
            if (value < 0) throw new IllegalArgumentException("constructor failed");
        }
        Piece inspect(Piece first, Piece second, long amount, double factor, String text,
                      Object absent, Object boxed, int tail, int omitted) {
            if (first != second || amount != 9_000_000_001L || factor != 2.5
                || !text.equals("Hallo\nJava") || absent != null || boxed == null || tail != 7 || omitted != 8)
                throw new AssertionError("Arguments changed");
            return first;
        }
        Object echo(Object reference) { return reference; }
        long wide(long number) { return number + 1; }
        double fraction(double number) { return number / 2; }
        boolean invert(boolean flag) { return !flag; }
        char letter(char character) { return character; }
        Piece empty() { return null; }
        Piece fresh() { return new Piece(503); }
        void hold(long wide, int a, int b, int c, int d, int e, int f, int g, Piece target) {
            Piece held = target;
            target = null;
            echo(held);
            {
                Piece scoped = new Piece(502);
                echo(scoped);
            }
            Piece afterBlock = held;
            nothing(52);
            Piece returned = fresh();
            echo(returned);
        }
        void nothing(int number) {}
        int throwing() { throw new IllegalStateException("test"); }
        @Override public String toString() { throw new AssertionError("Do not stringify object values"); }
    }

    static final class Sender {
        Piece receiver = new Piece(3);
        Piece original = new Piece(7);

        void send() {
            Object boxed = Integer.valueOf(5432);
            Piece returned = receiver.inspect(original, original, 9_000_000_001L, 2.5,
                "Hallo\nJava", null, boxed, 7, 8);
            if (returned != original || receiver.echo(boxed) != boxed
                || receiver.wide(9_000_000_001L) != 9_000_000_002L
                || receiver.fraction(2.5) != 1.25 || receiver.invert(true) || receiver.letter('A') != 'A'
                || receiver.empty() != null || new Piece(123).value != 123)
                throw new AssertionError("Return tokens changed Java semantics");
            receiver.nothing(42);
            try { receiver.throwing(); } catch (IllegalStateException expected) {}
        }
    }

    public static void main(String[] args) throws Exception {
        Sender sender = new Sender();
        ExecServer.addObject("scope","sender1",sender);
        ExecServer.addObject("scope","meinStueck",sender.original);
        signal("values-ready");
        waitFor("values-off");
        sender.receiver.nothing(51);
        sender.receiver.hold(1L, 2, 3, 4, 5, 6, 7, 8, new Piece(501));
        __SHELLValues.createBenchObject();
        try { new Piece(-1); } catch (IllegalArgumentException expected) {}
        signal("values-off-done");
        waitFor("values-on");
        sender.send();
        signal("values-on-done");
        waitFor("values-quit");
    }

    private static void signal(String name) throws Exception { Files.createFile(Path.of(name)); }
    private static void waitFor(String name) throws Exception {
        while (!Files.exists(Path.of(name))) Thread.sleep(10);
    }
}

final class __SHELLValues {
    static void createBenchObject() {
        ExecServer.addObject("scope","direktErzeugt",new ValueScenario.Piece(504));
    }
}
