package blueobjects.ui;

import bluej.Config;
import bluej.extensions2.*;
import javafx.scene.control.Alert;
import javafx.scene.control.MenuItem;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public final class BlueObjectsExtension extends Extension {
    private final Map<Path, DiagramWindow> windows = new HashMap<>();
    private String vmArgument;
    private boolean addedArgument;

    @Override public boolean isCompatible() { return getExtensionsAPIVersionMajor() == 3; }
    @Override public String getName() { return "BlueObjects"; }
    @Override public String getVersion() {
        return getClass().getPackage().getImplementationVersion();
    }
    @Override public String getDescription() { return "Live-Objektdiagramm mit animierten Methodenaufrufen"; }

    @Override public void startup(BlueJ bluej) {
        // The public API has no VM-argument hook. BlueJ 6.0 exposes the mutable
        // debug-VM argument list internally; modifying it affects future VMs only.
        try {
            Path jar = Path.of(getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
            vmArgument = "-javaagent:" + jar.toAbsolutePath();
            if (!Boolean.getBoolean("blueobjects.agent.configured")
                && !Config.getDebugVMArgs().contains(vmArgument)) {
                Config.getDebugVMArgs().add(vmArgument);
                addedArgument = true;
            }
        } catch (Exception | LinkageError e) {
            System.err.println("BlueObjects: automatic agent registration unavailable: " + e);
        }
        bluej.setMenuGenerator(new MenuGenerator() {
            @Override public MenuItem getToolsMenuItem(BPackage pkg) {
                MenuItem menu = new MenuItem("Live-Objektdiagramm");
                menu.setOnAction(event -> open(pkg));
                return menu;
            }
        });
    }

    private void open(BPackage pkg) {
        try {
            BProject bluejProject = pkg.getProject();
            Path project = bluejProject.getDir().toPath().toRealPath();
            DiagramWindow old = windows.get(project);
            if (old != null && old.isShowing()) {
                old.focus();
                return;
            }
            DiagramWindow window = new DiagramWindow(project, pkg.getWindow(), bluejProject, () -> windows.remove(project));
            windows.put(project, window);
            window.show();
        } catch (Exception e) {
            Alert alert = new Alert(Alert.AlertType.ERROR, "BlueObjects: " + e.getMessage());
            try { alert.initOwner(pkg.getWindow()); } catch (Exception ignored) {}
            alert.show();
        }
    }

    @Override public void terminate() {
        for (DiagramWindow window : windows.values().toArray(DiagramWindow[]::new)) window.close();
        windows.clear();
        if (addedArgument) Config.getDebugVMArgs().remove(vmArgument);
    }
}
