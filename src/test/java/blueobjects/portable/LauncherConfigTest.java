package blueobjects.portable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class LauncherConfigTest {
    public static void main(String[] args) throws IOException {
        Path root = Files.createDirectory(Path.of(args[0]));
        Path config = root.resolve("Projekt.txt");
        check(PortableLauncher.projectPath(root).isEmpty(), "first launch needs no project");
        Files.writeString(config, "\uFEFF\n ");
        check(PortableLauncher.projectPath(root).isEmpty(), "a blank optional config is accepted");

        Path project = Files.createDirectory(root.resolve("Eigene Projekte"));
        Files.createFile(project.resolve("package.bluej"));
        Files.writeString(config, "Eigene Projekte\n");
        check(PortableLauncher.projectPath(root).orElseThrow().equals(project.toRealPath()), "relative start folder");
        Files.writeString(config, project.toString());
        check(PortableLauncher.projectPath(root).orElseThrow().equals(project.toRealPath()), "absolute start folder");

        Files.writeString(config, "Fehlt");
        try {
            PortableLauncher.projectPath(root);
            throw new AssertionError("an invalid configured path should report the error");
        } catch (IOException expected) {
            check(expected.getMessage().contains("Fehlt"), "the error names the invalid folder");
        }
        System.out.println("PASS: optional Portable project config, BOM, relative and absolute project paths");
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
