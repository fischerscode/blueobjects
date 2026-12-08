package blueobjects.ui;

import blueobjects.protocol.MethodNames;
import blueobjects.protocol.Wire.*;
import java.util.*;

/** Object cards list instance methods, never constructor lifecycle hooks. */
final class MethodRows {
    private MethodRows() {}

    static List<String> visible(Node node, Frame frame) {
        Set<String> methods = new LinkedHashSet<>();
        for (String method : node.methods()) add(methods, method);
        if (frame != null) {
            for (Activity activity : frame.activities())
                if (activity.object() == node.id()) add(methods, activity.method());
            if (frame.kind() == Kind.ENTER || frame.kind() == Kind.EXIT) {
                long callee = frame.kind() == Kind.ENTER ? frame.to() : frame.from();
                long caller = frame.kind() == Kind.ENTER ? frame.from() : frame.to();
                if (callee == node.id()) add(methods, frame.method());
                if (caller == node.id()) add(methods, frame.caller());
            }
        }
        return List.copyOf(methods);
    }

    private static void add(Set<String> methods, String method) {
        if (!method.isEmpty() && !MethodNames.isConstructor(method)) methods.add(method);
    }
}
