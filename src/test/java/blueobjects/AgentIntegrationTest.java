package blueobjects;

import blueobjects.protocol.Wire;
import blueobjects.protocol.MethodNames;
import blueobjects.protocol.Wire.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

public class AgentIntegrationTest {
    public static void main(String[] args) throws Exception {
        Path jar = Path.of(args[0]).toAbsolutePath();
        Path project = Path.of(args[1]).toRealPath();
        Path exchange = Path.of(args[2]).toAbsolutePath();
        System.setProperty("blueobjects.home", exchange.toString());
        Path driver = Path.of(AgentIntegrationTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Process process = new ProcessBuilder(
            Path.of(System.getProperty("java.home"),"bin","java").toString(),
            "-Xverify:all", "-Dblueobjects.home=" + exchange, "-javaagent:" + jar,
            "-cp", driver.toString(), "blueobjects.ProjectVmLauncher").directory(project.toFile()).inheritIO().start();
        try {
            waitFile(project.resolve("ready"));
            Path dir = Wire.projectDirectory(project);
            Path session = dir.resolve(Wire.readSession(dir));
            long seq = 0;
            control(session, seq, 180);
            Frame initial = await(session, seq);
            List<String> names = initial.nodes().stream().filter(n -> n.type().startsWith("Scenario$A"))
                .map(Node::name).toList();
            check(names.size()==12 && new HashSet<>(names).size()==12,
                "Automatic names must be unique even when class names end in digits");
            Node a = initial.nodes().stream().filter(n -> n.name().equals("meinZaehler")).findFirst().orElseThrow();
            Node b = initial.nodes().stream().filter(n -> n.type().equals("Scenario$Child")).findFirst().orElseThrow();
            check(a.id() != b.id(), "IDs must use identity, not equals()");
            check(a.visiblyReachable() && b.visiblyReachable(), "Bench root and its descendant should be reachable");
            check(a.onBench() && !b.onBench(), "Only registered bench objects may show a bench anchor");
            check(b.name().equals("child1"), "Code-created objects should be named by class");
            check(a.methods().stream().anyMatch(m -> m.endsWith(".forward()")), "Inactive methods should be listed");
            check(a.fields().stream().anyMatch(f -> f.name().equals("label") && f.target()==0
                && f.value().equals("\"Hallo\"")), "String should be shown as a primitive-like value");
            check(initial.nodes().stream().noneMatch(n -> n.type().equals("java.lang.String")), "String must not be a node");
            long collectible = initial.nodes().stream().filter(n -> n.name().equals("voruebergehend")).findFirst().orElseThrow().id();
            check(a.fields().stream().anyMatch(f -> f.name().equals("next") && f.target() == b.id()),
                "Expected reference to child in initial snapshot");
            seq = initial.sequence();
            control(session, seq, 180);
            Files.createFile(project.resolve("go"));
            Frame first = await(session, seq);
            while (first.kind() != Kind.ENTER || first.to() != a.id()) {
                seq = first.sequence(); control(session, seq, 180); first = await(session, seq);
            }
            check(first.kind() == Kind.ENTER && first.to() == a.id(), "First call should enter a.makeReplacement");
            Thread.sleep(250);
            check(Wire.readFrame(session.resolve("frame")).sequence() == first.sequence(),
                "Program must wait until animation acknowledged");
            check(!Files.exists(project.resolve("done")), "Code may not run ahead of animation");
            long pausedUntil = System.nanoTime() + (Wire.LEASE_MS + 450)*1_000_000L;
            while (System.nanoTime() < pausedUntil) {
                control(session, seq, 180, "", true);
                Thread.sleep(100);
            }
            check(Wire.readFrame(session.resolve("frame")).sequence() == first.sequence(),
                "A live pause must outlast the animation watchdog");
            seq = first.sequence();
            control(session, seq, 180, "", true);
            boolean stepping = true;
            List<Kind> pausedStops = new ArrayList<>();
            boolean transfer = false, back = false, exceptionExit = false, implicitExit = false;
            List<Frame> rewires = new ArrayList<>(), entries = new ArrayList<>(), creationEvents = new ArrayList<>();
            List<Frame> constructionResults = new ArrayList<>();
            if (first.kind() == Kind.REWIRE) rewires.add(first);
            long deadline = System.nanoTime() + 10_000_000_000L;
            while (!Files.exists(project.resolve("done")) && System.nanoTime() < deadline) {
                Frame f = await(session, seq);
                if (stepping && f.kind() != Kind.SNAPSHOT) {
                    Thread.sleep(250);
                    check(Wire.readFrame(session.resolve("frame")).sequence() == f.sequence()
                        && !Files.exists(project.resolve("done")), "One acknowledgement must stop at the very next event");
                    pausedStops.add(f.kind());
                    if (f.kind() == Kind.REWIRE) stepping = false;
                }
                if (f.kind() == Kind.REWIRE && f.from() == a.id()) rewires.add(f);
                if (f.kind() == Kind.ENTER) entries.add(f);
                if (f.kind() == Kind.CREATE || f.kind() == Kind.CONSTRUCTOR_EXIT) creationEvents.add(f);
                if (f.kind() == Kind.NEW_RESULT) constructionResults.add(f);
                if (f.kind()==Kind.ENTER || f.kind()==Kind.EXIT)
                    check(!MethodNames.isConstructor(f.method()), "Constructor is not an ordinary method event");
                if (f.kind() == Kind.ENTER && f.from() == a.id() && f.to() == b.id()) {
                    transfer = true;
                    check(f.caller().endsWith(".forward()"), "Caller method must be identified");
                }
                if (f.kind() == Kind.EXIT && f.from() == b.id() && f.to() == a.id()) back = true;
                if (f.kind() == Kind.EXIT && f.method().endsWith(".fail()"))
                    exceptionExit = f.exception().equals("IllegalStateException") && f.transfer().isEmpty()
                        && sourceLine("throw failure;").equals(f.source());
                if (f.kind() == Kind.EXIT && f.method().endsWith(".implicitFailure()"))
                    implicitExit = f.exception().equals("ArithmeticException") && f.transfer().isEmpty()
                        && sourceLine("int result = 42 / zero;").equals(f.source());
                if (f.kind() == Kind.EXIT && f.method().endsWith(".forward()"))
                    check(f.exception().isEmpty(), "A caught exception must not label a successful return");
                seq = f.sequence(); control(session, seq, 180, "", stepping);
            }
            check(!pausedStops.isEmpty() && pausedStops.getFirst()==Kind.CREATE && pausedStops.getLast()==Kind.REWIRE
                    && pausedStops.indexOf(Kind.CONSTRUCTOR_EXIT) < pausedStops.indexOf(Kind.NEW_RESULT)
                    && pausedStops.contains(Kind.CONSTRUCTOR_EXIT),
                "Paused stops must include initialization, the new value and the field write in execution order");
            check(transfer && back && exceptionExit && implicitExit, "Missing call, return or exception-unwind event");
            Binding fieldOrigin = new Binding(BindingKind.FIELD,a.id(),"Scenario$Counter.next");
            check(entries.stream().anyMatch(f -> f.from()==a.id() && f.to()==b.id() && f.method().endsWith(".increase()")
                    && fieldOrigin.equals(f.origins().receiver())), "A verified direct field access should carry the call");
            check(entries.stream().anyMatch(f -> f.from()==a.id() && f.to()==b.id() && f.method().contains(".checkArgument(")
                    && fieldOrigin.equals(f.origins().receiver()) && f.origins().arguments().isEmpty()),
                "The receiver survives a nested argument evaluation and the returned argument has no invented slot");
            check(entries.stream().anyMatch(f -> f.from()==a.id() && f.to()==b.id() && f.method().endsWith(".read()")
                    && new Binding(BindingKind.VARIABLE,a.id(),"alias").equals(f.origins().receiver())),
                "A call via a local alias must use that binding, even with the same object in a field");
            check(entries.stream().anyMatch(f -> f.from()==a.id() && f.to()==b.id() && f.method().endsWith(".read()")
                    && f.origins().receiver()==null), "A receiver from merged branches must use a neutral path");
            SourcePosition aliasLine = sourceLine("int measured = alias.read();");
            check(entries.stream().anyMatch(f -> f.method().endsWith(".read()") && aliasLine.equals(f.source())),
                "The call event identifies the caller's alias expression rather than the called method's body");
            check(rewires.size()==3, "Expected exactly three reference updates, got " + rewires.size());
            long replacement = rewires.get(0).to();
            check(rewires.get(0).previousTarget()==b.id() && replacement!=0 && replacement!=b.id()
                && rewires.get(1).previousTarget()==replacement && rewires.get(1).to()==0
                && rewires.get(2).previousTarget()==0 && rewires.get(2).to()==b.id(),
                "Reference changes must contain both old and new real object identities");
            check(rewires.stream().allMatch(f -> f.field().endsWith(".next")), "Reference field identity");
            SourcePosition writeLine = sourceLine("next = target;");
            check(rewires.stream().allMatch(f -> writeLine.equals(f.source())), "The field event carries the assignment line");
            List<Frame> births = creationEvents.stream().filter(f -> f.kind()==Kind.CREATE && f.to()==replacement).toList();
            check(births.size()==1 && births.get(0).from()==a.id() && births.get(0).caller().endsWith(".makeReplacement()"),
                "Creation of a subclass with this/super chaining must be one event from its creator");
            check(node(births.get(0), replacement).visiblyReachable(), "Object under construction is rooted");
            List<Frame> results = constructionResults.stream().filter(f -> f.resultReference()==replacement).toList();
            check(results.size()==1 && results.getFirst().method().endsWith(".makeReplacement()")
                    && results.getFirst().sequence() > creationEvents.stream().filter(f -> f.kind()==Kind.CONSTRUCTOR_EXIT
                        && f.from()==replacement).mapToLong(Frame::sequence).max().orElseThrow(),
                "Only the completed new expression exposes a result after the whole constructor chain");
            check(creationEvents.stream().anyMatch(f -> f.kind()==Kind.CONSTRUCTOR_EXIT && f.from()==replacement
                && node(f,replacement).fields().stream().anyMatch(field -> field.name().equals("number") && field.value().equals("30"))),
                "Constructor exit should refresh initialized attributes");
            check(creationEvents.stream().anyMatch(f -> f.kind()==Kind.CREATE && f.from()==0 && f.to()!=replacement),
                "Creation from static/BlueJ entry point has no object creator");
            check(node(rewires.get(0), b.id()).visiblyReachable(), "The caller's local still holds the detached object");
            check(node(rewires.get(0), replacement).visiblyReachable(), "New target should become reachable");
            check(node(rewires.get(1), replacement).visiblyReachable(), "Removing the link must preserve a local root");
            check(!node(rewires.get(2), replacement).visiblyReachable(), "Leaving the block should release the local root");
            check(node(rewires.get(2), b.id()).visiblyReachable(), "Restored path should remove the grey state");
            check(entries.stream().anyMatch(f -> f.to()==replacement && f.method().endsWith(".increase()")
                && node(f,replacement).visiblyReachable()), "An active receiver must be rooted");

            check(Files.exists(project.resolve("done")), "Scenario did not complete");
            Frame after = await(session, seq);
            check(after.nodes().stream().filter(n -> n.id() == b.id()).flatMap(n -> n.fields().stream())
                .anyMatch(f -> f.name().equals("number") && f.value().equals("22")), "Updated field value");
            check(after.activities().stream().noneMatch(c -> c.object() != 0), "Instance call stack must be empty");
            seq = after.sequence();
            control(session, seq, 0, "", true);
            Files.createFile(project.resolve("go2"));
            Frame pending = await(session, seq);
            while (pending.kind() == Kind.SNAPSHOT) {
                seq = pending.sequence();
                control(session, seq, 0, "", true);
                pending = await(session, seq);
            }
            Thread.sleep(250);
            check(Wire.readFrame(session.resolve("frame")).sequence() == pending.sequence()
                && !Files.exists(project.resolve("done2")), "Pause must also hold at original speed");
            control(session, pending.sequence(), 0, "", true);
            Frame nextStep = await(session, pending.sequence());
            Thread.sleep(250);
            check(nextStep.kind()!=Kind.SNAPSHOT && Wire.readFrame(session.resolve("frame")).sequence()==nextStep.sequence()
                && !Files.exists(project.resolve("done2")), "Stepping must also pause again at original speed");
            // Close the UI during an unacknowledged event; it must release the user thread.
            Files.deleteIfExists(session.resolve("control"));
            waitFile(project.resolve("done2"), 100);
            control(session, 0, 0);
            Frame fast = await(session, nextStep.sequence());
            check(fast.kind() == Kind.SNAPSHOT, "Original speed should only produce snapshots");
            Files.createFile(project.resolve("go3"));
            waitFile(project.resolve("done3"), 300);
            Frame released = await(session, fast.sequence());
            for (int attempt=0; attempt<30 && released.nodes().stream().noneMatch(n -> n.id()==a.id() && n.name().equals("umbenannt")); attempt++) {
                control(session,released.sequence(),0);
                released=await(session,released.sequence());
            }
            check(released.nodes().stream().anyMatch(n -> n.id()==a.id() && n.name().equals("umbenannt")), "Bench name should update");
            String gcToken = UUID.randomUUID().toString();
            control(session, released.sequence(), 0, gcToken);
            Frame gc = await(session, released.sequence());
            for (int attempt=0; attempt<30 && (!gc.gcCompleted().equals(gcToken)
                || gc.nodes().stream().anyMatch(n -> n.id()==collectible)
                || !gc.reclaimed().contains(collectible)); attempt++) {
                control(session,gc.sequence(),0,gcToken);
                gc=await(session,gc.sequence());
            }
            check(gc.gcCompleted().equals(gcToken), "Project VM should acknowledge the manual GC request");
            check(gc.nodes().stream().noneMatch(n -> n.id()==collectible), "Collected object must disappear");
            check(gc.reclaimed().contains(collectible) && !gc.reclaimed().contains(a.id()) && !gc.reclaimed().contains(b.id()),
                "Only actually collected sequence participants may end their lifelines");
            check(node(gc,a.id()).visiblyReachable() && node(gc,b.id()).visiblyReachable(),
                "Manual GC must keep objects rooted on the object bench");
            control(session, gc.sequence(), 0);
            Files.createFile(project.resolve("compile"));
            waitFile(project.resolve("compiled"), 100);
            Frame clearing = await(session, gc.sequence());
            while (!clearing.nodes().isEmpty()) clearing = await(session, clearing.sequence());
            check(clearing.activities().isEmpty(), "Recompiling must retire old call frames along with their objects");
            check(clearing.generation() > gc.generation(), "Recompiling must start a new diagram history");
            check(clearing.reclaimed().isEmpty(), "Recompiling must retire old collection notifications");
            Files.createFile(project.resolve("recreate"));
            Frame rebuilt = await(session, clearing.sequence());
            while (rebuilt.nodes().isEmpty()) rebuilt = await(session, rebuilt.sequence());
            check(rebuilt.nodes().size() == 1 && rebuilt.nodes().getFirst().id() != a.id()
                && rebuilt.nodes().getFirst().name().equals("umbenannt"),
                "Only the new loader and its bench entries should appear after compiling");
            Files.deleteIfExists(session.resolve("control"));
            Files.createFile(project.resolve("quit"));
            check(process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0, "VM failed to stop");
            System.out.println("PASS: object graph, call/return, pause and single steps, GC, rewires, constructors and class loader reset");
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor();
            }
        }
    }
    private static Node node(Frame f, long id) {
        return f.nodes().stream().filter(n -> n.id()==id).findFirst().orElseThrow();
    }

    private static SourcePosition sourceLine(String statement) throws Exception {
        List<String> lines = Files.readAllLines(Path.of("src/test/fixture/Scenario.java"));
        int index = lines.stream().map(String::strip).toList().indexOf(statement);
        check(index >= 0,"Missing expected fixture line " + statement);
        return new SourcePosition("Scenario$Counter","Scenario.java",index + 1);
    }
    private static void control(Path dir, long sequence, int delay) throws Exception {
        control(dir, sequence, delay, "");
    }
    private static void control(Path dir, long sequence, int delay, String gcRequest) throws Exception {
        control(dir, sequence, delay, gcRequest, false);
    }
    private static void control(Path dir, long sequence, int delay, String gcRequest, boolean paused) throws Exception {
        Wire.writeControl(dir.resolve("control"), new Control("test", sequence, System.currentTimeMillis(),
            delay, gcRequest, false, paused));
    }
    private static Frame await(Path dir, long sequence) throws Exception {
        for (int i = 0; i < 500; i++) {
            try {
                Frame f = Wire.readFrame(dir.resolve("frame"));
                if (f.sequence() > sequence) return f;
            } catch (java.io.IOException ignored) {}
            Thread.sleep(10);
        }
        throw new AssertionError("Timed out waiting for frame after " + sequence);
    }
    private static void waitFile(Path file) throws Exception {
        waitFile(file, 500);
    }
    private static void waitFile(Path file, int attempts) throws Exception {
        for (int i = 0; i < attempts && !Files.exists(file); i++) Thread.sleep(10);
        check(Files.exists(file), "Missing " + file);
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
