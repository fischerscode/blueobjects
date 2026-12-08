package bluej.runtime;

import java.util.HashMap;
import java.util.Map;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;

/** Minimal object-bench model with the same bridge signatures as BlueJ 6.0.1. */
public final class ExecServer {
    private static final Map<String, Object> OBJECTS = new HashMap<>();
    public static void addObject(String scopeId, String instanceName, Object value) {
        OBJECTS.put(scopeId + ":" + instanceName, value);
    }
    public static void removeObject(String scopeId, String instanceName) {
        OBJECTS.remove(scopeId + ":" + instanceName);
    }
    public static ClassLoader newLoader(String classPath) throws java.net.MalformedURLException {
        OBJECTS.clear();
        return new URLClassLoader(new URL[]{URI.create(classPath).toURL()});
    }
}
