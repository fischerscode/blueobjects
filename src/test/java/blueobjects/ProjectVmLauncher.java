package blueobjects;

import java.net.URLClassLoader;
import java.nio.file.Path;

/** Models BlueJ's project URLClassLoader, whose parent can see the Java agent. */
public final class ProjectVmLauncher {
    public static void main(String[] args) throws Exception {
        try (var loader = new URLClassLoader(new java.net.URL[]{
            Path.of(".").toRealPath().toUri().toURL()
        })) {
            var scenario = Class.forName(args.length == 0 ? "Scenario" : args[0], true, loader);
            scenario.getMethod("main", String[].class).invoke(null, (Object) new String[0]);
        }
    }
}
