package blueobjects.ui;

import bluej.editor.flow.FlowEditor;
import bluej.extensions2.BClass;
import bluej.extensions2.BPackage;
import bluej.extensions2.BProject;
import bluej.extensions2.ExtensionException;
import bluej.extensions2.editor.EditorBridge;
import bluej.extensions2.editor.JavaEditor;
import blueobjects.protocol.Wire.SourcePosition;
import javafx.event.EventHandler;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Window;

/** Displays BlueJ's native step mark for the selected diagram event. */
final class SourceHighlighter {
    enum Focus { KEEP, FOLLOW, REVEAL }

    private final BProject project;
    private final EventHandler<KeyEvent> stepKey;
    private FlowEditor markedEditor;
    private int markedLine = -1;
    private Window keyboardWindow;

    SourceHighlighter(BProject project, Runnable step) {
        this.project = project;
        stepKey = event -> {
            if (event.getCode() != KeyCode.F8 || event.isShiftDown() || event.isControlDown()
                    || event.isAltDown() || event.isMetaDown()) return;
            // In the BlueJ editor, an unhandled F8 press would comment out code.
            event.consume();
            if (event.getEventType() == KeyEvent.KEY_RELEASED) step.run();
        };
    }

    void show(SourcePosition source, Focus focus) {
        show(source, focus, true);
    }

    void show(SourcePosition source, Focus focus, boolean stepEnabled) {
        try {
            JavaEditor javaEditor = editorAt(source,focus != Focus.KEEP);
            if (javaEditor == null || !(EditorBridge.getJavaEditor(javaEditor) instanceof FlowEditor editor)) {
                clearMark();
                return;
            }
            int line = source.line() - 1;
            boolean alreadyMarked = markedEditor == editor && markedLine == line && editor.getStepLine() == line;
            boolean bringToFront = focus == Focus.REVEAL || (focus == Focus.FOLLOW
                && (markedEditor != editor || !editor.isOpen()));
            if (!alreadyMarked) {
                clearMark();
                if (editor.getStepLine() != -1) return; // A BlueJ debugger session owns this mark.
            }
            if (bringToFront) javaEditor.setVisible(true);
            followKeys(stepEnabled ? editor.getWindow() : null);
            if (alreadyMarked) return;
            editor.setStepMark(source.line(),null,false,null);
            markedEditor = editor;
            markedLine = line;
        } catch (ExtensionException | RuntimeException | LinkageError ignored) {
            clearMark();
        }
    }

    private JavaEditor editorAt(SourcePosition source, boolean openIfNeeded) throws ExtensionException {
        if (source == null || source.line() < 1 || !source.file().endsWith(".java")
                || source.file().contains("/") || source.file().contains("\\")) return null;
        int split = source.owner().lastIndexOf('.');
        BPackage pkg = project.getPackage(split < 0 ? "" : source.owner().substring(0,split));
        if (pkg == null) return null;
        String fileClass = source.file().substring(0,source.file().length()-5);
        BClass sourceClass = pkg.getBClass(fileClass);
        if (sourceClass == null || !sourceClass.isCompiled()) return null;
        JavaEditor editor = openIfNeeded ? sourceClass.getJavaEditor() : sourceClass.getJavaEditorIfOpen();
        return editor != null && (openIfNeeded || editor.isVisible()) && source.line() <= editor.getLineCount()
            ? editor : null;
    }

    void clearMark() {
        if (markedEditor != null && markedEditor.getStepLine() == markedLine) markedEditor.removeStepMark();
        markedEditor = null;
        markedLine = -1;
    }

    void reset() {
        clearMark();
        followKeys(null);
    }

    private void followKeys(Window window) {
        if (keyboardWindow == window) return;
        if (keyboardWindow != null) {
            keyboardWindow.removeEventFilter(KeyEvent.KEY_PRESSED,stepKey);
            keyboardWindow.removeEventFilter(KeyEvent.KEY_RELEASED,stepKey);
        }
        keyboardWindow = window;
        if (window != null) {
            window.addEventFilter(KeyEvent.KEY_PRESSED,stepKey);
            window.addEventFilter(KeyEvent.KEY_RELEASED,stepKey);
        }
    }
}
