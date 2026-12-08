package blueobjects.protocol;

import java.util.Arrays;
import java.util.stream.Collectors;

public final class MethodNames {
    private MethodNames() {}

    public static String signature(String owner, String method, String... parameterTypes) {
        return owner + "." + method + "(" + String.join(", ", parameterTypes) + ")";
    }

    public static String signature(java.lang.reflect.Method method) {
        return signature(method.getDeclaringClass().getName(), method.getName(),
            Arrays.stream(method.getParameterTypes()).map(Class::getTypeName).toArray(String[]::new));
    }

    public static String memberKey(String signature) {
        int paren = signature.indexOf('(');
        return paren < 0 ? signature : signature.substring(signature.lastIndexOf('.', paren) + 1);
    }

    public static boolean isConstructor(String signature) {
        return memberKey(signature).startsWith("<init>(");
    }

    public static String display(String signature) {
        int paren = signature.indexOf('(');
        if (paren < 0) return signature;
        int owner = signature.lastIndexOf('.', paren);
        String name = signature.substring(owner + 1, paren);
        String parameters = signature.substring(paren + 1, signature.length() - 1);
        if (parameters.isEmpty()) return name + "()";
        return name + "(" + Arrays.stream(parameters.split(", "))
            .map(type -> type.substring(type.lastIndexOf('.') + 1).replace('$', '.'))
            .collect(Collectors.joining(", ")) + ")";
    }
}
