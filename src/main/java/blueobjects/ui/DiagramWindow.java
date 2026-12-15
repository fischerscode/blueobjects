package blueobjects.ui;

import bluej.extensions2.BProject;
import blueobjects.protocol.Wire.Frame;
import blueobjects.protocol.Wire.Kind;
import javafx.animation.AnimationTimer;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.value.ChangeListener;
import javafx.geometry.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;

final class DiagramWindow implements TraceClient.Listener {
    private static final int[] DELAYS = {2000, 1500, 750, 375, 180, 0};
    private static final String[] SPEEDS = {"0,375×", "0,5×", "1×", "2×", "4×", "Originaltempo"};
    private static final String EYE = "M2 11 Q11 1 20 11 Q11 21 2 11 Z M14 11 A3 3 0 1 1 8 11 A3 3 0 1 1 14 11";
    private static final String EYE_OFF = "M3 3 L19 19 M5 7 Q12 3 20 11 Q18 14 15 16 M3 8 L2 11 Q7 18 12 17";
    private static final String VALUES = "M3 5 H14 L20 11 L14 17 H3 Z M7 11 H10 M13 11 H16";
    private static final String ARRANGE = "M2 2 H9 V9 H2 Z M13 2 H20 V9 H13 Z M2 13 H9 V20 H2 Z M13 13 H20 V20 H13 Z";
    private static final String PAUSE = "M8 4 V18 M15 4 V18";
    private static final String PLAY = "M7 4 L18 11 L7 18 Z";
    private static final String STEP = "M5 5 L14 11 L5 17 Z M17 5 V17";
    private static final String CODE = "M7 6 L2 11 L7 16 M15 6 L20 11 L15 16 M12 5 L10 17";
    private static final String INFO = "M20 11 A9 9 0 1 1 2 11 A9 9 0 1 1 20 11 M11 10 V16 M11 6 V7";
    private static final String FOLLOW = "M2 8 V3 H7 M15 3 H20 V8 M20 14 V19 H15 M7 19 H2 V14 M11 7 A4 4 0 1 1 11 15 A4 4 0 1 1 11 7";
    private static final String FIT = "M2 8 V3 H7 M15 3 H20 V8 M20 14 V19 H15 M7 19 H2 V14 M7 8 H15 V14 H7 Z";
    private static final String MINUS = "M5 11 H17";
    private static final String PLUS = "M5 11 H17 M11 5 V17";
    private static final String TRASH = "M3 6 H19 M8 6 V3 H14 V6 M5 6 L6 20 H16 L17 6 M9 9 V16 M13 9 V16";
    private static final String GAUGE = "M3 17 A8 8 0 1 1 19 17 M11 12 L16 7 M11 12 A1.5 1.5 0 1 1 8 12 A1.5 1.5 0 1 1 11 12";
    private static final String LINK = "M10 7 L12 5 Q15 2 18 5 L19 6 Q22 9 19 12 L16 15 M12 15 L10 17 Q7 20 4 17 L3 16 Q0 13 3 10 L6 7 M7 15 L15 7";
    private static final String UNLINK = "M5 17 L3 15 Q0 12 4 8 L7 5 M15 17 L18 14 Q21 11 18 8 L16 6 M3 3 L19 19";
    private static final String OBJECTS = "M2 3 H10 V9 H2 Z M12 13 H20 V19 H12 Z M6 9 V16 H12";
    private static final String SEQUENCE = "M2 2 H8 V6 H2 Z M14 2 H20 V6 H14 Z M5 6 V20 M17 6 V20 M5 10 H17 M14 8 L17 10 L14 12 M17 15 H5 M8 13 L5 15 L8 17";
    private static final String OPTIONS = "M4 5 H18 M4 11 H18 M4 17 H18 M8 3 V7 M14 9 V13 M8 15 V19";
    private final Stage stage = new Stage();
    private final Label status = new Label();
    private final Label speedText = new Label("1×");
    private final DiagramCanvas diagram = new DiagramCanvas();
    private final SequenceDiagram sequence = new SequenceDiagram();
    private final Slider speed = new Slider(0, 5, 2);
    private final Button gc = new Button("GC", icon(TRASH));
    private String pendingGc = "";
    private final TraceClient client;
    private final SourceHighlighter sourceHighlighter;
    private final ToggleButton pause = new ToggleButton("", icon(PAUSE));
    private final Button step = new Button("", icon(STEP));
    private final MenuItem revealSource = new MenuItem("Aktuelle Codezeile zeigen");
    private final MenuItem revealReviewedSource = new MenuItem("Codezeile der Auswahl zeigen");
    private final CheckMenuItem followSource = new CheckMenuItem("Editor automatisch nachführen");
    private final Button fit = new Button("100 %", icon(FIT));
    private Frame animation;
    private double animationProgress = 1;
    private boolean completingPausedFrame;
    private boolean reviewingSource;
    private boolean showingSequence;
    private long lastPulse;

    private record ViewToggles(BooleanProperty values, BooleanProperty following) {
        ViewToggles(boolean showValues, Consumer<Boolean> updateValues, Consumer<Boolean> updateFollowing) {
            this(new SimpleBooleanProperty(showValues), new SimpleBooleanProperty(true));
            values.addListener((obs, previous, selected) -> updateValues.accept(selected));
            following.addListener((obs, previous, selected) -> updateFollowing.accept(selected));
        }

        void bind(CheckMenuItem valuesOption, ToggleButton followButton) {
            valuesOption.selectedProperty().bindBidirectional(values);
            followButton.selectedProperty().bindBidirectional(following);
        }

        void unbind(CheckMenuItem valuesOption, ToggleButton followButton) {
            valuesOption.selectedProperty().unbindBidirectional(values);
            followButton.selectedProperty().unbindBidirectional(following);
        }
    }

    private final AnimationTimer timer = new AnimationTimer() {
        @Override public void handle(long now) {
            double elapsed = lastPulse == 0 ? 0 : Math.min(.075,(now-lastPulse)*1e-9);
            lastPulse = now;
            boolean playing = !pause.isSelected() || completingPausedFrame;
            if (animation != null && playing)
                animationProgress = Math.min(1,animationProgress + elapsed*1000/animation.duration());
            diagram.pulse(elapsed,playing,animationProgress);
            sequence.pulse(elapsed, playing, animationProgress);
            int zoom = showingSequence ? sequence.zoomPercent() : diagram.zoomPercent();
            String percent = zoom + " %";
            if (!fit.getText().equals(percent)) fit.setText(percent);
            if (animation != null && animationProgress >= 1) {
                if (!pause.isSelected()) releaseAnimation();
                else if (completingPausedFrame) {
                    // Keep the new frame visible and unacknowledged until the next click.
                    completingPausedFrame = false;
                    sequence.settleFollowing();
                    updateStepButton();
                }
            }
        }
    };

    DiagramWindow(Path project, Stage owner, Runnable onClose) throws IOException {
        this(project,owner,null,onClose);
    }

    DiagramWindow(Path project, Stage owner, BProject bluejProject, Runnable onClose) throws IOException {
        sourceHighlighter = bluejProject == null ? null : new SourceHighlighter(bluejProject,this::advanceOneStep);
        // An owned JavaFX stage is permanently above its owner on Windows.
        // Keep this a regular, non-modal top-level window instead.
        stage.setTitle("BlueObjects · " + project.getFileName());
        stage.setAlwaysOnTop(false);
        stage.setWidth(1100);
        stage.setHeight(720);
        stage.setMinWidth(530);
        stage.setMinHeight(320);

        speed.setMajorTickUnit(1);
        speed.setMinorTickCount(0);
        speed.setSnapToTicks(true);
        speed.setShowTickMarks(true);
        speed.setAccessibleText("Ausführungsgeschwindigkeit");
        speed.setBlockIncrement(1);
        speed.setMinWidth(80);
        speed.setPrefWidth(108);
        tooltip(speed, "Ausführungsgeschwindigkeit");
        speedText.setStyle("-fx-font-weight: 500; -fx-text-fill: #1D1D1F;");
        speedText.setMinWidth(65);

        BooleanProperty showMethods = new SimpleBooleanProperty(true);
        showMethods.addListener((obs, before, selected) -> diagram.setShowMethods(selected));
        CheckMenuItem methodsOption = new CheckMenuItem("Methoden anzeigen");
        methodsOption.selectedProperty().bindBidirectional(showMethods);
        CheckMenuItem valuesOption = new CheckMenuItem("Werte anzeigen");
        MenuButton visibility = new MenuButton("Sichtbarkeit", null, methodsOption, valuesOption);
        visibility.getStyleClass().addAll("tool-button", "visibility-menu");
        tooltip(visibility, "Sichtbarkeit einstellen");

        ToggleButton visibilityQuick = new ToggleButton();
        visibilityQuick.getStyleClass().addAll("tool-button", "visibility-quick");
        visibilityQuick.selectedProperty().bindBidirectional(showMethods);
        tooltip(visibilityQuick, "Methoden ausblenden");
        updateVisibilityQuick(visibilityQuick);
        visibilityQuick.selectedProperty().addListener((obs, before, selected) -> updateVisibilityQuick(visibilityQuick));

        MenuItem arrange = new MenuItem("Objekte automatisch anordnen", icon(ARRANGE));
        arrange.setOnAction(e -> diagram.arrange());
        gc.getStyleClass().add("tool-button");
        gc.setDisable(true);
        tooltip(gc, "Garbage Collection anstoßen – nicht mehr erreichbare Objekte können freigegeben werden");

        ToggleButton follow = new ToggleButton("Folgen",icon(FOLLOW));
        follow.getStyleClass().add("tool-button");
        tooltip(follow, "Dem Ablauf automatisch folgen");
        ViewToggles objectToggles = new ViewToggles(false, diagram::setShowValues, diagram::setFollowing);
        ViewToggles sequenceToggles = new ViewToggles(true, sequence::setValues, sequence::setFollowing);
        objectToggles.bind(valuesOption, follow);
        diagram.onManualNavigation(() -> objectToggles.following().set(false));
        sequence.onReview(() -> sequenceToggles.following().set(false));

        pause.getStyleClass().add("tool-button");
        pause.setDisable(true);
        tooltip(pause,"Ausführung pausieren (Leertaste)");
        step.getStyleClass().add("tool-button");
        step.setDisable(true);
        tooltip(step,"Nächsten Schritt zeigen (F8)");
        step.setOnAction(event -> advanceOneStep());
        MenuButton code = new MenuButton("Code",icon(CODE),revealReviewedSource,revealSource,followSource);
        code.getStyleClass().add("tool-button");
        code.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        tooltip(code,"Codezeile im BlueJ-Editor");
        revealSource.setDisable(true);
        revealSource.setOnAction(event -> revealPausedSource());
        revealReviewedSource.setVisible(false);
        revealReviewedSource.disableProperty().bind(sequence.reviewedSourceProperty().isNull());
        revealReviewedSource.setOnAction(event -> Platform.runLater(() -> {
            var source = sequence.reviewedSourceProperty().get();
            if (stage.isShowing() && sourceHighlighter != null && source != null) {
                reviewingSource = true;
                sourceHighlighter.show(source, SourceHighlighter.Focus.REVEAL, pause.isSelected());
            }
        }));
        followSource.selectedProperty().addListener((obs,before,selected) -> {
            if (selected) revealPausedSource();
        });
        Button zoomOut = zoomButton(MINUS,"Verkleinern",1/1.2);
        Button zoomIn = zoomButton(PLUS,"Vergrößern",1.2);
        fit.getStyleClass().add("tool-button");
        fit.setMinWidth(91);
        tooltip(fit,"Alle Objekte einpassen");
        fit.setOnAction(event -> {
            if (showingSequence) sequence.fitWidth();
            else {
                follow.setSelected(false);
                diagram.fitAll();
            }
        });

        ToggleButton legendButton = new ToggleButton("Legende",icon(INFO));
        legendButton.getStyleClass().add("tool-button");
        legendButton.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        tooltip(legendButton,"Legende ein- oder ausblenden");
        DiagramLegend legend = new DiagramLegend();
        legend.prefWidthProperty().bind(Bindings.min(322,stage.widthProperty().multiply(.47)));
        DiagramLegend sequenceLegend = new DiagramLegend(true);
        sequenceLegend.prefWidthProperty().bind(legend.prefWidthProperty());

        ToggleGroup views = new ToggleGroup();
        ToggleButton objectsView = viewButton("Objekte", OBJECTS, "Objektdiagramm anzeigen", views);
        ToggleButton sequenceView = viewButton("Sequenz", SEQUENCE, "Sequenzdiagramm anzeigen", views);
        views.selectToggle(objectsView);
        var emptySequence = sequenceView.selectedProperty().and(sequence.emptyProperty());
        zoomOut.disableProperty().bind(emptySequence);
        zoomIn.disableProperty().bind(emptySequence);
        fit.disableProperty().bind(emptySequence);
        CheckMenuItem animate = new CheckMenuItem("Animationen");
        animate.setSelected(true);
        animate.selectedProperty().addListener((obs, previous, selected) -> sequence.setAnimations(selected));
        MenuItem clear = new MenuItem("Verlauf leeren …");
        clear.disableProperty().bind(sequence.emptyProperty());
        MenuButton options = new MenuButton("", icon(OPTIONS), arrange, animate, clear);
        options.getStyleClass().add("tool-button");
        tooltip(options, "Diagrammoptionen");
        methodsOption.visibleProperty().bind(sequenceView.selectedProperty().not());
        arrange.visibleProperty().bind(sequenceView.selectedProperty().not());
        animate.visibleProperty().bind(sequenceView.selectedProperty());
        clear.visibleProperty().bind(sequenceView.selectedProperty());
        clear.setOnAction(event -> {
            var confirm = new Alert(Alert.AlertType.CONFIRMATION, "Den bisherigen Sequenzverlauf leeren?",
                new ButtonType("Abbrechen", ButtonBar.ButtonData.CANCEL_CLOSE),
                new ButtonType("Leeren", ButtonBar.ButtonData.OK_DONE));
            confirm.initOwner(stage);
            confirm.setTitle("Sequenzverlauf leeren");
            confirm.setHeaderText(null);
            confirm.getDialogPane().getStylesheets().add(getClass().getResource("schulzeug.css").toExternalForm());
            confirm.showAndWait().filter(button -> button.getButtonData() == ButtonBar.ButtonData.OK_DONE)
                .ifPresent(button -> {
                    sequence.clear();
                    sequenceToggles.following().set(true);
                    sequenceView.requestFocus();
                });
        });

        HBox playback = group(pause,step,icon(GAUGE),speed,speedText);
        HBox display = group(new HBox(visibilityQuick, visibility),follow);
        HBox navigation = group(zoomOut,fit,zoomIn);
        HBox tools = sourceHighlighter == null ? group(gc,legendButton,options,status)
            : group(gc,code,legendButton,options,status);
        FlowPane header = new FlowPane(8,5,group(objectsView,sequenceView),playback,display,navigation,tools);
        header.getStyleClass().add("toolbar");
        header.setPadding(new Insets(4,8,4,8));
        connection(false, "Warte auf die Projekt-VM. Falls nötig, Java-VM in BlueJ zurücksetzen.");

        Pane viewport = new Pane(diagram) {
            @Override protected void layoutChildren() {
                if (diagram.getWidth() != getWidth() || diagram.getHeight() != getHeight())
                    diagram.setViewport(getWidth(),getHeight());
            }
        };
        diagram.setManaged(false);
        viewport.setMinSize(0,0);
        BorderPane root = new BorderPane();
        root.setTop(header);
        root.setCenter(viewport);
        sequenceView.selectedProperty().addListener((obs, before, selected) -> {
            showingSequence = selected;
            if (reviewingSource && !selected) restoreCurrentSource();
            (selected ? objectToggles : sequenceToggles).unbind(valuesOption, follow);
            (selected ? sequenceToggles : objectToggles).bind(valuesOption, follow);
            visibilityQuick.selectedProperty().unbindBidirectional(selected ? showMethods : sequenceToggles.values());
            visibilityQuick.selectedProperty().bindBidirectional(selected ? sequenceToggles.values() : showMethods);
            updateVisibilityQuick(visibilityQuick);
            String fitAction = selected ? "Sequenzbreite einpassen" : "Alle Objekte einpassen";
            fit.getTooltip().setText(fitAction);
            fit.setAccessibleText(fitAction);
            revealReviewedSource.setVisible(selected);
            root.setCenter(selected ? sequence : viewport);
            sequence.setShown(selected);
            if (legendButton.isSelected()) root.setRight(selected ? sequenceLegend : legend);
        });
        legendButton.selectedProperty().addListener((obs,before,selected) -> {
            DiagramLegend currentLegend = sequenceView.isSelected() ? sequenceLegend : legend;
            root.setRight(selected ? currentLegend : null);
            if (selected) currentLegend.requestFocus();
            else legendButton.requestFocus();
        });
        Scene scene = new Scene(root);
        scene.getStylesheets().add(getClass().getResource("schulzeug.css").toExternalForm());
        stage.setScene(scene);

        client = new TraceClient(project, this);
        sequence.reviewedSourceProperty().addListener((obs, before, current) -> {
            if (reviewingSource) restoreCurrentSource();
        });
        pause.selectedProperty().addListener((obs,before,paused) -> {
            client.setPaused(paused);
            sequence.setOriginalTempo(!paused && speed.getValue() >= 4.5);
            completingPausedFrame = false;
            pause.setGraphic(icon(paused ? PLAY : PAUSE));
            String action = paused ? "Ausführung fortsetzen (Leertaste)" : "Ausführung pausieren (Leertaste)";
            pause.setAccessibleText(action);
            pause.getTooltip().setText(action);
            if (paused) {
                diagram.stopFollowingMotion();
                markPausedSource();
            }
            else {
                restoreCurrentSource();
                diagram.resumeFollowingMotion();
                if (speed.getValue() >= 4.5) releaseAnimation();
            }
            updateStepButton();
        });
        scene.addEventFilter(KeyEvent.KEY_RELEASED,event -> {
            if (event.getCode() == KeyCode.F8 && !step.isDisabled()) {
                step.fire();
                event.consume();
            }
        });
        scene.addEventFilter(KeyEvent.KEY_PRESSED,event -> {
            if (event.getCode() == KeyCode.ESCAPE && legendButton.isSelected()) {
                legendButton.setSelected(false);
                event.consume();
            } else if (event.getCode() == KeyCode.SPACE && !pause.isDisabled()
                && !(scene.getFocusOwner() instanceof ButtonBase)) {
                pause.fire();
                event.consume();
            }
        });
        gc.setOnAction(e -> {
            String request = client.requestGc();
            if (!request.isEmpty()) {
                pendingGc = request;
                ProgressIndicator busy = new ProgressIndicator();
                busy.setPrefSize(20,20);
                busy.setMaxSize(20,20);
                busy.setMouseTransparent(true);
                gc.setGraphic(busy);
                gc.setDisable(true);
            }
        });
        speed.valueProperty().addListener((obs, a, b) -> {
            int index = Math.max(0, Math.min(5, (int) Math.round(b.doubleValue())));
            speedText.setText(SPEEDS[index]);
            client.setDelay(DELAYS[index]);
            sequence.setOriginalTempo(index == 5 && !pause.isSelected());
            if (index == 5 && !pause.isSelected()) releaseAnimation();
        });
        ChangeListener<Boolean> ownerClosed = (obs, was, showing) -> {
            if (!showing) stage.close();
        };
        owner.showingProperty().addListener(ownerClosed);
        stage.setOnHidden(event -> {
            owner.showingProperty().removeListener(ownerClosed);
            if (sourceHighlighter != null) sourceHighlighter.reset();
            timer.stop();
            client.close();
            onClose.run();
        });
        timer.start();
    }

    private static ToggleButton viewButton(String label, String path, String description, ToggleGroup group) {
        ToggleButton button = new ToggleButton(label, icon(path)) {
            @Override public void fire() {
                if (!isSelected()) super.fire();
            }
        };
        button.getStyleClass().add("tool-button");
        button.setToggleGroup(group);
        tooltip(button, description);
        return button;
    }

    private Button zoomButton(String path,String title,double factor) {
        Button button = new Button("",icon(path));
        button.getStyleClass().add("tool-button");
        tooltip(button,title);
        button.setOnAction(event -> {
            if (showingSequence) sequence.zoom(factor);
            else diagram.zoom(factor);
        });
        return button;
    }

    private void updateVisibilityQuick(ToggleButton button) {
        boolean visible = button.isSelected();
        button.setGraphic(icon(showingSequence ? VALUES : visible ? EYE : EYE_OFF));
        String what = showingSequence ? "Werte" : "Methoden";
        String action = what + (visible ? " ausblenden" : " anzeigen");
        button.setAccessibleText(action);
        button.getTooltip().setText(action);
    }

    private static HBox group(javafx.scene.Node... nodes) {
        HBox box = new HBox(4,nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private static SVGPath icon(String data) {
        SVGPath shape = new SVGPath();
        shape.setContent(data);
        shape.setFill(Color.TRANSPARENT);
        shape.setStroke(Color.web("#515154"));
        shape.setStrokeWidth(1.7);
        shape.setStrokeLineCap(StrokeLineCap.ROUND);
        shape.setStrokeLineJoin(StrokeLineJoin.ROUND);
        shape.setMouseTransparent(true);
        return shape;
    }

    private static void tooltip(Control control, String title) {
        Tooltip tooltip = new Tooltip(title);
        tooltip.setShowDelay(Duration.millis(400));
        control.setTooltip(tooltip);
        control.setAccessibleText(title);

        // A popup shown explicitly for keyboard focus needs its own dismiss timer.
        Tooltip focusHint = new Tooltip();
        focusHint.textProperty().bind(tooltip.textProperty());
        PauseTransition delay = new PauseTransition();
        delay.durationProperty().bind(tooltip.showDelayProperty());
        PauseTransition dismissAfter = new PauseTransition();
        dismissAfter.durationProperty().bind(tooltip.showDurationProperty());
        dismissAfter.setOnFinished(e -> focusHint.hide());
        Runnable dismiss = () -> {
            delay.stop();
            dismissAfter.stop();
            focusHint.hide();
        };
        delay.setOnFinished(e -> {
            Scene scene = control.getScene();
            if (!control.isFocused() || control.isHover() || scene == null
                    || scene.getWindow() == null || !scene.getWindow().isShowing()) return;
            Bounds screen = control.localToScreen(control.getBoundsInLocal());
            if (screen == null) return;
            focusHint.show(control,screen.getMinX(),screen.getMaxY()+5);
            dismissAfter.playFromStart();
        });
        control.focusedProperty().addListener((obs, before, focused) -> {
            if (focused && !control.isHover()) delay.playFromStart();
            else dismiss.run();
        });
        control.hoverProperty().addListener((obs, before, hovered) -> {
            if (hovered) dismiss.run();
        });
        control.addEventFilter(MouseEvent.MOUSE_PRESSED,e -> dismiss.run());
        control.addEventFilter(KeyEvent.KEY_PRESSED,e -> dismiss.run());
    }

    private void connection(boolean connected, String description) {
        SVGPath shape = icon(connected ? LINK : UNLINK);
        shape.setStroke(Color.web(connected ? "#237344" : "#805500"));
        status.setGraphic(shape);
        status.setText(connected ? "" : "VM");
        status.setStyle("-fx-text-fill: #805500; -fx-font-size: 13px;");
        status.setAccessibleText(description);
        Tooltip hint = new Tooltip(description);
        hint.setShowDelay(Duration.millis(400));
        status.setTooltip(hint);
    }

    void show() { stage.show(); }
    void focus() { stage.toFront(); stage.requestFocus(); }
    boolean isShowing() { return stage.isShowing(); }
    void close() { stage.close(); }

    private void resetGc(boolean connected) {
        pendingGc = "";
        gc.setGraphic(icon(TRASH));
        gc.setDisable(!connected);
    }

    @Override public void connected() {
        reviewingSource = false;
        if (sourceHighlighter != null) sourceHighlighter.reset();
        resetGc(true);
        pause.setDisable(false);
        resetPlayback();
        diagram.reset();
        sequence.reset(true);
        connection(true, "Mit der Projekt-VM verbunden");
    }

    @Override public void disconnected() {
        reviewingSource = false;
        if (sourceHighlighter != null) sourceHighlighter.reset();
        resetGc(false);
        pause.setDisable(true);
        pause.setSelected(false);
        resetPlayback();
        diagram.reset();
        sequence.reset(false);
        connection(false, "Projekt-VM nicht erreichbar. Java-VM in BlueJ zurücksetzen.");
    }

    @Override public void frame(Frame frame) {
        sequence.accept(frame);
        if (!pendingGc.isEmpty() && frame.gcCompleted().equals(pendingGc)) resetGc(true);
        if (frame.kind() == Kind.SNAPSHOT) {
            if (sourceHighlighter != null && !reviewingSource) sourceHighlighter.clearMark();
            resetPlayback();
            diagram.setFrame(frame, 1);
        } else {
            animation = frame;
            animationProgress = 0;
            diagram.setFrame(frame, 0);
            if (pause.isSelected()) {
                markPausedSource();
                completePausedFrame();
            }
            else if (speed.getValue() >= 4.5) releaseAnimation();
        }
        updateStepButton();
    }

    private void advanceOneStep() {
        if (step.isDisabled()) return;
        if (animationProgress < 1) completePausedFrame();
        else releaseAnimation();
        updateStepButton();
    }

    private void completePausedFrame() {
        completingPausedFrame = true;
        diagram.resumeFollowingMotion();
    }

    private void releaseAnimation() {
        if (animation == null) return;
        if (animationProgress < 1) diagram.setProgress(1);
        sequence.finishMessage();
        client.acknowledge(animation);
        resetPlayback();
    }

    private void resetPlayback() {
        animation = null;
        animationProgress = 1;
        completingPausedFrame = false;
        updateStepButton();
    }

    private void updateStepButton() {
        step.setDisable(!pause.isSelected() || pause.isDisabled() || animation == null || completingPausedFrame);
        revealSource.setDisable(!pause.isSelected() || animation == null || animation.source() == null);
        String label = animationProgress < 1 && !completingPausedFrame
            ? "Aktuellen Schritt zu Ende zeigen (F8)" : "Nächsten Schritt zeigen (F8)";
        step.setAccessibleText(label);
        step.getTooltip().setText(label);
    }

    private void markPausedSource() {
        reviewingSource = false;
        showPausedSource(followSource.isSelected() ? SourceHighlighter.Focus.FOLLOW : SourceHighlighter.Focus.KEEP);
    }

    private void revealPausedSource() {
        // BlueJ can activate a separate window. Let JavaFX dismiss the menu first.
        Platform.runLater(() -> {
            if (stage.isShowing()) {
                reviewingSource = false;
                showPausedSource(SourceHighlighter.Focus.REVEAL);
            }
        });
    }

    private void restoreCurrentSource() {
        reviewingSource = false;
        if (sourceHighlighter == null) return;
        sourceHighlighter.reset();
        if (pause.isSelected()) markPausedSource();
    }

    private void showPausedSource(SourceHighlighter.Focus focus) {
        if (sourceHighlighter != null && pause.isSelected() && animation != null)
            sourceHighlighter.show(animation.source(),focus);
    }
}
