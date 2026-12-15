package blueobjects.protocol;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import static java.nio.file.StandardCopyOption.*;

public final class Wire {
    private Wire() {}
    public static final int MAX_OBJECTS = 60;
    public static final int MAX_FIELDS = 20;
    public static final int MAX_METHODS = 40;
    public static final int MAX_TRANSFER_VALUES = 8;
    public static final int MIN_DELAY = 100;
    public static final int MAX_DELAY = 2000;
    public static final long LEASE_MS = 3000;
    public static final int MAX_FRAME_REFERENCES = 256;
    public static final int MAX_SEQUENCE_MESSAGES = 160;
    public static final int MAX_SEQUENCE_OBJECTS = MAX_SEQUENCE_MESSAGES * 2;
    public static final int VERSION = 13;

    public record Field(String key, String name, String value, long target) {}
    public record Node(long id, String name, String type, List<Field> fields, List<String> methods,
                       boolean visiblyReachable, boolean onBench) {
        public Node(long id, String name, String type, List<Field> fields, List<String> methods, boolean visiblyReachable) {
            this(id, name, type, fields, methods, visiblyReachable, false);
        }
    }
    public record MethodReference(String name, long target, boolean parameter) {}
    public record SourcePosition(String owner, String file, int line) {}
    public enum BindingKind { FIELD, VARIABLE, THIS }
    public record Binding(BindingKind kind, long object, String slot) {}
    public record ArgumentOrigin(String parameter, long target, Binding binding) {}
    public record CallOrigins(Binding receiver, List<ArgumentOrigin> arguments) {
        public static final CallOrigins EMPTY = new CallOrigins(null, List.of());
    }
    public record Activity(long thread, long object, String method, boolean running, List<MethodReference> references) {
        public Activity(long thread, long object, String method, boolean running) {
            this(thread, object, method, running, List.of());
        }
    }
    public record TransferValue(String parameter, String text, long reference) {}
    public record Transfer(List<TransferValue> values, int omitted) {
        public static final Transfer EMPTY = new Transfer(List.of(), 0);
        public boolean isEmpty() { return values.isEmpty(); }
    }
    public enum Kind { SNAPSHOT, ENTER, EXIT, REWIRE, CREATE, CONSTRUCTOR_EXIT, NEW_RESULT, LOCAL_WRITE }
    public record Frame(long sequence, Kind kind, long from, long to, String method, String caller,
                        long previousTarget, String field, int duration, List<Node> nodes, List<Activity> activities,
                        String gcCompleted, Transfer transfer, long thread, long resultReference, CallOrigins origins,
                        SourcePosition source, long generation, String exception, List<Long> reclaimed) {
        public Frame(long sequence, Kind kind, long from, long to, String method, String caller,
                     long previousTarget, String field, int duration, List<Node> nodes, List<Activity> activities,
                     String gcCompleted, Transfer transfer, long thread, long resultReference, CallOrigins origins,
                     SourcePosition source, long generation, String exception) {
            this(sequence, kind, from, to, method, caller, previousTarget, field, duration, nodes, activities,
                gcCompleted, transfer, thread, resultReference, origins, source, generation, exception, List.of());
        }
        public Frame(long sequence, Kind kind, long from, long to, String method, String caller,
                     long previousTarget, String field, int duration, List<Node> nodes, List<Activity> activities,
                     String gcCompleted, Transfer transfer, long thread, long resultReference, CallOrigins origins,
                     SourcePosition source) {
            this(sequence, kind, from, to, method, caller, previousTarget, field, duration, nodes, activities,
                gcCompleted, transfer, thread, resultReference, origins, source, 0, "");
        }
        public Frame(long sequence, Kind kind, long from, long to, String method, String caller,
                     long previousTarget, String field, int duration, List<Node> nodes, List<Activity> activities,
                     String gcCompleted, Transfer transfer, long thread, long resultReference, CallOrigins origins) {
            this(sequence, kind, from, to, method, caller, previousTarget, field, duration, nodes, activities,
                gcCompleted, transfer, thread, resultReference, origins, null);
        }
        public Frame(long sequence, Kind kind, long from, long to, String method, String caller,
                     long previousTarget, String field, int duration, List<Node> nodes, List<Activity> activities,
                     String gcCompleted, Transfer transfer, long thread, long resultReference) {
            this(sequence, kind, from, to, method, caller, previousTarget, field, duration, nodes, activities,
                gcCompleted, transfer, thread, resultReference, CallOrigins.EMPTY);
        }
        public Frame(long sequence, Kind kind, long from, long to, String method, String caller,
                     long previousTarget, String field, int duration, List<Node> nodes, List<Activity> activities,
                     String gcCompleted, Transfer transfer) {
            this(sequence, kind, from, to, method, caller, previousTarget, field, duration, nodes, activities,
                gcCompleted, transfer, 0, 0);
        }
    }
    public record Control(String client, long acknowledged, long heartbeat, int delay, String gcRequest, boolean showValues, boolean paused) {
        public boolean live() {
            long age = System.currentTimeMillis() - heartbeat;
            return age >= -1000 && age < LEASE_MS;
        }
    }

    public static Path projectDirectory(Path project) throws IOException {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(project.toRealPath().toString().getBytes(StandardCharsets.UTF_8));
            return Path.of(System.getProperty("blueobjects.home",
                Path.of(System.getProperty("user.home"), ".blueobjects").toString()),
                HexFormat.of().formatHex(hash));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    public static void write(Path destination, Writer writer) throws IOException {
        Path temp = Files.createTempFile(destination.getParent(), ".write-", ".tmp");
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))) {
                writer.write(out);
            }
            for (int attempt = 0;; attempt++) {
                try {
                    try { Files.move(temp, destination, ATOMIC_MOVE, REPLACE_EXISTING); }
                    catch (AtomicMoveNotSupportedException e) { Files.move(temp, destination, REPLACE_EXISTING); }
                    break;
                } catch (AccessDeniedException e) {
                    // Antivirus and readers can briefly hold a file open on Windows.
                    if (attempt == 4) throw e;
                    try { Thread.sleep(5); }
                    catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException(interrupted);
                    }
                }
            }
        } finally { Files.deleteIfExists(temp); }
    }

    @FunctionalInterface public interface Writer { void write(DataOutputStream out) throws IOException; }

    public static void writeControl(Path path, Control control) throws IOException {
        write(path, out -> {
            out.writeInt(VERSION); out.writeUTF(control.client); out.writeLong(control.acknowledged);
            out.writeLong(control.heartbeat); out.writeInt(control.delay); out.writeUTF(control.gcRequest); out.writeBoolean(control.showValues); out.writeBoolean(control.paused);
        });
    }

    public static Control readControl(Path path) throws IOException {
        try (var in = input(path)) {
            version(in);
            var control = new Control(in.readUTF(), in.readLong(), in.readLong(), in.readInt(), in.readUTF(), in.readBoolean(), in.readBoolean());
            if (control.delay < 0 || control.delay > MAX_DELAY) throw new IOException("Invalid delay");
            return control;
        }
    }

    public static void writeFrame(Path path, Frame f) throws IOException {
        write(path, out -> {
            out.writeInt(VERSION); out.writeLong(f.sequence); out.writeByte(f.kind.ordinal());
            out.writeLong(f.from); out.writeLong(f.to); out.writeUTF(f.method); out.writeUTF(f.caller); out.writeLong(f.previousTarget); out.writeUTF(f.field); out.writeInt(f.duration);
            out.writeLong(f.thread); out.writeLong(f.resultReference);
            out.writeLong(f.generation); out.writeUTF(f.exception);
            out.writeInt(f.reclaimed.size());
            for (long id : f.reclaimed) out.writeLong(id);
            out.writeBoolean(f.source != null);
            if (f.source != null) {
                out.writeUTF(f.source.owner); out.writeUTF(f.source.file); out.writeInt(f.source.line);
            }
            out.writeBoolean(f.origins.receiver != null);
            if (f.origins.receiver != null) writeBinding(out, f.origins.receiver);
            out.writeInt(f.origins.arguments.size());
            for (ArgumentOrigin argument : f.origins.arguments) {
                out.writeUTF(argument.parameter); out.writeLong(argument.target); writeBinding(out, argument.binding);
            }
            out.writeInt(f.nodes.size());
            for (Node node : f.nodes) {
                out.writeLong(node.id); out.writeUTF(node.name); out.writeUTF(node.type);
                out.writeBoolean(node.visiblyReachable); out.writeBoolean(node.onBench); out.writeInt(node.fields.size());
                for (Field field : node.fields) {
                    out.writeUTF(field.key); out.writeUTF(field.name); out.writeUTF(field.value); out.writeLong(field.target);
                }
                out.writeInt(node.methods.size());
                for (String method : node.methods) out.writeUTF(method);
            }
            out.writeInt(f.activities.size());
            for (Activity activity : f.activities) {
                out.writeLong(activity.thread); out.writeLong(activity.object);
                out.writeUTF(activity.method); out.writeBoolean(activity.running);
                out.writeInt(activity.references.size());
                for (MethodReference reference : activity.references) {
                    out.writeUTF(reference.name); out.writeLong(reference.target); out.writeBoolean(reference.parameter);
                }
            }
            out.writeUTF(f.gcCompleted);
            out.writeInt(f.transfer.omitted);
            out.writeInt(f.transfer.values.size());
            for (TransferValue value : f.transfer.values) {
                out.writeUTF(value.parameter); out.writeUTF(value.text); out.writeLong(value.reference);
            }
        });
    }

    public static Frame readFrame(Path path) throws IOException {
        try (var in = input(path)) {
            version(in);
            long seq = in.readLong();
            int kind = in.readUnsignedByte();
            if (kind >= Kind.values().length) throw new IOException("Invalid event kind");
            long from = in.readLong(), to = in.readLong();
            String method = in.readUTF(), caller = in.readUTF();
            long previousTarget = in.readLong(); String field = in.readUTF(); int duration = in.readInt();
            long threadId = in.readLong(), resultReference = in.readLong();
            long generation = in.readLong();
            String exception = in.readUTF();
            List<Long> reclaimed = new ArrayList<>();
            for (int n = count(in, MAX_SEQUENCE_OBJECTS); n > 0; n--) reclaimed.add(in.readLong());
            SourcePosition source = in.readBoolean() ? new SourcePosition(in.readUTF(), in.readUTF(), in.readInt()) : null;
            if (source != null && (source.line <= 0 || source.line > 65535)) throw new IOException("Invalid source line");
            Binding receiver = in.readBoolean() ? readBinding(in) : null;
            List<ArgumentOrigin> arguments = new ArrayList<>();
            for (int n = count(in, 255); n > 0; n--) {
                arguments.add(new ArgumentOrigin(in.readUTF(), in.readLong(), readBinding(in)));
            }
            if (duration < 0 || duration > MAX_DELAY) throw new IOException("Invalid event duration");
            List<Node> nodes = new ArrayList<>();
            for (int n = count(in, MAX_OBJECTS); n > 0; n--) {
                long id = in.readLong(); String name = in.readUTF(), type = in.readUTF();
                boolean visiblyReachable = in.readBoolean(), onBench = in.readBoolean();
                List<Field> fields = new ArrayList<>();
                for (int m = count(in, MAX_FIELDS); m > 0; m--) {
                    fields.add(new Field(in.readUTF(), in.readUTF(), in.readUTF(), in.readLong()));
                }
                List<String> methods = new ArrayList<>();
                for (int m = count(in, MAX_METHODS); m > 0; m--) methods.add(in.readUTF());
                nodes.add(new Node(id, name, type, List.copyOf(fields), List.copyOf(methods), visiblyReachable, onBench));
            }
            List<Activity> activities = new ArrayList<>();
            for (int n = count(in, 1000); n > 0; n--) {
                long thread = in.readLong(), object = in.readLong();
                String activityMethod = in.readUTF();
                boolean running = in.readBoolean();
                List<MethodReference> references = new ArrayList<>();
                for (int m = count(in, MAX_FRAME_REFERENCES); m > 0; m--) {
                    references.add(new MethodReference(in.readUTF(), in.readLong(), in.readBoolean()));
                }
                activities.add(new Activity(thread, object, activityMethod, running, List.copyOf(references)));
            }
            String gcCompleted = in.readUTF();
            int omitted = count(in, 255);
            List<TransferValue> values = new ArrayList<>();
            for (int n = count(in, MAX_TRANSFER_VALUES); n > 0; n--)
                values.add(new TransferValue(in.readUTF(), in.readUTF(), in.readLong()));
            return new Frame(seq, Kind.values()[kind], from, to, method, caller, previousTarget, field, duration,
                List.copyOf(nodes), List.copyOf(activities), gcCompleted, new Transfer(List.copyOf(values), omitted),
                threadId, resultReference, new CallOrigins(receiver, List.copyOf(arguments)), source, generation, exception,
                List.copyOf(reclaimed));
        }
    }

    private static void writeBinding(DataOutputStream out, Binding binding) throws IOException {
        out.writeByte(binding.kind.ordinal()); out.writeLong(binding.object); out.writeUTF(binding.slot);
    }

    private static Binding readBinding(DataInputStream in) throws IOException {
        int kind = in.readUnsignedByte();
        if (kind >= BindingKind.values().length) throw new IOException("Invalid binding kind");
        return new Binding(BindingKind.values()[kind], in.readLong(), in.readUTF());
    }

    public static String readSession(Path dir) throws IOException {
        try (var in = input(dir.resolve("session"))) {
            version(in);
            String session = in.readUTF();
            if (!session.matches("[0-9a-f-]{36}")) throw new IOException("Invalid session");
            long pid = in.readLong();
            if (ProcessHandle.of(pid).filter(ProcessHandle::isAlive).isEmpty())
                throw new IOException("Project VM stopped");
            return session;
        }
    }

    public static void writeSession(Path dir, String session) throws IOException {
        write(dir.resolve("session"), out -> {
            out.writeInt(VERSION); out.writeUTF(session); out.writeLong(ProcessHandle.current().pid());
        });
    }

    private static DataInputStream input(Path path) throws IOException {
        return new DataInputStream(new BufferedInputStream(Files.newInputStream(path)));
    }
    private static void version(DataInputStream in) throws IOException {
        if (in.readInt() != VERSION) throw new IOException("Incompatible protocol");
    }
    private static int count(DataInputStream in, int max) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > max) throw new IOException("Invalid count");
        return count;
    }
}
