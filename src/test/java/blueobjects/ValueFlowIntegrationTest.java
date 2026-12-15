package blueobjects;

import blueobjects.protocol.Wire;
import blueobjects.protocol.Wire.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

public final class ValueFlowIntegrationTest {
    public static void main(String[] args) throws Exception {
        Path jar = Path.of(args[0]).toAbsolutePath();
        Path project = Path.of(args[1]).toRealPath();
        Path exchange = Path.of(args[2]).toAbsolutePath();
        System.setProperty("blueobjects.home",exchange.toString());
        Path driver = Path.of(ValueFlowIntegrationTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),
            "-Xverify:all","-Dblueobjects.home="+exchange,"-javaagent:"+jar,
            "-cp",driver.toString(),"blueobjects.ProjectVmLauncher","ValueScenario")
            .directory(project.toFile()).inheritIO().start();
        try {
            waitFor(project.resolve("values-ready"));
            Path root = Wire.projectDirectory(project);
            Path session = root.resolve(Wire.readSession(root));
            control(session,0,false);
            Frame initial = await(session,0);
            long piece = initial.nodes().stream().filter(n -> n.name().equals("meinStueck")).findFirst().orElseThrow().id();

            Files.createFile(project.resolve("values-off"));
            List<Frame> off = collect(session,initial.sequence(),project.resolve("values-off-done"),false);
            check(off.stream().anyMatch(f -> f.kind()==Kind.ENTER && method(f,"nothing")),"Disabled call was not observed");
            check(off.stream().allMatch(f -> f.transfer().isEmpty()),"Opt-in must not publish values while off");
            checkMethodReferences(off);

            long seq=off.getLast().sequence();
            control(session,seq,true);
            Frame ready=await(session,seq);
            while (ready.kind()!=Kind.SNAPSHOT) {
                control(session,ready.sequence(),true);
                ready=await(session,ready.sequence());
            }
            control(session,ready.sequence(),true);
            Files.createFile(project.resolve("values-on"));
            List<Frame> on=collect(session,ready.sequence(),project.resolve("values-on-done"),true);

            Frame call = find(on,Kind.ENTER,"inspect");
            check(new Binding(BindingKind.FIELD,call.from(),"ValueScenario$Sender.receiver").equals(call.origins().receiver()),
                "The receiver comes from receiver even though the argument field is read later");
            Binding argument = new Binding(BindingKind.FIELD,call.from(),"ValueScenario$Sender.original");
            check(call.origins().arguments().equals(List.of(new ArgumentOrigin("first",piece,argument),
                new ArgumentOrigin("second",piece,argument))), "Argument origins belong to their consumed slots");
            List<TransferValue> values=call.transfer().values();
            check(values.size() == Wire.MAX_TRANSFER_VALUES && call.transfer().omitted()==1,"Bounded value packet");
            check(values.get(0).parameter().equals("first") && values.get(1).parameter().equals("second")
                && values.get(0).reference()==piece && values.get(1).reference()==piece,"Named parameter aliases must share identity");
            scalar(values.get(2),"amount","9000000001");
            scalar(values.get(3),"factor","2.5");
            scalar(values.get(4),"text","\"Hallo\\nJava\"");
            scalar(values.get(5),"absent","null");
            scalar(values.get(7),"tail","7");
            long external=values.get(6).reference();
            check(external!=0 && call.nodes().stream().noneMatch(n -> n.id()==external),"Boxed Object is a reference, not a primitive or new card");
            check(find(on,Kind.EXIT,"inspect").transfer().values().getFirst().reference()==piece,"Returned reference must be the same object");
            check(find(on,Kind.ENTER,"echo").transfer().values().getFirst().reference()==external
                && find(on,Kind.EXIT,"echo").transfer().values().getFirst().reference()==external,"External identity must survive argument and return");
            scalar(find(on,Kind.EXIT,"wide").transfer().values().getFirst(),"","9000000002");
            scalar(find(on,Kind.EXIT,"fraction").transfer().values().getFirst(),"","1.25");
            scalar(find(on,Kind.EXIT,"invert").transfer().values().getFirst(),"","false");
            scalar(find(on,Kind.EXIT,"letter").transfer().values().getFirst(),"","'A'");
            scalar(find(on,Kind.EXIT,"empty").transfer().values().getFirst(),"","null");
            check(find(on,Kind.EXIT,"nothing").transfer().isEmpty() && find(on,Kind.EXIT,"throwing").transfer().isEmpty(),
                "Void and exceptional exits do not produce return values");
            Frame creation=on.stream().filter(f->f.kind()==Kind.CREATE && !f.transfer().isEmpty()).findFirst().orElseThrow();
            scalar(creation.transfer().values().getFirst(),"value","123");
            check(on.stream().filter(f->f.kind()==Kind.SNAPSHOT || f.kind()==Kind.REWIRE || f.kind()==Kind.CONSTRUCTOR_EXIT)
                .allMatch(f->f.transfer().isEmpty()),"Only calls, creation and successful result exits carry packets");

            Files.deleteIfExists(session.resolve("control"));
            Files.createFile(project.resolve("values-quit"));
            check(process.waitFor(5,TimeUnit.SECONDS) && process.exitValue()==0,"Project VM did not stop");
            System.out.println("PASS: values, active and waiting method references, lexical scope and reference returns");
        } finally {
            if (process.isAlive()) { process.destroyForcibly(); process.waitFor(); }
        }
    }

    private static void checkMethodReferences(List<Frame> frames) {
        Frame entry = find(frames,Kind.ENTER,"hold");
        long target = piece(entry,501).id();
        check(piece(entry,501).visiblyReachable() && references(entry,"hold").contains(new MethodReference("target",target,true)),
            "A parameter beyond the value display limit must keep its object reachable");
        Frame copy = frames.stream().filter(f -> f.kind()==Kind.LOCAL_WRITE && f.to()==target && f.field().equals("held"))
            .findFirst().orElseThrow();
        check(references(copy,"hold").containsAll(List.of(new MethodReference("held",target,false),
            new MethodReference("target",target,true))), "Storing a copy must show both holders of one object");
        List<Frame> echoes = frames.stream().filter(f -> f.kind()==Kind.ENTER && method(f,"echo")).toList();
        Frame echo = echoes.getFirst();
        check(references(echo,"hold").equals(List.of(new MethodReference("held",target,false))),
            "A local in the waiting caller keeps its object, and the reassigned parameter must disappear");
        check(references(echo,"echo").contains(new MethodReference("reference",target,true)) && piece(echo,501).visiblyReachable(),
            "Copying the reference must give both frames the same object without dimming it");
        Frame scoped = echoes.get(1);
        long scopedId = piece(scoped,502).id();
        check(references(scoped,"hold").contains(new MethodReference("scoped",scopedId,false)),
            "A block-local reference must be visible inside its scope");
        Frame reused = frames.stream().filter(f -> f.kind()==Kind.LOCAL_WRITE && f.field().equals("afterBlock"))
            .findFirst().orElseThrow();
        check(references(reused,"hold").contains(new MethodReference("afterBlock",target,false))
            && references(reused,"hold").stream().noneMatch(r -> r.target()==scopedId)
            && !piece(reused,502).visiblyReachable(), "A local write after a block must release expired roots immediately");
        Frame afterScope = frames.stream().filter(f -> f.kind()==Kind.ENTER && method(f,"nothing")).reduce((a,b) -> b).orElseThrow();
        check(references(afterScope,"hold").stream().noneMatch(r -> r.target()==scopedId)
            && !piece(afterScope,502).visiblyReachable(),"Leaving the scope must release its visible root");
        Frame returning = find(frames,Kind.EXIT,"fresh");
        long returned = piece(returning,503).id();
        check(piece(returning,503).visiblyReachable() && returning.resultReference()==returned,
            "A reference being returned has a visible expression value with values disabled");
        Frame received = echoes.getLast();
        check(piece(received,503).visiblyReachable()
            && references(received,"hold").contains(new MethodReference("returned",returned,false)),
            "The returned reference must remain reachable through the receiving variable");
        Frame direct = frames.stream().filter(f -> f.kind()==Kind.NEW_RESULT
            && f.nodes().stream().anyMatch(n -> n.id()==f.resultReference() && n.fields().stream()
                .anyMatch(field -> field.name().equals("value") && field.value().equals("504"))))
            .findFirst().orElseThrow();
        check(!piece(direct,504).onBench() && direct.activities().stream().noneMatch(a -> a.method().contains("__SHELL")),
            "The BlueJ shell can produce a new value before it enters the object bench");
        Frame failed = frames.stream().filter(f -> f.kind()==Kind.CONSTRUCTOR_EXIT && f.nodes().stream()
            .anyMatch(n -> n.id()==f.from() && n.fields().stream().anyMatch(field -> field.value().equals("-1"))))
            .findFirst().orElseThrow();
        check(frames.stream().noneMatch(f -> f.resultReference()==failed.from()),
            "A failed constructor must never expose an expression result");
    }

    private static Node piece(Frame frame, int value) {
        return frame.nodes().stream().filter(n -> n.type().endsWith("$Piece")
            && n.fields().stream().anyMatch(f -> f.name().equals("value") && f.value().equals(Integer.toString(value))))
            .findFirst().orElseThrow();
    }

    private static List<MethodReference> references(Frame frame, String name) {
        return frame.activities().stream().filter(a -> a.method().contains("."+name+"(")).findFirst().orElseThrow().references();
    }

    private static List<Frame> collect(Path session,long seq,Path done,boolean enabled) throws Exception {
        List<Frame> frames=new ArrayList<>();
        long deadline=System.nanoTime()+12_000_000_000L;
        while (!Files.exists(done) && System.nanoTime()<deadline) {
            Frame frame=await(session,seq);
            frames.add(frame);
            seq=frame.sequence();
            control(session,seq,enabled);
        }
        check(Files.exists(done),"Project did not complete");
        return frames;
    }
    private static Frame find(List<Frame> frames,Kind kind,String name) {
        return frames.stream().filter(f->f.kind()==kind && method(f,name)).findFirst().orElseThrow();
    }
    private static boolean method(Frame frame,String name) { return frame.method().contains("."+name+"("); }
    private static void scalar(TransferValue value,String parameter,String text) {
        check(value.reference()==0 && value.parameter().equals(parameter) && value.text().equals(text),
            "Unexpected scalar: "+value+"; expected "+parameter+" = "+text);
    }
    private static void control(Path dir,long seq,boolean enabled) throws Exception {
        Wire.writeControl(dir.resolve("control"),new Control("values-test",seq,System.currentTimeMillis(),180,"",enabled,false));
    }
    private static Frame await(Path dir,long seq) throws Exception {
        for(int i=0;i<500;i++) {
            try {
                Frame frame=Wire.readFrame(dir.resolve("frame"));
                if(frame.sequence()>seq) return frame;
            } catch(java.io.IOException ignored) {}
            Thread.sleep(10);
        }
        throw new AssertionError("Timed out waiting for frame after "+seq);
    }
    private static void waitFor(Path path) throws Exception {
        for(int i=0;i<500&&!Files.exists(path);i++) Thread.sleep(10);
        check(Files.exists(path),"Missing "+path);
    }
    private static void check(boolean result,String message) { if(!result) throw new AssertionError(message); }
}
