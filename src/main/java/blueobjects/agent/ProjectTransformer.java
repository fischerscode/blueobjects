package blueobjects.agent;

import org.objectweb.asm.*;
import org.objectweb.asm.commons.AdviceAdapter;
import org.objectweb.asm.commons.AnalyzerAdapter;
import org.objectweb.asm.commons.Method;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.Collectors;
import blueobjects.protocol.MethodNames;
import blueobjects.protocol.Wire;

final class ProjectTransformer implements ClassFileTransformer {
    private static final Type TRACE = Type.getType(RuntimeTrace.class);
    private static final Type OBJECT = Type.getType(Object.class);
    private static final Method ENTER = new Method("enter", "(Ljava/lang/Class;Ljava/lang/Object;Ljava/lang/String;[Ljava/lang/Object;Ljava/lang/String;ILjava/lang/String;I)V");
    private static final Method LOCALS = new Method("locals", "([Ljava/lang/Object;Ljava/lang/String;I)V");
    private static final Method EXIT = new Method("exit", "(I)V");
    private static final Method EXIT_THROWN = new Method("exitThrown", "(Ljava/lang/Throwable;I)V");
    private static final Method EXIT_VALUE = new Method("exitValue", "(Ljava/lang/Object;ZI)V");
    private static final Method NEW_RESULT = new Method("newResult", "(Ljava/lang/Object;)V");
    private static final Method DISCARD_RESULT = new Method("discardResult", "(Ljava/lang/Object;)V");
    private static final Method LOCAL_WRITE = new Method("localWritten", "(Ljava/lang/Object;Ljava/lang/String;ZI)V");
    private static final Method READ_REFERENCE = new Method("readReference",
        "(Ljava/lang/Object;Ljava/lang/Object;ILjava/lang/String;)V");
    private static final Method INVOKE_WITH_ORIGINS = new Method("invokeWithOrigins",
        "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V");
    private static final Method BEFORE_REFERENCE = new Method("beforeReferenceWrite", "(Ljava/lang/Object;Ljava/lang/String;)J");
    private static final Method REFERENCE = new Method("referenceWritten", "(JLjava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)V");
    private final Path project;

    private static final class MethodAnalyzer extends AnalyzerAdapter {
        MethodAnalyzer(String owner, int access, String name, String descriptor) {
            super(Opcodes.ASM9, owner, access, name, descriptor, null);
        }
        void instrumentWith(MethodVisitor visitor) { mv = visitor; }
    }

    ProjectTransformer(Path project) { this.project = project; }

    static boolean belongsTo(Path project, ProtectionDomain domain) {
        try {
            return domain != null && domain.getCodeSource() != null
                && Path.of(domain.getCodeSource().getLocation().toURI()).toRealPath().equals(project);
        } catch (Exception e) { return false; }
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> redefined,
                            ProtectionDomain domain, byte[] original) {
        // BlueJ's own object-bank bridge carries the real instance and its
        // actual name. Observe successful changes, without accessing its locks.
        if ("bluej/runtime/ExecServer".equals(name) && loader == ClassLoader.getSystemClassLoader()) {
            return instrumentObjectBench(original);
        }
        if (name == null || loader == null || name.startsWith("blueobjects/") || !belongsTo(project, domain)) return null;
        try {
            ClassReader reader = new ClassReader(original);
            if (name.substring(name.lastIndexOf('/') + 1).startsWith("__SHELL"))
                return instrumentShellResults(reader, name);
            var variables = MethodVariables.read(reader);
            var referenceReads = ReferenceReads.read(reader);
            // AdviceAdapter remaps existing frames to include the current source line.
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                private String sourceFile = "";

                @Override public void visitSource(String source, String debug) {
                    if (source != null) sourceFile = source;
                    super.visitSource(source, debug);
                }

                @Override
                public MethodVisitor visitMethod(int access, String method, String descriptor,
                                                 String signature, String[] exceptions) {
                    MethodVisitor mv = super.visitMethod(access, method, descriptor, signature, exceptions);
                    if ((access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0
                        || method.equals("<clinit>")) return mv;
                    Type[] arguments = Type.getArgumentTypes(descriptor);
                    Type returnType = Type.getReturnType(descriptor);
                    MethodVariables methodVariables = variables.get(method + descriptor);
                    ReferenceReads.Sites sites = referenceReads.getOrDefault(method + descriptor, ReferenceReads.Sites.EMPTY);
                    String names = String.join("|", methodVariables.parameterNames());
                    // The analyzer sees the original instructions and slot numbers.
                    var analyzer = new MethodAnalyzer(name, access, method, descriptor);
                    var position = new MethodVariables.Position();
                    AdviceAdapter advice = new AdviceAdapter(Opcodes.ASM9, mv, access, method, descriptor) {
                        private final Label start = new Label(), end = new Label(), handler = new Label();
                        private boolean entered;
                        private int sourceLine, lineLocal;
                        private boolean pendingLine;

                        @Override public void visitLineNumber(int line, Label at) {
                            sourceLine = line;
                            super.visitLineNumber(line, at);
                            if (!entered) return;
                            // ASM delivers the line before the stack-map frame at a branch target.
                            // The frame must precede any injected instructions at that label.
                            pendingLine = methodVariables.frameOffsets().contains(position.getMinSize());
                            if (!pendingLine) storeLine();
                        }

                        @Override public void visitFrame(int type, int locals, Object[] local, int size, Object[] stack) {
                            super.visitFrame(type, locals, local, size, stack);
                            if (pendingLine) {
                                pendingLine = false;
                                storeLine();
                            }
                        }

                        private void storeLine() {
                            push(sourceLine != 0 ? sourceLine : methodVariables.firstLine());
                            storeLocal(lineLocal, Type.INT_TYPE);
                        }

                        @Override protected void onMethodEnter() {
                            push(Type.getObjectType(name));
                            if ((access & Opcodes.ACC_STATIC) != 0) visitInsn(ACONST_NULL);
                            else loadThis();
                            String[] params = Arrays.stream(arguments).map(Type::getClassName).toArray(String[]::new);
                            push(MethodNames.signature(name.replace('/', '.'), method, params));
                            int count = Math.min(arguments.length, Wire.MAX_TRANSFER_VALUES);
                            int primitiveMask = 0;
                            if (arguments.length == 0) visitInsn(ACONST_NULL);
                            else {
                                push(arguments.length);
                                newArray(OBJECT);
                                for (int i = 0; i < arguments.length; i++) {
                                    if (i >= count && primitive(arguments[i])) continue;
                                    dup();
                                    push(i);
                                    loadArg(i);
                                    if (primitive(arguments[i])) {
                                        valueOf(arguments[i]);
                                        primitiveMask |= 1 << i;
                                    }
                                    arrayStore(OBJECT);
                                }
                            }
                            push(names);
                            push(primitiveMask);
                            push(sourceFile);
                            push(sourceLine != 0 ? sourceLine : methodVariables.firstLine());
                            invokeStatic(TRACE, ENTER);
                            lineLocal = newLocal(Type.INT_TYPE);
                            storeLine();
                            mark(start);
                            entered = true;
                        }
                        @Override public void visitVarInsn(int opcode, int index) {
                            int after = position.getMinSize();
                            Object value = analyzer.stack == null || analyzer.stack.isEmpty() ? null : analyzer.stack.getLast();
                            var slot = entered && opcode == ASTORE && (value instanceof String || value == Opcodes.NULL)
                                ? methodVariables.storedReference(index, after) : null;
                            // Refresh lexical scopes before ASTORE while the previous value
                            // is still available for the write event, even when javac reuses a slot.
                            if (slot != null) sampleLocals(index < 4 ? 1 : index < 256 ? 2 : 4);
                            super.visitVarInsn(opcode, index);
                            if (slot != null) {
                                super.visitVarInsn(ALOAD, index);
                                push(slot.name());
                                push(slot.parameter());
                                push(sourceLine);
                                invokeStatic(TRACE, LOCAL_WRITE);
                            }
                            if (entered && opcode == ALOAD && sites.reads().contains(after)) recordLocalRead(index, after);
                        }
                        private void recordLocalRead(int index, int after) {
                            if (analyzer.locals == null || index >= analyzer.locals.size()
                                    || !(analyzer.locals.get(index) instanceof String)) return;
                            boolean isThis = index == 0 && (access & Opcodes.ACC_STATIC) == 0;
                            int size = index < 4 ? 1 : index < 256 ? 2 : 4;
                            var sourceSlot = methodVariables.storedReference(index, after-size);
                            if (!isThis && sourceSlot == null) return;
                            dup();
                            super.visitInsn(ACONST_NULL);
                            swap();
                            push(after);
                            push(isThis ? "" : sourceSlot.name());
                            invokeStatic(TRACE, READ_REFERENCE);
                        }
                        @Override public void visitInsn(int opcode) {
                            if (entered && opcode == POP && analyzer.stack != null && !analyzer.stack.isEmpty()
                                    && analyzer.stack.getLast() instanceof String) {
                                dup();
                                invokeStatic(TRACE, DISCARD_RESULT);
                            }
                            super.visitInsn(opcode);
                        }
                        private void sampleLocals(int instructionSize) {
                            if (!entered || analyzer.locals == null
                                || (method.equals("<init>") && !analyzer.locals.isEmpty()
                                    && analyzer.locals.getFirst() == Opcodes.UNINITIALIZED_THIS)) return;
                            var slots = methodVariables.visibleReferences(position.getMinSize()-instructionSize, analyzer.locals);
                            if (slots.isEmpty()) visitInsn(ACONST_NULL);
                            else {
                                push(slots.size());
                                newArray(OBJECT);
                                for (int i = 0; i < slots.size(); i++) {
                                    dup();
                                    push(i);
                                    super.visitVarInsn(ALOAD, slots.get(i).index());
                                    arrayStore(OBJECT);
                                }
                            }
                            push(slots.stream().map(slot -> (slot.parameter() ? "p" : "l") + slot.name())
                                .collect(Collectors.joining("|")));
                            push(sourceLine);
                            invokeStatic(TRACE, LOCALS);
                        }
                        @Override public void visitMethodInsn(int opcode, String owner, String method, String descriptor,
                                                              boolean isInterface) {
                            boolean newResult = entered && retainsNewValue(analyzer.stack, opcode, method, descriptor);
                            int size = opcode == INVOKEINTERFACE ? 5 : 3;
                            sampleLocals(size);
                            String sources = sites.invocations().get(position.getMinSize());
                            if (entered && sources != null) {
                                String[] params = Arrays.stream(Type.getArgumentTypes(descriptor))
                                    .map(Type::getClassName).toArray(String[]::new);
                                push(owner.replace('/', '.'));
                                push(MethodNames.memberKey(MethodNames.signature("", method, params)));
                                push(sources);
                                invokeStatic(TRACE, INVOKE_WITH_ORIGINS);
                            }
                            super.visitMethodInsn(opcode, owner, method, descriptor, isInterface);
                            if (newResult) {
                                dup();
                                invokeStatic(TRACE, NEW_RESULT);
                            }
                        }
                        @Override public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap,
                                                                     Object... arguments) {
                            sampleLocals(5);
                            super.visitInvokeDynamicInsn(name, descriptor, bootstrap, arguments);
                        }
                        @Override public void visitFieldInsn(int opcode, String owner, String field, String type) {
                            int after = position.getMinSize();
                            if (entered && opcode == GETFIELD && sites.reads().contains(after)) {
                                dup(); // Retain the actual owner without reading its field twice.
                                super.visitFieldInsn(opcode, owner, field, type);
                                super.visitInsn(DUP_X1); // value, owner, value
                                push(after);
                                push(owner.replace('/', '.') + "." + field);
                                invokeStatic(TRACE, READ_REFERENCE);
                                return;
                            }
                            // Capture the old identity before the write, and report only after
                            // success. Keeping values on the operand stack preserves user locals
                            // and stack maps, including exception handlers and constructors.
                            if (entered && opcode == PUTFIELD && (type.startsWith("L") || type.startsWith("["))
                                && !type.equals("Ljava/lang/String;")) {
                                sampleLocals(3);
                                String key = owner.replace('/', '.') + "." + field;
                                super.visitInsn(DUP2);
                                super.visitInsn(POP);
                                push(key);
                                invokeStatic(TRACE, BEFORE_REFERENCE); // owner, new, oldId (long)
                                super.visitInsn(DUP2_X2);
                                super.visitInsn(POP2);                 // oldId, owner, new
                                super.visitInsn(DUP2);
                                super.visitFieldInsn(opcode, owner, field, type);
                                push(key);
                                invokeStatic(TRACE, REFERENCE);
                            } else {
                                super.visitFieldInsn(opcode, owner, field, type);
                            }
                        }
                        @Override protected void onMethodExit(int opcode) {
                            if (opcode == ATHROW) return; // the catch-all below keeps the stack balanced
                            if (opcode == RETURN) {
                                push(sourceLine);
                                invokeStatic(TRACE, EXIT);
                                return;
                            }
                            // The original return value stays on the operand stack.
                            if (returnType.getSize() == 2) dup2(); else dup();
                            boolean primitive = primitive(returnType);
                            if (primitive) valueOf(returnType);
                            push(primitive);
                            push(sourceLine);
                            invokeStatic(TRACE, EXIT_VALUE);
                        }
                        @Override public void visitMaxs(int maxStack, int maxLocals) {
                            if (entered) {
                                mark(end);
                                // Last in the exception table: user catch/finally blocks still run first.
                                visitTryCatchBlock(start, end, handler, null);
                                mark(handler);
                                visitFrame(F_NEW, 0, new Object[0], 1,
                                    new Object[]{"java/lang/Throwable"});
                                dup();
                                loadLocal(lineLocal, Type.INT_TYPE);
                                invokeStatic(TRACE, EXIT_THROWN);
                                mv.visitInsn(ATHROW);
                            }
                            super.visitMaxs(maxStack, maxLocals);
                        }
                    };
                    analyzer.instrumentWith(advice);
                    position.forwardTo(analyzer);
                    return position;
                }
            }, ClassReader.EXPAND_FRAMES);
            return writer.toByteArray();
        } catch (RuntimeException | LinkageError e) {
            System.err.println("BlueObjects: skipped " + name + " (" + e + ")");
            return null;
        }
    }

    private static boolean primitive(Type type) {
        return type.getSort() >= Type.BOOLEAN && type.getSort() <= Type.DOUBLE;
    }

    private static boolean retainsNewValue(java.util.List<Object> stack, int opcode, String method, String descriptor) {
        if (opcode != Opcodes.INVOKESPECIAL || !method.equals("<init>") || stack == null) return false;
        int receiver = stack.size() - (Type.getArgumentsAndReturnSizes(descriptor) >> 2);
        // NEW/DUP leave two copies of the uninitialized identity. After the
        // call returns, the retained, initialized copy is the expression value.
        // this()/super() use UNINITIALIZED_THIS and leave no expression value.
        return receiver > 0 && stack.get(receiver) instanceof Label
            && stack.get(receiver - 1) == stack.get(receiver);
    }

    private byte[] instrumentShellResults(ClassReader reader, String owner) {
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                                        String[] exceptions) {
                MethodVisitor output = super.visitMethod(access, name, descriptor, signature, exceptions);
                // BlueJ's evaluation shells do not contribute methods to the diagram.
                // Their completed new expressions can still pass a value to the bench.
                return new AnalyzerAdapter(Opcodes.ASM9, owner, access, name, descriptor, output) {
                    @Override public void visitMethodInsn(int opcode, String owner, String method, String descriptor,
                                                          boolean isInterface) {
                        boolean newResult = retainsNewValue(stack, opcode, method, descriptor);
                        super.visitMethodInsn(opcode, owner, method, descriptor, isInterface);
                        if (newResult) {
                            output.visitInsn(Opcodes.DUP);
                            output.visitMethodInsn(Opcodes.INVOKESTATIC, TRACE.getInternalName(), NEW_RESULT.getName(),
                                NEW_RESULT.getDescriptor(), false);
                        }
                    }
                };
            }
        }, ClassReader.EXPAND_FRAMES);
        return writer.toByteArray();
    }

    private byte[] instrumentObjectBench(byte[] original) {
        try {
            ClassReader reader = new ClassReader(original);
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                            String signature, String[] exceptions) {
                    MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
                    boolean add = name.equals("addObject")
                        && descriptor.equals("(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;)V");
                    boolean remove = name.equals("removeObject")
                        && descriptor.equals("(Ljava/lang/String;Ljava/lang/String;)V");
                    boolean reload = name.equals("newLoader")
                        && descriptor.equals("(Ljava/lang/String;)Ljava/lang/ClassLoader;");
                    if (!(add || remove || reload) || (access & Opcodes.ACC_STATIC) == 0) return mv;
                    return new MethodVisitor(Opcodes.ASM9, mv) {
                        @Override public void visitInsn(int opcode) {
                            if (reload && opcode == Opcodes.ARETURN) {
                                super.visitInsn(Opcodes.DUP);
                                super.visitMethodInsn(Opcodes.INVOKESTATIC, TRACE.getInternalName(),
                                    "projectLoaderChanged", "(Ljava/lang/ClassLoader;)V", false);
                            } else if (opcode == Opcodes.RETURN) {
                                super.visitVarInsn(Opcodes.ALOAD, 0);
                                super.visitVarInsn(Opcodes.ALOAD, 1);
                                if (add) super.visitVarInsn(Opcodes.ALOAD, 2);
                                super.visitMethodInsn(Opcodes.INVOKESTATIC, TRACE.getInternalName(),
                                    add ? "benchAdded" : "benchRemoved", descriptor, false);
                            }
                            super.visitInsn(opcode);
                        }
                    };
                }
            }, 0);
            return writer.toByteArray();
        } catch (RuntimeException | LinkageError e) {
            System.err.println("BlueObjects: object bench unavailable: " + e);
            return null;
        }
    }
}
