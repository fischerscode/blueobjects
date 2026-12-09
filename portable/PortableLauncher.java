package blueobjects.portable;

import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import javax.swing.JOptionPane;

/** Start the packaged BlueJ with isolated preferences and a project VM agent. */
public final class PortableLauncher {
    public static void main(String[] args) {
        try {
            launch();
        } catch (Exception e) {
            e.printStackTrace();
            if (!GraphicsEnvironment.isHeadless()) {
                JOptionPane.showMessageDialog(null, e.toString(), "BlueObjects", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private static void launch() throws Exception {
        Path root = Path.of(PortableLauncher.class.getProtectionDomain().getCodeSource()
            .getLocation().toURI()).getParent();
        Path bluej = root.resolve("bluej");
        Path lib = bluej.resolve("lib");
        Path settings = Files.createDirectories(root.resolve("Einstellungen"));
        Path runtime = Files.createTempDirectory(settings, "Laufzeit-");
        try {
            Optional<Path> project = projectPath(root);
            Path agent = lib.resolve("extensions2/blueobjects.jar");
            String classpath;
            try (var files = Files.list(lib)) {
                classpath = files.filter(p -> p.getFileName().toString().matches("(boot|javafx-.+)\\.jar"))
                    .map(PortableLauncher::path).sorted().collect(Collectors.joining(File.pathSeparator));
            }

            Path debugArgs = runtime.resolve("projekt-vm.args");
            Path ideArgs = runtime.resolve("bluej.args");
            String home = "-Dblueobjects.home=" + path(runtime.resolve("Austausch"));
            writeArgs(debugArgs, List.of("-ea", "-javaagent:" + path(agent), home));
            String vmArgs = "\"" + "@" + path(debugArgs) + "\"";
            List<String> bluejArgs = new ArrayList<>(List.of(home, "-Dblueobjects.agent.configured=true",
                "-Xmx768M", "-cp", classpath, "bluej.Boot",
                "-bluej.userHome=" + path(settings), "-bluej.vm.args=" + vmArgs,
                "-bluej.language=german", "-blackbox.uuid=optout", "-bluej.uid=private"));
            project.ifPresent(dir -> bluejArgs.add(path(dir)));
            writeArgs(ideArgs, bluejArgs);
            Path log = settings.resolve("start.log");
            Process process = new ProcessBuilder(bluej.resolve("jdk/bin/javaw.exe").toString(), "@" + path(ideArgs))
                .directory(root.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            if (process.waitFor() != 0) {
                throw new IllegalStateException("BlueJ konnte nicht starten. Protokoll: " + log);
            }
        } finally {
            try (var files = Files.walk(runtime)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // A project VM shutting down can still hold a file open for a moment.
            }
        }
    }

    static Optional<Path> projectPath(Path root) throws IOException {
        Path config = root.resolve("Projekt.txt");
        if (Files.notExists(config)) return Optional.empty();
        String name = Files.readString(config).replaceFirst("^\\uFEFF", "").strip();
        if (name.isEmpty()) return Optional.empty();
        Path project = root.resolve(name).normalize();
        if (!Files.isRegularFile(project.resolve("package.bluej"))
            && !Files.isRegularFile(project.resolve("bluej.pkg"))) {
            throw new IOException("Kein BlueJ-Projekt gefunden: " + project);
        }
        return Optional.of(project.toRealPath());
    }

    private static String path(Path p) { return p.toAbsolutePath().toString().replace('\\', '/'); }

    private static void writeArgs(Path file, List<String> args) throws IOException {
        String text = args.stream().map(arg -> "\"" + arg.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
            .collect(Collectors.joining("\n", "", "\n"));
        Files.writeString(file, text);
    }
}
