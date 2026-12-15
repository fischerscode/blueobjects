import java.nio.file.*;
import java.lang.ref.WeakReference;
import bluej.runtime.ExecServer;

public class Scenario {
    static class A {}
    static class A1 {}
    static final Object[] named = new Object[12];

    static class Counter {
        int number;
        Counter next;
        String label = "Hallo";
        Counter(int initial) { number = initial; }
        void increase() { number++; }
        Counter makeReplacement() { return new Child(30); }
        void rewire(Counter target) {
            next = target;
            next = target; // Writing the same reference must not create a new event.
        }
        int forward() {
            next.increase();
            try { next.fail(); } catch (IllegalStateException expected) {}
            try { next.implicitFailure(); } catch (ArithmeticException expected) {}
            next.increase();
            next.checkArgument(self(), 4L);
            Counter alias = next;
            int measured = alias.read();
            if ((number > 0 ? alias : this).read() != measured) throw new AssertionError("Wrong receiver");
            return measured;
        }
        Counter self() { return this; }
        void checkArgument(Counter value, long number) {
            if (value == this || number != 4) throw new AssertionError("Arguments changed");
        }
        int read() { return number; }
        void fail() {
            IllegalStateException failure = new IllegalStateException("expected");
            throw failure;
        }
        void implicitFailure() {
            int zero = 0;
            if (number < 0) return;
            int result = 42 / zero;
        }
        @Override public boolean equals(Object other) { return other instanceof Counter; }
        @Override public int hashCode() { return 1; }
    }
    static class Child extends Counter {
        Child(int initial) { this(initial, false); }
        private Child(int initial, boolean unused) { super(initial); }
        @Override void increase() { super.increase(); }
    }

    public static void main(String[] args) throws Exception {
        for (int i = 0; i < 11; i++) named[i] = new A();
        named[11] = new A1();
        Counter a = new Counter(10);
        Counter b = new Child(20);
        a.next = b;
        ExecServer.addObject("scope", "meinZaehler", a);
        ExecServer.addObject("scope", "text", "Kein Objekt");
        WeakReference<Counter> collectible = createCollectible();
        Files.writeString(Path.of("ready"), "ready");
        waitFor("go");
        // Several changes between method boundaries, with the final connection unchanged.
        {
            Counter replacement = a.makeReplacement();
            a.rewire(replacement);
            a.rewire(null);
            replacement.increase();
        }
        a.rewire(b);
        Counter independent = new Counter(88);
        java.lang.ref.Reference.reachabilityFence(independent);
        int result = a.forward();
        if (result != 22) throw new AssertionError("Program changed: " + result);
        collectible.get().increase();
        Files.writeString(Path.of("done"), "done");
        waitFor("go2");
        int secondResult = a.forward();
        if (secondResult != 24) throw new AssertionError("Program changed: " + secondResult);
        Files.writeString(Path.of("done2"), "done");
        waitFor("go3");
        int thirdResult = a.forward();
        if (thirdResult != 26) throw new AssertionError("Program changed: " + thirdResult);
        ExecServer.removeObject("scope", "meinZaehler");
        ExecServer.addObject("scope", "umbenannt", a);
        ExecServer.removeObject("scope", "voruebergehend");
        Files.writeString(Path.of("done3"), "done");
        waitFor("compile");
        try (var loader = (java.net.URLClassLoader) ExecServer.newLoader(Path.of(".").toUri().toString())) {
            a.increase(); // The previous class loader can still execute and retain instances.
            java.lang.ref.Reference.reachabilityFence(b);
            Files.createFile(Path.of("compiled"));
            waitFor("recreate");
            Class.forName("Scenario", true, loader).getMethod("afterCompile").invoke(null);
        }
        waitFor("quit");
        if (collectible.get() != null) throw new AssertionError("Manual GC did not collect the released object");
    }

    public static void afterCompile() {
        ExecServer.addObject("scope", "umbenannt", new Counter(42));
    }

    private static WeakReference<Counter> createCollectible() {
        Counter disposable = new Counter(99);
        ExecServer.addObject("scope", "voruebergehend", disposable);
        return new WeakReference<>(disposable);
    }

    private static void waitFor(String name) throws Exception {
        while (!Files.exists(Path.of(name))) Thread.sleep(10);
    }
}
