package blueobjects.agent;

import org.objectweb.asm.*;
import java.util.*;

/** Prefer MethodParameters, then javac's entry-scope LocalVariableTable. */
final class ParameterNames {
    private ParameterNames() {}

    static Map<String, String> read(ClassReader reader) {
        Map<String, String> names = new HashMap<>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                        String signature, String[] exceptions) {
                Type[] types = Type.getArgumentTypes(descriptor);
                if (types.length == 0) return null;
                int count = Math.min(types.length, blueobjects.protocol.Wire.MAX_TRANSFER_VALUES);
                String[] result = new String[count];
                int[] slots = new int[count];
                int slot = (access & Opcodes.ACC_STATIC) == 0 ? 1 : 0;
                for (int i = 0; i < count; i++) {
                    slots[i] = slot;
                    slot += types[i].getSize();
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    int parameter;
                    Label entry;
                    @Override public void visitParameter(String name, int access) {
                        if (parameter < count && name != null) result[parameter] = name;
                        parameter++;
                    }
                    @Override public void visitLabel(Label label) {
                        if (entry == null) entry = label;
                    }
                    @Override public void visitLocalVariable(String name, String descriptor, String signature,
                                                             Label start, Label end, int index) {
                        if (start != entry) return;
                        for (int i = 0; i < count; i++) {
                            if (slots[i] == index && result[i] == null && types[i].getDescriptor().equals(descriptor))
                                result[i] = name;
                        }
                    }
                    @Override public void visitEnd() {
                        for (int i = 0; i < count; i++) if (result[i] == null) result[i] = "p" + (i+1);
                        names.put(name + descriptor, String.join("|",result));
                    }
                };
            }
        }, ClassReader.SKIP_FRAMES);
        return names;
    }
}
