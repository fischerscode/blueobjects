package blueobjects.agent;

import org.objectweb.asm.*;
import org.objectweb.asm.commons.CodeSizeEvaluator;
import java.util.*;

/** Source names and lexical lifetimes from the method's debug information. */
record MethodVariables(List<String> parameterNames, List<Slot> slots, int firstLine, Set<Integer> frameOffsets) {
    record Slot(int index, String name, boolean parameter, int start, int end) {
        boolean visibleAt(int position) { return start <= position && position < end; }
    }

    // Both passes see the original instruction stream. Only equality and order of
    // positions matter, so ASM's minimum encoded size is sufficient.
    static final class Position extends CodeSizeEvaluator {
        Position() { super(Opcodes.ASM9, null); }
        void forwardTo(MethodVisitor visitor) { mv = visitor; }
    }

    static Map<String, MethodVariables> read(ClassReader reader) {
        Map<String, MethodVariables> methods = new HashMap<>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                        String signature, String[] exceptions) {
                Type[] types = Type.getArgumentTypes(descriptor);
                String[] names = new String[types.length];
                int[] parameterSlots = new int[types.length];
                boolean[] hasScope = new boolean[types.length];
                boolean instance = (access & Opcodes.ACC_STATIC) == 0;
                int index = instance ? 1 : 0;
                for (int i = 0; i < types.length; i++) {
                    parameterSlots[i] = index;
                    index += types[i].getSize();
                }
                var position = new Position();
                position.forwardTo(new MethodVisitor(Opcodes.ASM9) {
                    final Map<Label, Integer> labels = new IdentityHashMap<>();
                    final Set<Integer> frameOffsets = new HashSet<>();
                    final List<Slot> slots = new ArrayList<>();
                    int parameter;
                    int firstLine;

                    @Override public void visitParameter(String name, int access) {
                        if (parameter < names.length) names[parameter] = name;
                        parameter++;
                    }

                    @Override public void visitLabel(Label label) {
                        labels.put(label, position.getMinSize());
                    }

                    @Override public void visitFrame(int type, int locals, Object[] local, int size, Object[] stack) {
                        frameOffsets.add(position.getMinSize());
                    }

                    @Override public void visitLineNumber(int line, Label start) {
                        if (firstLine == 0) firstLine = line;
                    }

                    @Override public void visitLocalVariable(String name, String descriptor, String signature,
                                                             Label start, Label end, int index) {
                        if (instance && index == 0) return;
                        int first = labels.get(start), last = labels.get(end);
                        int argument = Arrays.binarySearch(parameterSlots, index);
                        boolean isParameter = first == 0 && argument >= 0
                            && types[argument].getDescriptor().equals(descriptor);
                        if (isParameter) {
                            hasScope[argument] = true;
                            if (names[argument] == null) names[argument] = name;
                            name = names[argument];
                        }
                        if (reference(Type.getType(descriptor)))
                            slots.add(new Slot(index, name, isParameter, first, last));
                    }

                    @Override public void visitEnd() {
                        for (int i = 0; i < types.length; i++) {
                            if (names[i] == null) names[i] = "p" + (i + 1);
                            if (reference(types[i]) && !hasScope[i]) {
                                slots.add(new Slot(parameterSlots[i], names[i], true, -1, Integer.MAX_VALUE));
                            }
                        }
                        methods.put(name + descriptor, new MethodVariables(List.of(names), List.copyOf(slots), firstLine, Set.copyOf(frameOffsets)));
                    }
                });
                return position;
            }
        }, ClassReader.EXPAND_FRAMES);
        return methods;
    }

    private static boolean reference(Type type) {
        return type.getSort() == Type.OBJECT || type.getSort() == Type.ARRAY;
    }

    Slot storedReference(int index, int position) {
        for (Slot slot : slots) if (slot.index == index && slot.visibleAt(position)) return slot;
        return null;
    }

    List<Slot> visibleReferences(int position, List<Object> verifierLocals) {
        Map<Integer, Slot> visible = new LinkedHashMap<>();
        for (Slot slot : slots) {
            // ASM represents initialized object/array types by names. A label denotes
            // an uninitialized value, which cannot be passed to a tracing hook.
            if (slot.visibleAt(position) && slot.index < verifierLocals.size()
                    && verifierLocals.get(slot.index) instanceof String) {
                visible.putIfAbsent(slot.index, slot);
            }
        }
        return List.copyOf(visible.values());
    }
}
