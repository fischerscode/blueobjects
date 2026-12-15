package blueobjects.agent;

import blueobjects.protocol.Wire;
import blueobjects.protocol.MethodNames;
import blueobjects.protocol.Wire.*;
import java.io.IOException;
import java.lang.ref.*;
import java.lang.reflect.Modifier;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.ConcurrentHashMap;

public final class RuntimeTrace {
    private static volatile RuntimeTrace instance;
    private final Path dir, project;
    private final ReentrantLock lock = new ReentrantLock();
    private final ReferenceQueue<Object> collected = new ReferenceQueue<>();
    private final Map<Identity, Tracked> objects = new LinkedHashMap<>();
    private final Map<Identity, Tracked> externalReferences = new HashMap<>();
    private final Set<String> automaticNames = new HashSet<>();
    private final Map<String, Integer> nameCounters = new HashMap<>();
    private final Map<BenchKey, WeakReference<Object>> bench = new ConcurrentHashMap<>();
    private final Map<Long, Deque<Call>> stacks = new HashMap<>();
    private final SequencedMap<Long, Boolean> sequenceObjects = new LinkedHashMap<>();
    private final ClassValue<Boolean> projectClass = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return ProjectTransformer.belongsTo(project, type.getProtectionDomain());
        }
    };
    private final ClassValue<List<String>> instanceMethods = new ClassValue<>() {
        @Override protected List<String> computeValue(Class<?> cls) {
            Map<String, String> methods = new LinkedHashMap<>();
            for (Class<?> type = cls; type != null && projectClass.get(type); type = type.getSuperclass()) {
                try {
                    Arrays.stream(type.getDeclaredMethods())
                        .filter(m -> !Modifier.isStatic(m.getModifiers()) && !Modifier.isAbstract(m.getModifiers()) && !m.isSynthetic())
                        .map(MethodNames::signature)
                        .sorted(Comparator.comparing(MethodNames::display).thenComparing(m -> m))
                        .forEach(m -> methods.putIfAbsent(MethodNames.memberKey(m), m));
                } catch (RuntimeException | LinkageError ignored) {}
            }
            return methods.values().stream().limit(Wire.MAX_METHODS).toList();
        }
    };
    private final ClassValue<Map<String, Optional<java.lang.reflect.Field>>> writeFields = new ClassValue<>() {
        @Override protected Map<String, Optional<java.lang.reflect.Field>> computeValue(Class<?> type) {
            return new ConcurrentHashMap<>();
        }
    };
    private long nextObject = 1, sequence, generation;
    private long lastSnapshot;
    private volatile Control lease;
    private volatile ClassLoader projectLoader;
    private ClassLoader tracedLoader;
    private boolean published;
    private String completedGc = "";
    private static final class Call {
        static Call ignored() { return new Call(0, "", List.of(), "", "", 0); }
        final long object;
        final String method;
        final String owner, sourceFile;
        int line;
        List<MethodReference> references;
        long returned;
        Map<Integer, ReadReference> reads;
        Invocation nextInvocation;

        Call(long object, String method, List<MethodReference> references, String owner, String sourceFile, int line) {
            this.object = object;
            this.method = method;
            this.references = references;
            this.owner = owner;
            this.sourceFile = sourceFile;
            this.line = line;
        }

        SourcePosition position(int line) {
            return line > 0 && !sourceFile.isEmpty() ? new SourcePosition(owner,sourceFile,line) : null;
        }
    }
    private record ReadReference(long target, Binding binding) {}
    private record Invocation(String owner, String member, ReadReference receiver, ReadReference[] arguments) {}
    private record RawTransfer(Object[] values, String names, int primitiveMask, int count) {}
    private record BenchKey(String scope, String name) {}
    private static final class Tracked {
        final long id;
        final String stem;
        String name;
        boolean creationObserved;
        Tracked(long id, String stem, String name) { this.id = id; this.stem = stem; this.name = name; }
    }

    static void start(Path project) throws IOException {
        var root = Wire.projectDirectory(project);
        Files.createDirectories(root);
        String session = UUID.randomUUID().toString();
        Path dir = Files.createDirectory(root.resolve(session));
        var runtime = new RuntimeTrace(project, dir);
        Wire.writeSession(root, session);
        instance = runtime;
        Thread.ofPlatform().daemon().name("BlueObjects snapshots").start(runtime::refresh);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            for (String name : List.of("frame", "control")) {
                try { Files.deleteIfExists(dir.resolve(name)); } catch (IOException ignored) {}
            }
            try { Files.deleteIfExists(dir); } catch (IOException ignored) {}
        }, "BlueObjects cleanup"));
    }

    private RuntimeTrace(Path project, Path dir) { this.project = project; this.dir = dir; }

    public static void enter(Class<?> owner, Object receiver, String method, Object[] arguments, String names,
                             int primitiveMask, String sourceFile, int line) {
        RuntimeTrace runtime = instance;
        if (runtime != null) {
            try {
                RawTransfer transfer = arguments != null && runtime.capturesValues()
                    ? new RawTransfer(Arrays.copyOf(arguments, Math.min(arguments.length, Wire.MAX_TRANSFER_VALUES)),
                        names, primitiveMask, arguments.length) : null;
                runtime.enterMethod(owner, receiver, method, arguments, names, transfer, sourceFile, line);
            } catch (RuntimeException | LinkageError ignored) {}
        }
    }

    public static void locals(Object[] values, String names, int line) {
        RuntimeTrace runtime = instance;
        if (runtime != null) {
            try { runtime.updateLocals(values, names, line); }
            catch (RuntimeException | LinkageError ignored) {}
        }
    }

    public static void exit(int line) {
        RuntimeTrace runtime = instance;
        if (runtime != null) {
            try { runtime.exitMethod(null, null, line, ""); }
            catch (RuntimeException | LinkageError ignored) {}
        }
    }

    public static void exitThrown(Throwable thrown, int line) {
        RuntimeTrace runtime = instance;
        if (runtime != null) {
            try {
                String type = thrown.getClass().getName();
                runtime.exitMethod(null, null, line, type.substring(type.lastIndexOf('.') + 1));
            } catch (RuntimeException | LinkageError ignored) {}
        }
    }

    public static void exitValue(Object value, boolean primitive, int line) {
        RuntimeTrace runtime = instance;
        if (runtime != null) {
            try {
                RawTransfer transfer = runtime.capturesValues()
                    ? new RawTransfer(new Object[]{value}, "", primitive ? 1 : 0, 1) : null;
                runtime.exitMethod(transfer, primitive ? null : value, line, "");
            } catch (RuntimeException | LinkageError ignored) {}
        }
    }

    public static void newResult(Object value) {
        RuntimeTrace runtime = instance;
        if (runtime != null) {
            try { runtime.recordNewResult(value); }
            catch (RuntimeException | LinkageError ignored) {}
        }
    }

    public static void discardResult(Object value) {
        RuntimeTrace runtime = instance;
        if (runtime == null || value == null) return;
        runtime.lock.lock();
        try {
            Call active = runtime.activeCall();
            if (active == null || active.returned == 0) return;
            Tracked tracked = runtime.objects.get(new Identity(value,null));
            if (tracked != null && active.returned == tracked.id) active.returned = 0;
        } finally { runtime.lock.unlock(); }
    }

    public static void localWritten(Object value, String name, boolean parameter, int line) {
        RuntimeTrace runtime = instance;
        if (runtime != null) {
            try { runtime.recordLocalWrite(value, name, parameter, line); }
            catch (RuntimeException | LinkageError ignored) {}
        }
    }

    public static void readReference(Object owner, Object value, int site, String slot) {
        RuntimeTrace runtime = instance;
        if (runtime == null) return;
        try { runtime.recordRead(owner, value, site, slot); }
        catch (RuntimeException | LinkageError ignored) {}
    }

    public static void invokeWithOrigins(String owner, String member, String sources) {
        RuntimeTrace runtime = instance;
        if (runtime == null) return;
        try { runtime.prepareInvocation(owner, member, sources); }
        catch (RuntimeException | LinkageError ignored) {}
    }

    private boolean capturesValues() {
        Control control = lease;
        return control != null && control.showValues() && (control.delay() != 0 || control.paused()) && control.live();
    }

    /** Called by BlueJ after successful insertion/removal in a package's object bench. */
    public static void benchAdded(String scope, String name, Object value) {
        RuntimeTrace runtime = instance;
        if (runtime == null || name == null || value == null) return;
        try { runtime.bench.put(new BenchKey(scope, name), new WeakReference<>(value)); }
        catch (RuntimeException | LinkageError ignored) {}
    }
    public static void benchRemoved(String scope, String name) {
        RuntimeTrace runtime = instance;
        if (runtime == null || name == null) return;
        try { runtime.bench.remove(new BenchKey(scope, name)); }
        catch (RuntimeException | LinkageError ignored) {}
    }

    /** BlueJ replaces its loader and clears all package scopes in one worker action. */
    public static void projectLoaderChanged(ClassLoader loader) {
        RuntimeTrace runtime = instance;
        if (runtime == null) return;
        // The BlueJ worker must stay responsive even while an animation is paused.
        runtime.bench.clear();
        runtime.projectLoader = loader;
    }

    private void synchronizeLoader() {
        ClassLoader current = projectLoader;
        if (current == tracedLoader) return;
        tracedLoader = current;
        generation++;
        objects.clear();
        externalReferences.clear();
        nameCounters.clear();
        automaticNames.clear();
        stacks.clear();
        sequenceObjects.clear();
        lastSnapshot = 0;
    }

    private boolean currentClass(Class<?> type) {
        ClassLoader current = projectLoader;
        if (current == null) return true;
        for (ClassLoader loader = type.getClassLoader(); loader != null; loader = loader.getParent())
            if (loader == current) return true;
        return false;
    }

    public static long beforeReferenceWrite(Object owner, String symbolicField) {
        RuntimeTrace runtime = instance;
        if (runtime == null || owner == null) return -1;
        Control lease = runtime.lease;
        if (lease == null || !lease.live() || (lease.delay() == 0 && !lease.paused())) return -1;
        try {
            if (!runtime.currentClass(owner.getClass()) || !runtime.projectClass.get(owner.getClass())) return -1;
            var field = runtime.resolveField(owner.getClass(), symbolicField);
            if (field == null) return -1;
            Object oldValue = field.get(owner);
            runtime.lock.lock();
            try {
                runtime.synchronizeLoader();
                return runtime.currentClass(owner.getClass()) ? runtime.projectReference(oldValue) : -1;
            }
            finally { runtime.lock.unlock(); }
        } catch (IllegalAccessException | RuntimeException | LinkageError ignored) { return -1; }
    }

    public static void referenceWritten(long oldTarget, Object owner, Object value, String symbolicField) {
        RuntimeTrace runtime = instance;
        if (runtime == null || owner == null || oldTarget < 0) return;
        try { runtime.recordReference(oldTarget, owner, value, symbolicField); }
        catch (RuntimeException | LinkageError ignored) {}
    }

    private java.lang.reflect.Field resolveField(Class<?> concrete, String symbolic) {
        return writeFields.get(concrete).computeIfAbsent(symbolic, key -> {
            int dot = key.lastIndexOf('.');
            String owner = key.substring(0, dot), name = key.substring(dot + 1);
            Class<?> type = concrete;
            while (type != null && !type.getName().equals(owner)) type = type.getSuperclass();
            for (; type != null; type = type.getSuperclass()) {
                try {
                    var field = type.getDeclaredField(name);
                    return field.isSynthetic() || !field.trySetAccessible() ? Optional.empty() : Optional.of(field);
                } catch (NoSuchFieldException ignored) {}
            }
            return Optional.empty();
        }).orElse(null);
    }

    private void recordReference(long old, Object owner, Object value, String symbolicField) {
        var field = resolveField(owner.getClass(), symbolicField);
        if (field == null) return;
        String key = field.getDeclaringClass().getName() + "." + field.getName();
        lock.lock();
        try {
            synchronizeLoader();
            Deque<Call> stack = stacks.get(Thread.currentThread().threadId());
            if (stack == null || stack.peek().method.isEmpty() || !currentClass(owner.getClass())) return;
            Call active = stack.peek();
            Tracked source = track(owner);
            long next = projectReference(value);
            if (old == next) return;
            event(Kind.REWIRE, source.id, next, active.method, "", old, key, null);
        } finally { lock.unlock(); }
    }

    private long projectReference(Object value) {
        return value != null && !(value instanceof String) && currentClass(value.getClass())
            && projectClass.get(value.getClass()) ? id(value) : 0;
    }

    private List<MethodReference> methodReferences(Object[] values, String names, boolean entry) {
        if (values == null) return List.of();
        String[] labels = names.split("\\|", -1);
        List<MethodReference> references = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            long target = projectReference(values[i]);
            if (target == 0) continue;
            String label = labels[i];
            references.add(new MethodReference(shorten(entry ? label : label.substring(1)),
                target, entry || label.charAt(0) == 'p'));
        }
        return List.copyOf(references);
    }

    private void updateLocals(Object[] values, String names, int line) {
        lock.lock();
        try {
            synchronizeLoader();
            var stack = stacks.get(Thread.currentThread().threadId());
            if (stack == null) return;
            Call active = stack.peek();
            if (active.method.isEmpty()) return;
            active.references = methodReferences(values, names, false);
            active.line = line;
            active.returned = 0;
            active.nextInvocation = null;
        } finally { lock.unlock(); }
    }

    private void recordLocalWrite(Object value, String name, boolean parameter, int line) {
        lock.lock();
        try {
            synchronizeLoader();
            Call active = activeCall();
            if (active == null) return;
            active.line = line;
            long target = projectReference(value);
            if (target != 0 && active.returned == target) active.returned = 0;
            String label = shorten(name);
            long old = 0;
            List<MethodReference> references = new ArrayList<>();
            for (MethodReference reference : active.references) {
                if (reference.name().equals(label) && reference.parameter() == parameter) old = reference.target();
                else references.add(reference);
            }
            if (old == target) return;
            if (target != 0) references.add(new MethodReference(label, target, parameter));
            active.references = List.copyOf(references);
            event(Kind.LOCAL_WRITE, active.object, target, active.method, "", old, label, null);
        } finally { lock.unlock(); }
    }

    private Call activeCall() {
        var stack = stacks.get(Thread.currentThread().threadId());
        Call active = stack == null ? null : stack.peek();
        return active == null || active.method.isEmpty() ? null : active;
    }

    private void recordRead(Object owner, Object value, int site, String slot) {
        lock.lock();
        try {
            synchronizeLoader();
            Call active = activeCall();
            if (active == null) return;
            if (active.reads != null) active.reads.remove(site);
            Control control = lease;
            if (control == null || (control.delay() == 0 && !control.paused()) || !control.live()) return;
            long target = projectReference(value);
            if (target == 0) return;
            Binding binding;
            if (owner == null) {
                binding = new Binding(slot.isEmpty() ? BindingKind.THIS : BindingKind.VARIABLE,
                    active.object, slot.isEmpty() ? "this" : shorten(slot));
            } else {
                long holder = projectReference(owner);
                if (holder == 0) return;
                var field = resolveField(owner.getClass(), slot);
                if (field == null) return;
                binding = new Binding(BindingKind.FIELD, holder, field.getDeclaringClass().getName() + "." + field.getName());
            }
            if (active.reads == null) active.reads = new HashMap<>();
            active.reads.put(site, new ReadReference(target, binding));
        } finally { lock.unlock(); }
    }

    private void prepareInvocation(String owner, String member, String sources) {
        lock.lock();
        try {
            synchronizeLoader();
            Call active = activeCall();
            if (active == null || active.reads == null || active.reads.isEmpty()) return;
            int[] sites = Arrays.stream(sources.split(",")).mapToInt(Integer::parseInt).toArray();
            ReadReference receiver = active.reads.get(sites[0]);
            ReadReference[] arguments = new ReadReference[sites.length - 1];
            for (int i = 0; i < arguments.length; i++) arguments[i] = active.reads.get(sites[i+1]);
            for (int site : sites) active.reads.remove(site);
            active.nextInvocation = new Invocation(owner, member, receiver, arguments);
        } finally { lock.unlock(); }
    }

    private CallOrigins origins(Invocation invocation, Class<?> actualOwner, String method, long target,
                                Object[] arguments, String names) {
        if (invocation == null || !invocation.member.equals(MethodNames.memberKey(method))) return CallOrigins.EMPTY;
        if (invocation.receiver != null && invocation.receiver.target != target) return CallOrigins.EMPTY;
        Binding receiver = invocation.receiver == null ? null : invocation.receiver.binding;
        if (receiver == null && !invocation.owner.equals(actualOwner.getName())) return CallOrigins.EMPTY;
        List<ArgumentOrigin> bindings = new ArrayList<>();
        if (arguments != null) {
            String[] parameters = names.split("\\|", -1);
            for (int i = 0; i < Math.min(arguments.length, invocation.arguments.length); i++) {
                ReadReference read = invocation.arguments[i];
                if (read != null && read.target == projectReference(arguments[i]))
                    bindings.add(new ArgumentOrigin(shorten(parameters[i]), read.target, read.binding));
            }
        }
        return new CallOrigins(receiver, List.copyOf(bindings));
    }

    private void enterMethod(Class<?> owner, Object receiver, String method, Object[] arguments, String names,
                             RawTransfer transfer, String sourceFile, int line) {
        lock.lock();
        try {
            synchronizeLoader();
            long thread = Thread.currentThread().threadId();
            var stack = stacks.computeIfAbsent(thread, k -> new ArrayDeque<>());
            if (!currentClass(owner) || (receiver != null && !currentClass(receiver.getClass()))) {
                stack.push(Call.ignored());
                return;
            }
            Call caller = stack.peek();
            if (caller != null && caller.method.isEmpty()) caller = null;
            long from = caller == null ? 0 : caller.object;
            Invocation source = caller == null ? null : caller.nextInvocation;
            if (caller != null) caller.nextInvocation = null;
            Tracked tracked = receiver == null ? null : track(receiver);
            long target = tracked == null ? 0 : tracked.id;
            CallOrigins origins = origins(source, owner, method, target, arguments, names);
            Call callee = new Call(target, method, methodReferences(arguments, names, true), owner.getName(), sourceFile, line);
            SourcePosition callSite = caller == null ? null : caller.position(caller.line);
            if (callSite == null) callSite = callee.position(line);
            stack.push(callee);
            if (tracked != null && MethodNames.isConstructor(method)) {
                // Superclass and this(...) constructor bodies share one receiver.
                // Emit exactly one creation per identity, even across a constructor chain.
                if (!tracked.creationObserved) {
                    tracked.creationObserved = true;
                    event(Kind.CREATE, from, target, method, caller == null ? "" : caller.method, 0, "", transfer, 0, origins, callSite);
                }
            } else {
                event(Kind.ENTER, from, target, method, caller == null ? "" : caller.method, 0, "", transfer, 0, origins, callSite);
            }
        } finally { lock.unlock(); }
    }

    private void recordNewResult(Object value) {
        lock.lock();
        try {
            synchronizeLoader();
            Tracked tracked = objects.get(new Identity(value, null));
            if (tracked == null || !tracked.creationObserved || !currentClass(value.getClass())) return;
            var stack = stacks.get(Thread.currentThread().threadId());
            Call active = stack == null ? null : stack.peek();
            if (active != null && active.method.isEmpty()) return;
            if (active != null) active.returned = tracked.id;
            event(Kind.NEW_RESULT, active == null ? 0 : active.object, tracked.id,
                active == null ? "" : active.method, "", 0, "", null, tracked.id);
        } finally { lock.unlock(); }
    }

    private void exitMethod(RawTransfer transfer, Object result, int line, String exception) {
        lock.lock();
        try {
            synchronizeLoader();
            long thread = Thread.currentThread().threadId();
            var stack = stacks.get(thread);
            if (stack == null || stack.isEmpty()) return;
            Call call = stack.pop();
            Call caller = stack.peek();
            if (caller != null && caller.method.isEmpty()) caller = null;
            long target = caller == null ? 0 : caller.object;
            if (stack.isEmpty()) stacks.remove(thread);
            if (call.method.isEmpty()) return;
            Kind kind = MethodNames.isConstructor(call.method) ? Kind.CONSTRUCTOR_EXIT : Kind.EXIT;
            long returned = projectReference(result);
            if (caller != null && returned != 0) caller.returned = returned;
            event(kind, call.object, target, call.method, caller == null ? "" : caller.method, 0, "", transfer,
                returned, CallOrigins.EMPTY, call.position(line), exception);
        } finally { lock.unlock(); }
    }

    private void event(Kind kind, long from, long to, String method, String caller, long previousTarget,
                       String field, RawTransfer raw) {
        event(kind, from, to, method, caller, previousTarget, field, raw, 0);
    }

    private void event(Kind kind, long from, long to, String method, String caller, long previousTarget,
                       String field, RawTransfer raw, long returned) {
        Call active = activeCall();
        event(kind, from, to, method, caller, previousTarget, field, raw, returned, CallOrigins.EMPTY,
            active == null ? null : active.position(active.line));
    }

    private void event(Kind kind, long from, long to, String method, String caller, long previousTarget,
                       String field, RawTransfer raw, long returned, CallOrigins origins, SourcePosition source) {
        event(kind, from, to, method, caller, previousTarget, field, raw, returned, origins, source, "");
    }

    private void event(Kind kind, long from, long to, String method, String caller, long previousTarget,
                       String field, RawTransfer raw, long returned, CallOrigins origins, SourcePosition source,
                       String exception) {
        if (tracedLoader != projectLoader) return;
        Control control = lease;
        if (control == null || !control.live() || (control.delay() == 0 && !control.paused())) return;
        control = control();
        if (control == null || (control.delay() == 0 && !control.paused())) return;
        long seq = ++sequence;
        // A constructor body has no ordinary method-return transfer to animate.
        // Show its final attributes briefly, without adding another full delay.
        int delay = control.delay() == 0 ? 750 : control.delay();
        int duration = switch (kind) {
            case CONSTRUCTOR_EXIT, LOCAL_WRITE -> Math.max(60, delay / 3);
            case NEW_RESULT -> Math.max(Wire.MIN_DELAY, delay / 2);
            default -> delay;
        };
        try {
            Transfer transfer = raw != null && control.showValues() ? describe(raw) : Transfer.EMPTY;
            long eventReceiver = kind == Kind.EXIT || kind == Kind.REWIRE || kind == Kind.CONSTRUCTOR_EXIT ? from : 0;
            switch (kind) {
                case ENTER, EXIT, CREATE, NEW_RESULT -> observeSequenceObjects(from, to);
                case CONSTRUCTOR_EXIT -> {
                    if (!exception.isEmpty()) observeSequenceObjects(from, to);
                }
                default -> {}
            }
            Wire.writeFrame(dir.resolve("frame"), new Frame(seq, kind, from, to, method, caller, previousTarget, field,
                duration, snapshot(eventReceiver, returned, transfer), activities(), completedGc, transfer,
                Thread.currentThread().threadId(), returned, origins, source, generation, exception, reclaimedSequenceObjects()));
            published = true;
            // The actual user thread stops here until the animation has finished.
            // A closed/unresponsive view cannot leave the program suspended indefinitely.
            long grace = (duration + Wire.LEASE_MS) * 1_000_000L;
            long deadline = System.nanoTime() + grace;
            while (tracedLoader == projectLoader) {
                Control current = control();
                if (current == null || !current.client().equals(control.client()) || current.acknowledged() >= seq) break;
                long now = System.nanoTime();
                // An explicit pause can outlast the animation watchdog while the view remains live.
                if (current.paused()) deadline = now + grace;
                else if (current.delay() == 0 || now >= deadline) break;
                Thread.sleep(15);
            }
        } catch (IOException ignored) {
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Control control() {
        try {
            Control control = Wire.readControl(dir.resolve("control"));
            return control.live() ? control : null;
        } catch (IOException e) { return null; }
    }

    private void refresh() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                Thread.sleep(80);
                lease = control();
                if (!lock.tryLock()) continue;
                try {
                    synchronizeLoader();
                    // Execute each explicit request once, outside any snapshot's temporary
                    // strong references and after an outstanding animation is acknowledged.
                    if (lease != null && !lease.gcRequest().isEmpty() && !completedGc.equals(lease.gcRequest())) {
                        System.gc(); // A request to this project JVM, not a guarantee of collection.
                        completedGc = lease.gcRequest();
                        lastSnapshot = 0;
                    }
                    reap();
                    if (lease == null) {
                        if (published) {
                            Files.deleteIfExists(dir.resolve("frame"));
                            published = false;
                        }
                        continue;
                    }
                    long now = System.nanoTime();
                    if (now - lastSnapshot < 100_000_000L) continue;
                    Wire.writeFrame(dir.resolve("frame"), new Frame(++sequence, Kind.SNAPSHOT, 0, 0,
                        "", "", 0, "", 0, snapshot(0, 0, Transfer.EMPTY), activities(), completedGc, Transfer.EMPTY,
                        0, 0, CallOrigins.EMPTY, null, generation, "", reclaimedSequenceObjects()));
                    published = true;
                    lastSnapshot = now;
                } finally { lock.unlock(); }
            } catch (IOException | RuntimeException | LinkageError ignored) {
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void reap() {
        Reference<?> dead;
        while ((dead = collected.poll()) != null) {
            Tracked tracked = objects.remove(dead);
            if (tracked != null) sequenceObjects.replace(tracked.id, true);
            else tracked = externalReferences.remove(dead);
            if (tracked != null) automaticNames.remove(tracked.name);
        }
        bench.entrySet().removeIf(e -> e.getValue().get() == null);
    }

    private void observeSequenceObjects(long from, long to) {
        if (from != 0) sequenceObjects.putLast(from, sequenceObjects.getOrDefault(from, false));
        if (to != 0) sequenceObjects.putLast(to, sequenceObjects.getOrDefault(to, false));
        // Every remaining sequence message needs at most two recent participants.
        while (sequenceObjects.size() > Wire.MAX_SEQUENCE_OBJECTS) sequenceObjects.pollFirstEntry();
    }

    private List<Long> reclaimedSequenceObjects() {
        // Repeated snapshots may overwrite each other before the viewer reads them.
        return sequenceObjects.entrySet().stream().filter(Map.Entry::getValue).map(Map.Entry::getKey).toList();
    }

    private long id(Object value) { return track(value).id; }

    private Tracked track(Object value) { return track(value, objects); }

    private Tracked track(Object value, Map<Identity, Tracked> registry) {
        var probe = new Identity(value, null);
        Tracked found = registry.get(probe);
        if (found != null) return found;
        String simple = value.getClass().getSimpleName();
        if (simple.isEmpty()) {
            Class<?> parent = value.getClass().getSuperclass();
            simple = parent == null ? "Objekt" : parent.getSimpleName();
        }
        if (simple.isEmpty()) simple = "Objekt";
        simple = simple.replace("[]", "Array");
        String stem = simple.equals(simple.toUpperCase(Locale.ROOT))
            ? simple.toLowerCase(Locale.ROOT)
            : Character.toLowerCase(simple.charAt(0)) + simple.substring(1);
        Tracked tracked = new Tracked(nextObject++, stem, nextName(stem));
        registry.put(new Identity(value, collected), tracked);
        return tracked;
    }

    private Transfer describe(RawTransfer raw) {
        List<TransferValue> values = new ArrayList<>();
        String[] names = raw.names.split("\\|", -1);
        for (int i = 0; i < raw.values.length; i++) {
            Object value = raw.values[i];
            String parameter = i < names.length ? names[i] : "p" + (i+1);
            String text;
            long reference = 0;
            if (value == null) text = "null";
            else if (value instanceof String string) text = quoted(string, '"');
            else if ((raw.primitiveMask & (1 << i)) != 0) {
                text = value instanceof Character c ? quoted(String.valueOf(c), '\'') : String.valueOf(value);
            } else {
                Tracked tracked = objects.get(new Identity(value, null));
                if (tracked == null) tracked = projectClass.get(value.getClass())
                    ? track(value) : track(value, externalReferences);
                reference = tracked.id;
                text = tracked.name;
            }
            values.add(new TransferValue(shorten(parameter), shorten(text), reference));
        }
        return new Transfer(List.copyOf(values), Math.max(0, raw.count - values.size()));
    }

    private static String quoted(String value, char quote) {
        StringBuilder text = new StringBuilder().append(quote);
        int i = 0;
        while (i < value.length() && text.length() < 73) {
            int cp = value.codePointAt(i);
            i += Character.charCount(cp);
            switch (cp) {
                case '\n' -> text.append("\\n");
                case '\r' -> text.append("\\r");
                case '\t' -> text.append("\\t");
                case '\b' -> text.append("\\b");
                case '\f' -> text.append("\\f");
                default -> {
                    if (cp == quote || cp == '\\') text.append('\\');
                    if (Character.isISOControl(cp)) text.append(String.format(Locale.ROOT,"\\u%04x",cp));
                    else text.appendCodePoint(cp);
                }
            }
        }
        if (i < value.length()) text.append('…');
        return text.append(quote).toString();
    }

    private String nextName(String stem) {
        // Different stems can produce the same name, e.g. A #11 and A1 #1.
        String candidate;
        do {
            candidate = stem + nameCounters.merge(stem, 1, Integer::sum);
        } while (!automaticNames.add(candidate));
        return candidate;
    }

    private String name(Object value, IdentityHashMap<Object, SortedSet<String>> benchNames,
                        Set<String> reserved) {
        SortedSet<String> aliases = benchNames.get(value);
        if (aliases != null) return String.join(", ", aliases);
        Tracked tracked = track(value);
        // An explicitly assigned bench name always wins over an automatic name.
        while (reserved.contains(tracked.name)) {
            automaticNames.remove(tracked.name);
            tracked.name = nextName(tracked.stem);
        }
        return tracked.name;
    }

    private static void addLive(List<Object> live, Object candidate) {
        if (candidate == null || live.size() >= Wire.MAX_OBJECTS) return;
        for (Object existing : live) if (existing == candidate) return;
        live.add(candidate);
    }

    private List<Node> snapshot(long eventReceiver, long returned, Transfer transfer) {
        reap();
        var benchNames = new IdentityHashMap<Object, SortedSet<String>>();
        Set<String> reserved = new HashSet<>();
        // Include even non-project bench names in the reserved set, but only show
        // project instances. In particular, java.lang.String remains a value.
        for (var entry : bench.entrySet()) {
            Object value = entry.getValue().get();
            if (value == null) continue;
            reserved.add(entry.getKey().name);
            if (value instanceof String || !currentClass(value.getClass()) || !projectClass.get(value.getClass())) continue;
            benchNames.computeIfAbsent(value, k -> new TreeSet<>()).add(entry.getKey().name);
            track(value);
        }
        List<Object> live = new ArrayList<>();
        // Prioritize bench roots and receivers of running methods when capped.
        for (Object value : benchNames.keySet()) addLive(live, value);
        Set<Long> active = new HashSet<>();
        active.add(eventReceiver);
        active.add(returned);
        for (TransferValue value : transfer.values()) if (value.reference() != 0) active.add(value.reference());
        for (var stack : stacks.values()) for (Call call : stack) {
            active.add(call.object);
            active.add(call.returned);
            for (MethodReference reference : call.references) active.add(reference.target());
        }
        for (var entry : objects.entrySet()) {
            if (active.contains(entry.getValue().id)) addLive(live, entry.getKey().get());
        }
        for (Identity key : objects.keySet()) {
            addLive(live, key.get());
            if (live.size() == Wire.MAX_OBJECTS) break;
        }
        List<Node> nodes = new ArrayList<>();
        for (int i = 0; i < live.size(); i++) {
            Object object = live.get(i);
            List<Field> fields = new ArrayList<>();
            for (Class<?> type = object.getClass(); type != null && projectClass.get(type);
                    type = type.getSuperclass()) {
                for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                    if (fields.size() == Wire.MAX_FIELDS) break;
                    if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                    try {
                        if (!field.trySetAccessible()) continue;
                        String key = type.getName() + "." + field.getName();
                        Object value = field.get(object);
                        long target = 0;
                        String display;
                        if (value == null) display = "null";
                        else if (field.getType().isPrimitive() || value instanceof String) {
                            display = value instanceof String s ? "\"" + shorten(s) + "\"" : String.valueOf(value);
                        } else if (currentClass(value.getClass()) && projectClass.get(value.getClass())) {
                            target = id(value);
                            display = name(value, benchNames, reserved);
                            addLive(live, value);
                        } else if (value.getClass().isArray()) {
                            display = value.getClass().getComponentType().getSimpleName() + "[" +
                                java.lang.reflect.Array.getLength(value) + "]";
                        } else display = value.getClass().getSimpleName();
                        fields.add(new Field(key, field.getName(), shorten(display), target));
                    } catch (IllegalAccessException | RuntimeException ignored) {
                        fields.add(new Field(type.getName() + "." + field.getName(), field.getName(), "nicht lesbar", 0));
                    }
                }
            }
            nodes.add(new Node(id(object), name(object, benchNames, reserved),
                object.getClass().getName(), List.copyOf(fields), instanceMethods.get(object.getClass()), false,
                benchNames.containsKey(object)));
        }
        Set<Long> roots = new HashSet<>(active);
        for (Object benchObject : benchNames.keySet()) roots.add(id(benchObject));
        return VisibleReachability.mark(nodes, roots);
    }
    private static String shorten(String s) {
        s = s.replace("\n", "\\n").replace("\r", "\\r");
        return s.length() > 80 ? s.substring(0, 77) + "…" : s;
    }

    private List<Activity> activities() {
        List<Activity> result = new ArrayList<>();
        for (var entry : stacks.entrySet()) {
            boolean top = true;
            for (Call call : entry.getValue()) {
                if (result.size() >= 1000) return result;
                if (call.method.isEmpty()) continue;
                List<MethodReference> references = call.references.stream().limit(Wire.MAX_FRAME_REFERENCES).toList();
                result.add(new Activity(entry.getKey(), call.object, call.method, top, references));
                top = false;
            }
        }
        return result;
    }

    private static final class Identity extends WeakReference<Object> {
        private final int hash;
        Identity(Object object, ReferenceQueue<Object> queue) {
            super(object, queue);
            hash = System.identityHashCode(object);
        }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object other) {
            if (this == other) return true;
            Object object = get();
            return object != null && other instanceof Identity key && key.get() == object;
        }
    }
}
