package blueobjects.agent;

import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

import java.util.*;

import static org.objectweb.asm.Opcodes.*;

/** Identifies the instructions which actually supplied a call's operands. */
final class ReferenceReads {
    record Sites(Set<Integer> reads, Map<Integer, String> invocations) {
        static final Sites EMPTY = new Sites(Set.of(), Map.of());
    }

    private ReferenceReads() {}

    static Map<String, Sites> read(ClassReader reader) {
        ClassNode type = new ClassNode(ASM9);
        reader.accept(type, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        Map<String, Sites> plans = new HashMap<>();
        for (MethodNode method : type.methods) {
            if (method.instructions.size() == 0 || method.name.equals("<clinit>")) continue;
            try {
                Sites sites = analyze(type.name, method);
                if (!sites.invocations().isEmpty()) plans.put(method.name + method.desc, sites);
            } catch (AnalyzerException ignored) {
                // Method tracing can still run when a source cannot be proved.
            }
        }
        return plans;
    }

    private static Sites analyze(String owner, MethodNode method) throws AnalyzerException {
        var analyzer = new Analyzer<>(new SourceInterpreter());
        Frame<SourceValue>[] frames = analyzer.analyze(owner, method);
        Map<AbstractInsnNode, Integer> offsets = offsets(method);
        Set<Integer> reads = new HashSet<>();
        Map<Integer, String> calls = new HashMap<>();
        for (AbstractInsnNode instruction : method.instructions) {
            if (!(instruction instanceof MethodInsnNode call)) continue;
            Frame<SourceValue> frame = frames[method.instructions.indexOf(call)];
            if (frame == null) continue;
            Type[] arguments = Type.getArgumentTypes(call.desc);
            int firstArgument = frame.getStackSize() - arguments.length;
            StringJoiner operands = new StringJoiner(",");
            int receiver = call.getOpcode() == INVOKESTATIC || call.name.equals("<init>")
                ? 0 : source(method, frames, offsets, frame.getStack(firstArgument - 1));
            if (receiver != 0) reads.add(receiver);
            boolean traced = receiver != 0;
            operands.add(Integer.toString(receiver));
            for (int i = 0; i < arguments.length; i++) {
                int read = reference(arguments[i])
                    ? source(method, frames, offsets, frame.getStack(firstArgument + i)) : 0;
                if (read != 0) {
                    reads.add(read);
                    traced = true;
                }
                operands.add(Integer.toString(read));
            }
            if (traced) calls.put(offsets.get(call), operands.toString());
        }
        return new Sites(reads, calls);
    }

    private static int source(MethodNode method, Frame<SourceValue>[] frames,
                              Map<AbstractInsnNode, Integer> offsets, SourceValue value) {
        Set<AbstractInsnNode> seen = new HashSet<>();
        while (value.insns.size() == 1) {
            AbstractInsnNode instruction = value.insns.iterator().next();
            if (!seen.add(instruction)) break;
            if (instruction.getOpcode() == ALOAD || (instruction instanceof FieldInsnNode field
                    && field.getOpcode() == GETFIELD && reference(Type.getType(field.desc)))) {
                return offsets.get(instruction);
            }
            if (instruction.getOpcode() != CHECKCAST) break;
            Frame<SourceValue> before = frames[method.instructions.indexOf(instruction)];
            value = before.getStack(before.getStackSize() - 1);
        }
        return 0;
    }

    private static boolean reference(Type type) {
        return type.getSort() == Type.OBJECT || type.getSort() == Type.ARRAY;
    }

    private static Map<AbstractInsnNode, Integer> offsets(MethodNode method) {
        Iterator<AbstractInsnNode> sites = Arrays.stream(method.instructions.toArray())
            .filter(instruction -> instruction instanceof VarInsnNode || instruction instanceof FieldInsnNode
                || instruction instanceof MethodInsnNode).iterator();
        Map<AbstractInsnNode, Integer> offsets = new IdentityHashMap<>();
        var position = new MethodVariables.Position();
        position.forwardTo(new MethodVisitor(ASM9) {
            @Override public void visitVarInsn(int opcode, int index) { record(); }
            @Override public void visitFieldInsn(int opcode, String owner, String name, String descriptor) { record(); }
            @Override public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean itf) {
                record();
            }
            private void record() { offsets.put(sites.next(), position.getMinSize()); }
        });
        method.accept(position);
        return offsets;
    }
}
