package blueobjects.agent;

import org.objectweb.asm.*;
import org.objectweb.asm.commons.AdviceAdapter;
import org.objectweb.asm.commons.Method;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.nio.file.Path;
import java.util.Arrays;
import blueobjects.protocol.MethodNames;
import blueobjects.protocol.Wire;

final class ProjectTransformer implements ClassFileTransformer {
    private static final Type TRACE = Type.getType(RuntimeTrace.class);
    private static final Type OBJECT = Type.getType(Object.class);
    private static final Method ENTER = new Method("enter", "(Ljava/lang/Object;Ljava/lang/String;[Ljava/lang/Object;Ljava/lang/String;II)V");
    private static final Method EXIT = new Method("exit", "()V");
    private static final Method EXIT_VALUE = new Method("exitValue", "(Ljava/lang/Object;Z)V");
    private static final Method BEFORE_REFERENCE = new Method("beforeReferenceWrite", "(Ljava/lang/Object;Ljava/lang/String;)J");
    private static final Method REFERENCE = new Method("referenceWritten", "(JLjava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)V");
    private final Path project;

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
        if (name == null || loader == null || name.startsWith("blueobjects/")
            || name.substring(name.lastIndexOf('/') + 1).startsWith("__SHELL")
            || !belongsTo(project, domain)) return null;
        try {
            ClassReader reader = new ClassReader(original);
            var parameterNames = ParameterNames.read(reader);
            // Preserve existing stack-map frames. The new exception handler uses no locals.
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                @Override
                public MethodVisitor visitMethod(int access, String method, String descriptor,
                                                 String signature, String[] exceptions) {
                    MethodVisitor mv = super.visitMethod(access, method, descriptor, signature, exceptions);
                    if ((access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0
                        || method.equals("<clinit>")) return mv;
                    Type[] arguments = Type.getArgumentTypes(descriptor);
                    Type returnType = Type.getReturnType(descriptor);
                    String names = parameterNames.getOrDefault(method + descriptor, "");
                    return new AdviceAdapter(Opcodes.ASM9, mv, access, method, descriptor) {
                        private final Label start = new Label(), end = new Label(), handler = new Label();
                        private boolean entered;
                        @Override protected void onMethodEnter() {
                            if ((access & Opcodes.ACC_STATIC) != 0) visitInsn(ACONST_NULL);
                            else loadThis();
                            String[] params = Arrays.stream(arguments).map(Type::getClassName).toArray(String[]::new);
                            push(MethodNames.signature(name.replace('/', '.'), method, params));
                            int count = Math.min(arguments.length, Wire.MAX_TRANSFER_VALUES);
                            int primitiveMask = 0;
                            if (count == 0) visitInsn(ACONST_NULL);
                            else {
                                push(count);
                                newArray(OBJECT);
                                for (int i = 0; i < count; i++) {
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
                            push(arguments.length);
                            invokeStatic(TRACE, ENTER);
                            mark(start);
                            entered = true;
                        }
                        @Override public void visitFieldInsn(int opcode, String owner, String field, String type) {
                            // Capture the old identity before the write, and report only after
                            // success. Keeping values on the operand stack preserves user locals
                            // and stack maps, including exception handlers and constructors.
                            if (entered && opcode == PUTFIELD && (type.startsWith("L") || type.startsWith("["))
                                && !type.equals("Ljava/lang/String;")) {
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
                                invokeStatic(TRACE, EXIT);
                                return;
                            }
                            // The original return value stays on the operand stack.
                            if (returnType.getSize() == 2) dup2(); else dup();
                            boolean primitive = primitive(returnType);
                            if (primitive) valueOf(returnType);
                            push(primitive);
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
                                invokeStatic(TRACE, EXIT);
                                mv.visitInsn(ATHROW);
                            }
                            super.visitMaxs(maxStack, maxLocals);
                        }
                    };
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
                    if (!(add || remove) || (access & Opcodes.ACC_STATIC) == 0) return mv;
                    return new MethodVisitor(Opcodes.ASM9, mv) {
                        @Override public void visitInsn(int opcode) {
                            if (opcode == Opcodes.RETURN) {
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
