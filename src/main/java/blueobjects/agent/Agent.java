package blueobjects.agent;

import java.lang.instrument.Instrumentation;
import java.nio.file.Path;

/** Runs in BlueJ's project VM, never in the IDE VM. */
public final class Agent {
    private static boolean started;

    public static synchronized void premain(String args, Instrumentation instrumentation) {
        if (started) return;
        try {
            Path project = Path.of(System.getProperty("user.dir")).toRealPath();
            RuntimeTrace.start(project);
            instrumentation.addTransformer(new ProjectTransformer(project));
            started = true;
        } catch (Exception e) {
            System.err.println("BlueObjects: " + e.getMessage());
        }
    }
}
