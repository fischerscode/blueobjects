package blueobjects.ui;

import blueobjects.protocol.Wire.*;
import blueobjects.ui.SequenceHistory.*;
import java.util.List;

public class SequenceHistoryTest {
    private static final String RUN = "Beispiel.run()";
    private static final String SUM = "Knoten.summe(int)";
    private static final String STEP = "Knoten.schritt()";

    public static void main(String[] args) {
        recursiveCallsAndParallelThreads();
        constructorsAndValues();
        actualGarbageCollectionEndsLifelines();
        captureGapsAndResets();
        System.out.println("PASS: sequence calls, returns, recursion, threads, creation, and bounded history");
    }

    private static void recursiveCallsAndParallelThreads() {
        SequenceHistory history = new SequenceHistory();
        history.accept(frame(1, Kind.ENTER, 0, 0, 10, RUN, ""));
        history.accept(frame(2, Kind.ENTER, 0, 1, 10, SUM, RUN));
        history.accept(frame(3, Kind.ENTER, 1, 1, 10, SUM, SUM));
        history.accept(frame(4, Kind.ENTER, 0, 1, 20, STEP, ""));
        history.accept(frame(5, Kind.EXIT, 1, 1, 10, SUM, SUM));
        history.accept(frame(6, Kind.EXIT, 1, 0, 20, STEP, ""));
        history.accept(frame(7, Kind.EXIT, 1, 0, 10, SUM, RUN));

        List<Message> messages = history.messages();
        Lane node = new Lane(1, "");
        check(messages.get(0).from().equals(Lane.OUTSIDE), "External caller");
        check(messages.get(1).from().equals(new Lane(0, "Beispiel")), "Static methods use a class lifeline");
        check(messages.get(2).from().equals(node) && messages.get(2).to().equals(node), "Recursive self-message");
        Layout layout = SequenceHistory.layout(messages);
        check(layout.placements().get(2).equals(new Placement(0, 1)), "Recursion needs distinct activation bars");
        check(layout.placements().get(4).equals(new Placement(1, 0)), "Return from recursion finds the matching frame");
        check(layout.activations().contains(new Activation(node, 3, 5, 2)), "Interleaved threads must not steal an activation");
        check(layout.activations().contains(new Activation(node, 1, 6, 0)), "Outer call remains active until its return");

        history.accept(frame(8, Kind.SNAPSHOT, 0, 0, 0, "", "", List.of(node(1, "umbenannt")), Transfer.EMPTY, 1, ""));
        check(history.participants().stream().anyMatch(p -> p.lane().equals(node) && p.name().equals("umbenannt")),
            "An object bench name update must keep the same lifeline");
    }

    private static void constructorsAndValues() {
        SequenceHistory history = new SequenceHistory();
        List<Node> nodes = List.of(node(1, "knoten1"), node(2, "knoten2"));
        Transfer arguments = new Transfer(List.of(new TransferValue("ziel", "alterName", 2)), 1);
        history.accept(frame(1, Kind.CREATE, 0, 1, 10, "Basis.<init>(Knoten)", RUN, nodes, arguments, 1, ""));
        history.accept(frame(2, Kind.CONSTRUCTOR_EXIT, 1, 0, 10, "Basis.<init>(Knoten)", RUN));
        history.accept(frame(3, Kind.NEW_RESULT, 0, 1, 10, RUN, ""));
        history.accept(frame(4, Kind.ENTER, 1, 2, 10, "Knoten.verbinde(Knoten)", SUM, nodes, arguments, 1, ""));
        history.accept(frame(5, Kind.EXIT, 2, 1, 10, "Knoten.verbinde(Knoten)", SUM, nodes, Transfer.EMPTY, 1,
            "IllegalArgumentException"));
        List<Message> messages = history.messages();
        check(messages.size() == 4, "A constructor body exit must not invent an extra return message");
        check(messages.getFirst().type() == Type.CREATE && messages.getFirst().label(true).equals("«erzeugen»"),
            "A superclass constructor must not be presented as the type of the new instance");
        Participant instance = history.participants().stream().filter(p -> p.lane().equals(messages.getFirst().to()))
            .findFirst().orElseThrow();
        check(messages.getFirst().creationDetails(instance, true).equals(
            "Neues Objekt vom Typ Knoten\nKonstruktor der Oberklasse Basis(ziel = knoten2, …)"),
            "Creation details distinguish the concrete type from the superclass constructor");
        check(messages.getFirst().creationDetails(instance, false).endsWith("Basis(Knoten)"),
            "Hidden values stay hidden in constructor details");
        check(messages.get(1).from().equals(messages.getFirst().to()) && messages.get(1).to().equals(messages.getFirst().from()),
            "The completed new expression points back to its creator");
        check(messages.get(2).label(false).equals("verbinde(Knoten)")
            && messages.get(2).label(true).equals("verbinde(knoten2, …)")
            && messages.get(2).callDetails(true).equals("verbinde(ziel = knoten2, …)"),
            "Values use positional notation while details retain parameter names");
        check(messages.getLast().type() == Type.THROW && messages.getLast().label(true).equals("IllegalArgumentException"),
            "Exceptional unwinding is distinct from a normal return");

        history.accept(frame(6, Kind.EXIT, 1, 0, 10, "Knoten.leeren()", "", nodes, Transfer.EMPTY, 1, ""));
        check(history.messages().getLast().type() == Type.RETURN && history.messages().getLast().label(true).isEmpty(),
            "A void method keeps its dashed return arrow without a label");
        Transfer result = new Transfer(List.of(new TransferValue("", "60", 0)), 0);
        history.accept(frame(7, Kind.EXIT, 1, 0, 10, SUM, "", nodes, result, 1, ""));
        check(history.messages().getLast().label(true).equals("60") && history.messages().getLast().label(false).isEmpty(),
            "A return value labels its arrow when values are shown");
    }

    private static void captureGapsAndResets() {
        SequenceHistory history = new SequenceHistory();
        history.accept(frame(1, Kind.ENTER, 0, 1, 10, STEP, ""));
        history.interrupt();
        history.accept(frame(2, Kind.REWIRE, 1, 2, 10, STEP, ""));
        history.accept(frame(3, Kind.EXIT, 1, 0, 10, STEP, ""));
        List<Message> messages = history.messages();
        check(messages.stream().map(Message::type).toList().equals(List.of(Type.CALL, Type.GAP, Type.RETURN)),
            "Changing an attribute is not a message; a recording gap is visible between messages");
        check(SequenceHistory.layout(messages).activations().equals(List.of(new Activation(new Lane(1, ""), 0, 0, 0))),
            "An activation must not span an unobserved interval");

        for (int i = 4; i < 250; i++) history.accept(frame(i, Kind.ENTER, 0, i, 10, STEP, ""));
        check(history.messages().size() == SequenceHistory.CAPACITY && history.isTrimmed(), "Bounded history");
        check(history.participants().size() == SequenceHistory.CAPACITY + 1, "Retire unused lifelines");
        check(history.accept(frame(250, Kind.SNAPSHOT, 0, 0, 0, "", "", List.of(), Transfer.EMPTY, 2, ""))
            && history.isEmpty() && history.participants().isEmpty() && !history.isTrimmed(),
            "A new class loader clears both messages and lifelines even without a new call");
    }

    private static void actualGarbageCollectionEndsLifelines() {
        SequenceHistory history = new SequenceHistory();
        Lane first = new Lane(1, "");
        Lane second = new Lane(2, "");
        history.accept(frame(1, Kind.ENTER, 0, 1, 10, STEP, ""));
        history.accept(frame(2, Kind.EXIT, 1, 0, 10, STEP, ""));
        history.accept(frame(3, Kind.ENTER, 0, 2, 20, STEP, ""));
        check(!history.accept(frame(4, Kind.SNAPSHOT, 0, 0, 0, "", "", List.of(), Transfer.EMPTY, 1, "")),
            "An absent node alone does not demonstrate garbage collection");
        check(history.accept(collection(5, 1L, 3L)), "An observed released participant adds a row");
        check(!history.accept(collection(6, 1L, 3L)), "Repeated notifications do not add another end");
        check(history.messages().getLast().type() == Type.COLLECTED
            && history.messages().getLast().reclaimed().equals(List.of(first)),
            "Only participants in the sequence have lifelines to end");
        check(SequenceHistory.layout(history.messages()).activations().contains(new Activation(second, 2, -1, 0)),
            "Another object's activation continues across the garbage collection row");
        history.accept(collection(7, 1L, 2L));
        check(history.messages().getLast().reclaimed().equals(List.of(second)),
            "Each object retains its own end even if notifications are batched");
        check(SequenceHistory.layout(history.messages()).activations().contains(new Activation(second, 2, 4, 0)),
            "A remaining activation on the reclaimed object stops at its lifeline's end");
    }

    private static Frame collection(long sequence, Long... objects) {
        return new Frame(sequence, Kind.SNAPSHOT, 0, 0, "", "", 0, "", 0, List.of(), List.of(), "", Transfer.EMPTY,
            0, 0, CallOrigins.EMPTY, null, 1, "", List.of(objects));
    }

    private static Node node(long id, String name) {
        return new Node(id, name, "beispiel.Knoten", List.of(), List.of(), true);
    }

    private static Frame frame(long sequence, Kind kind, long from, long to, long thread, String method, String caller) {
        return frame(sequence, kind, from, to, thread, method, caller, List.of(node(1, "knoten1")), Transfer.EMPTY, 1, "");
    }

    private static Frame frame(long sequence, Kind kind, long from, long to, long thread, String method, String caller,
                               List<Node> nodes, Transfer transfer, long generation, String exception) {
        return new Frame(sequence, kind, from, to, method, caller, 0, "", 180, nodes, List.of(), "", transfer, thread, 0,
            CallOrigins.EMPTY, null, generation, exception);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
