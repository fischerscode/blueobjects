package blueobjects.ui;

import blueobjects.protocol.MethodNames;
import blueobjects.protocol.Wire.Frame;
import blueobjects.protocol.Wire.SourcePosition;
import blueobjects.ui.SequenceHistory.*;
import javafx.animation.Interpolator;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class SequenceDiagram extends BorderPane {
    private static final double COLUMN = 184, LEFT = 112, ROW = 54, TOP = 16, HEADER = 62, ACTIVATION_TAIL = 28;
    private static final Color LINE = Color.web("#85858B"),
        CALL = Color.web("#0066D6"), RETURN = Color.web("#237344"), CREATE = Color.web("#6444A1"),
        THROW = Color.web("#B8261D"), SELECTED = Color.web("#DCEEFF");
    private final SequenceHistory history = new SequenceHistory();
    private final Group marks = new Group();
    private final Group headers = new Group();
    private final Pane header = new Pane(headers);
    private final Pane chart = new Pane(marks);
    private final ScrollPane scroll = new ScrollPane(chart);
    private final Label empty = new Label();
    private final Label notice = new Label("Originaltempo · Aufzeichnung pausiert");
    private final Map<Long, Button> buttons = new HashMap<>();
    private final Map<Long, Rectangle> bands = new HashMap<>();
    private final Map<Lane, Double> columns = new HashMap<>();
    private final Map<Lane, Double> births = new HashMap<>();
    private final Map<Lane, VBox> pinned = new HashMap<>();
    private List<Message> rendered = List.of();
    private Message reviewed;
    private final ReadOnlyBooleanWrapper noMessages = new ReadOnlyBooleanWrapper(true);
    private final ReadOnlyObjectWrapper<SourcePosition> reviewedSource = new ReadOnlyObjectWrapper<>();
    private boolean shown, connected, originalTempo, followQueued, values = true, following = true;
    private boolean animations = true;
    private long animatedSequence = -1;
    private double messageProgress = 1;
    private MovingMessage moving;
    private Point2D scrollTarget;
    private Runnable onReview = () -> {};

    private record MovingMessage(SequenceArrow arrow, Rectangle band, List<SequenceActivation> activations,
                                 Line lifeline, VBox head) {
        void show(double progress) {
            double approach = phase(progress, 0, .22);
            arrow.setProgress(phase(progress, .18, .78));
            band.setOpacity(Interpolator.EASE_OUT.interpolate(.25, 1.0, Math.min(1, progress / .34)));
            double arrival = phase(progress, .78, 1);
            for (SequenceActivation activation : activations) activation.show(approach, arrival);
            if (lifeline != null) lifeline.setOpacity(arrival);
            if (head != null) head.setOpacity(arrival);
        }

        private static double phase(double progress, double start, double end) {
            double fraction = Math.clamp((progress - start) / (end - start), 0, 1);
            return Interpolator.EASE_BOTH.interpolate(0.0, 1.0, fraction);
        }
    }

    SequenceDiagram() {
        getStyleClass().add("sequence-diagram");
        scroll.setAccessibleText("Sequenzdiagramm");
        scroll.setPannable(true);
        marks.setManaged(false);
        marks.setMouseTransparent(true);
        header.getStyleClass().add("sequence-header");
        header.setMinHeight(HEADER);
        header.setMinWidth(0);
        header.setPrefWidth(0);
        header.setPrefHeight(HEADER);
        header.setMaxHeight(HEADER);
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(header.widthProperty());
        clip.heightProperty().bind(header.heightProperty());
        header.setClip(clip);

        empty.getStyleClass().add("sequence-empty");
        empty.setWrapText(true);
        empty.setPadding(new Insets(16));
        empty.setAlignment(Pos.CENTER);
        notice.getStyleClass().add("sequence-notice");
        notice.setWrapText(true);
        StackPane workspace = new StackPane(scroll, empty);
        workspace.setMinSize(0, 0);
        setCenter(workspace);

        scroll.hvalueProperty().addListener((obs, previous, current) -> syncHeader());
        scroll.vvalueProperty().addListener((obs, previous, current) -> syncHeader());
        scroll.viewportBoundsProperty().addListener((obs, previous, current) -> {
            syncHeader();
            if (previous.getWidth() != current.getWidth() || previous.getHeight() != current.getHeight())
                queueFollow();
        });
        scroll.addEventFilter(ScrollEvent.SCROLL, event -> stopFollowing());
        scroll.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            for (var node = event.getPickResult().getIntersectedNode(); node != null; node = node.getParent()) {
                if (node instanceof ScrollBar) stopFollowing();
                if (node instanceof Button || node == scroll) break;
            }
        });
        chart.addEventFilter(MouseEvent.DRAG_DETECTED, event -> stopFollowing());
        scroll.setOnKeyPressed(event -> {
            switch (event.getCode()) {
                case UP, DOWN, LEFT, RIGHT, PAGE_UP, PAGE_DOWN, HOME, END -> stopFollowing();
                default -> {}
            }
        });
        updateStatus();
    }

    void onReview(Runnable action) { onReview = action; }
    ReadOnlyObjectProperty<SourcePosition> reviewedSourceProperty() { return reviewedSource.getReadOnlyProperty(); }
    ReadOnlyBooleanProperty emptyProperty() { return noMessages.getReadOnlyProperty(); }

    void setShown(boolean value) {
        shown = value;
        if (shown) {
            render();
            jumpToLatest();
        } else scrollTarget = null;
    }

    void setFollowing(boolean value) {
        following = value;
        if (value) {
            select(null);
            jumpToLatest();
        } else {
            scrollTarget = null;
            finishMessage();
            updateBands();
        }
    }

    private void jumpToLatest() {
        Platform.runLater(() -> {
            if (shown && following) followLast(true);
        });
    }

    private void queueFollow() {
        if (!shown || !following || followQueued) return;
        followQueued = true;
        Platform.runLater(() -> {
            followQueued = false;
            if (shown && following) followLast(false);
        });
    }

    void setValues(boolean value) {
        values = value;
        if (shown) render();
    }

    void setAnimations(boolean enabled) {
        animations = enabled;
        if (!enabled) {
            finishMessage();
            if (shown && following) followLast(true);
        }
    }

    void setOriginalTempo(boolean value) {
        if (!value && originalTempo) history.interrupt();
        originalTempo = value;
        updateStatus();
    }

    void reset(boolean connected) {
        this.connected = connected;
        clear();
    }

    void clear() {
        finishMessage();
        animatedSequence = -1;
        scrollTarget = null;
        history.clear();
        noMessages.set(true);
        select(null);
        if (shown) render();
    }

    void accept(Frame frame) {
        finishMessage();
        if (history.accept(frame)) {
            animatedSequence = frame.sequence();
            if (animations && following && frame.duration() > 0) messageProgress = 0;
            noMessages.set(history.isEmpty());
            if (shown) render();
        }
    }

    void pulse(double elapsed, boolean playing, double progress) {
        if (!animations || !following) return;
        if (progress > messageProgress) {
            messageProgress = progress;
            if (moving != null) moving.show(progress);
        }
        if (!shown || !playing || scrollTarget == null) return;
        Point2D current = new Point2D(horizontalOffset(), verticalOffset());
        double amount = -Math.expm1(-elapsed / .070);
        Point2D next = current.interpolate(scrollTarget, amount);
        if (next.distance(scrollTarget) < .35) {
            setOffsets(scrollTarget.getX(), scrollTarget.getY());
            scrollTarget = null;
        } else setOffsets(next.getX(), next.getY());
    }

    void finishMessage() {
        messageProgress = 1;
        if (moving != null) {
            moving.show(1);
            moving = null;
        }
    }

    private void updateStatus() {
        boolean hasMessages = !history.isEmpty();
        setTop(hasMessages ? header : null);
        setBottom(connected && originalTempo && hasMessages ? notice : null);
        scroll.setVisible(hasMessages);
        empty.setVisible(!hasMessages);
        empty.setText(!connected ? "Warte auf die Projekt-VM"
            : originalTempo ? "Wähle ein langsameres Tempo oder pausiere die Ausführung."
            : "Rufe in BlueJ eine Methode auf oder erzeuge ein Objekt.");
    }

    private void render() {
        double oldY = verticalOffset();
        double oldX = horizontalOffset();
        List<Message> previous = rendered;
        rendered = history.messages();
        Message animated = messageProgress == 1 ? null : rendered.reversed().stream()
            .filter(message -> message.sequence() == animatedSequence).findFirst().orElse(null);
        int animatedRow = animated == null ? -1 : rendered.indexOf(animated);
        moving = null;
        updateStatus();
        if (reviewed != null && !rendered.contains(reviewed)) select(null);

        List<Participant> participants = history.participants();
        Layout layout = SequenceHistory.layout(rendered);
        Map<Lane, Integer> lastSlots = new HashMap<>();
        for (Activation activation : layout.activations())
            lastSlots.merge(activation.lane(), activation.slot(), Math::max);
        columns.clear();
        births.clear();
        pinned.clear();
        headers.getChildren().clear();
        marks.getChildren().clear();
        bands.clear();

        Map<Lane, Participant> people = new HashMap<>();
        double nextColumn = LEFT;
        Line newLifeline = null;
        for (Participant participant : participants) {
            people.put(participant.lane(), participant);
            columns.put(participant.lane(), nextColumn);
            nextColumn += COLUMN + Math.max(0, lastSlots.getOrDefault(participant.lane(), 0) - 2) * 7;
        }
        double width = participants.isEmpty() ? 0 : nextColumn - COLUMN + 174;
        double height = rendered.isEmpty() ? 0 : rowY(rendered.size() - 1) + 48;
        chart.setPrefSize(width, height);
        chart.setMinSize(width, height);
        Set<Lane> appeared = new HashSet<>();
        Map<Lane, Double> ends = new HashMap<>();
        for (int i = 0; i < rendered.size(); i++) {
            Message message = rendered.get(i);
            if (message.isNotice()) {
                for (Lane lane : message.reclaimed()) ends.put(lane, rowY(i));
                continue;
            }
            appeared.add(message.from());
            if (appeared.add(message.to()) && message.type() == Type.CREATE) births.put(message.to(), rowY(i));
            Rectangle band = new Rectangle(8, rowY(i) - 36, width - 16, ROW - 2);
            band.setArcWidth(10);
            band.setArcHeight(10);
            marks.getChildren().add(band);
            bands.put(message.sequence(), band);
        }
        if (history.isTrimmed()) {
            Label earlier = new Label("Ältere Nachrichten ausgeblendet");
            earlier.getStyleClass().add("legend-detail");
            earlier.relocate(20, 6);
            marks.getChildren().add(earlier);
        }
        for (Participant participant : participants) {
            Lane lane = participant.lane();
            double x = columns.get(lane);
            Double birth = births.get(lane);
            Line lifeline = line(x, birth == null ? 0 : birth + 21, x, ends.getOrDefault(lane, height - 14), LINE, true);
            marks.getChildren().add(lifeline);
            if (animated != null && animated.type() == Type.CREATE && animated.to().equals(lane) && birth != null)
                newLifeline = lifeline;
            VBox pinnedHead = participantHead(participant);
            pinnedHead.relocate(x - 75, 8);
            pinned.put(lane, pinnedHead);
            headers.getChildren().add(pinnedHead);
        }

        List<Activation> layers = layout.activations().stream()
            .sorted(Comparator.comparingInt(Activation::slot)).toList();
        List<SequenceActivation> growing = new ArrayList<>();
        for (Activation activation : layers) {
            double x = offset(activation.lane(), activation.slot());
            Message call = rendered.get(activation.row());
            double start = rowY(activation.row()) + (call.from().equals(call.to()) ? 13 : 0);
            boolean open = activation.endRow() < 0;
            double end = open ? rowY(rendered.size() - 1) + ACTIVATION_TAIL : rowY(activation.endRow());
            double messageY = rowY(animatedRow);
            double previousEnd = animatedRow > 0 ? rowY(animatedRow - 1) + ACTIVATION_TAIL : messageY;
            SequenceActivation bar = new SequenceActivation(x, start, previousEnd, messageY, end, open);
            bar.setFill(SELECTED);
            bar.setStroke(CALL);
            marks.getChildren().add(bar);
            if (animatedRow >= 0 && (open || activation.endRow() >= animatedRow)) growing.add(bar);
            else bar.show(1, 1);
        }

        Set<Long> retained = new HashSet<>();
        for (int i = 0; i < rendered.size(); i++) {
            Message message = rendered.get(i);
            double y = rowY(i);
            if (message.type() == Type.GAP) {
                addGap(message.label(values), y, width);
                continue;
            }
            if (message.type() == Type.COLLECTED) {
                for (Lane lane : message.reclaimed()) addCollectionMark(people.get(lane), y, message.label(values));
                continue;
            }
            retained.add(message.sequence());
            Placement placement = layout.placements().get(i);
            double from = offset(message.from(), placement.fromSlot());
            double to = offset(message.to(), placement.toSlot());
            boolean self = message.from().equals(message.to());
            boolean birth = message.type() == Type.CREATE && Double.valueOf(y).equals(births.get(message.to()));
            Color color = messageColor(message.type());
            SequenceArrow arrow = arrow(from, to, y, self, birth, placement, message.type(), color);
            marks.getChildren().add(arrow);

            double labelEnd = birth ? to + (to > from ? -75 : 75) : to;
            double labelX = self ? Math.max(from, to) + 5 : Math.min(from, labelEnd) + 6;
            double labelWidth = self ? Math.min(155, width - labelX - 6) : Math.abs(labelEnd - from) - 12;
            if (labelWidth > 360) {
                if (labelEnd > from) labelX += labelWidth - 360;
                labelWidth = 360;
            }
            Button button = buttons.computeIfAbsent(message.sequence(), key -> messageButton(message));
            button.setText((message.type() == Type.THROW ? "! " : "") + message.label(values));
            String description = describe(message, people);
            button.setAccessibleText(description);
            button.getTooltip().setText(description);
            button.setTextFill(color);
            button.resizeRelocate(labelX, y - 33, labelWidth, 30);
            VBox head = null;
            if (birth) {
                head = participantHead(people.get(message.to()));
                head.relocate(columns.get(message.to()) - 75, y - 22);
                marks.getChildren().add(head);
            }
            if (message == animated) {
                moving = new MovingMessage(arrow, bands.get(message.sequence()), growing, newLifeline, head);
                moving.show(messageProgress);
            } else arrow.setProgress(1);
        }
        buttons.entrySet().removeIf(entry -> {
            if (retained.contains(entry.getKey())) return false;
            chart.getChildren().remove(entry.getValue());
            return true;
        });
        updateBands();
        scroll.layout();
        if (!previous.isEmpty() && !rendered.isEmpty()) {
            // Preserve the first visible message if old rows have been trimmed.
            int oldIndex = Math.min(previous.size() - 1, (int) (oldY / ROW));
            int newIndex = rendered.indexOf(previous.get(oldIndex));
            if (newIndex >= 0) oldY += (newIndex - oldIndex) * ROW;
        }
        // ScrollPane uses relative offsets, which would otherwise jump as the chart grows.
        setOffsets(oldX, oldY);
        if (following) followLast(false);
    }

    private static double rowY(int row) { return TOP + 36 + ROW * row; }

    private double offset(Lane lane, int slot) {
        return columns.get(lane) + (slot < 0 ? 0 : slot * 7);
    }

    private static SequenceArrow arrow(double from, double to, double y, boolean self, boolean birth,
                                       Placement placement, Type type, Color color) {
        boolean dashed = type != Type.CALL;
        double direction = to > from ? 1 : -1;
        double start = from + (placement.fromSlot() < 0 ? 0 : 5 * direction);
        double end = to - (birth ? 75 : placement.toSlot() < 0 ? 0 : 5) * direction;
        if (self) {
            double elbow = Math.max(from, to) + 49;
            return new SequenceArrow(List.of(new Point2D(from + 5, y), new Point2D(elbow, y),
                new Point2D(elbow, y + 13), new Point2D(to + 5, y + 13)), color, dashed);
        }
        return new SequenceArrow(List.of(new Point2D(start, y), new Point2D(end, y)), color, dashed);
    }

    private void addGap(String text, double y, double width) {
        Line rule = line(20, y - 8, width - 20, y - 8, LINE, true);
        Label label = new Label(text);
        label.getStyleClass().add("sequence-gap");
        label.relocate(28, y - 23);
        marks.getChildren().addAll(rule, label);
    }

    private void addCollectionMark(Participant participant, double y, String text) {
        double x = columns.get(participant.lane());
        Line down = line(x - 6, y - 6, x + 6, y + 6, LINE, false);
        Line up = line(x - 6, y + 6, x + 6, y - 6, LINE, false);
        down.setStrokeWidth(2);
        up.setStrokeWidth(2);
        Label label = new Label(text);
        label.getStyleClass().add("legend-detail");
        label.setAccessibleText(participant.name() + " durch die Garbage Collection freigegeben");
        label.relocate(x + 13, y - 11);
        marks.getChildren().addAll(down, up, label);
    }

    private static Line line(double x1, double y1, double x2, double y2, Color color, boolean dashed) {
        Line result = new Line(x1, y1, x2, y2);
        result.setStroke(color);
        if (dashed) result.getStrokeDashArray().setAll(5.0, 5.0);
        return result;
    }

    private static Color messageColor(Type type) {
        return switch (type) {
            case RETURN, RESULT -> RETURN;
            case CREATE -> CREATE;
            case THROW -> THROW;
            default -> CALL;
        };
    }

    static Canvas legendSample(Type type) {
        Canvas canvas = new Canvas(44, 23);
        var g = canvas.getGraphicsContext2D();
        g.setLineWidth(1.7);
        if (type == null) {
            g.setStroke(LINE);
            g.setLineDashes(3, 3);
            g.strokeLine(22, 1, 22, 22);
            g.setLineDashes();
            g.setFill(SELECTED);
            g.fillRect(17, 4, 10, 15);
            g.setStroke(CALL);
            g.strokeRect(17, 4, 10, 15);
        } else if (type == Type.COLLECTED) {
            g.setStroke(LINE);
            g.setLineDashes(3, 3);
            g.strokeLine(22, 1, 22, 15);
            g.setLineDashes();
            g.strokeLine(17, 10, 27, 20);
            g.strokeLine(17, 20, 27, 10);
        } else {
            Color color = messageColor(type);
            g.setStroke(color);
            if (type != Type.CALL) g.setLineDashes(5, 4);
            g.strokeLine(3, 11, 40, 11);
            g.setLineDashes();
            if (type == Type.CALL) {
                g.setFill(color);
                g.fillPolygon(new double[]{40, 32, 32}, new double[]{11, 6.5, 15.5}, 3);
            } else {
                g.strokePolyline(new double[]{32, 40, 32}, new double[]{7, 11, 15}, 3);
            }
        }
        return canvas;
    }

    private static VBox participantHead(Participant participant) {
        Label name = new Label(participant.name());
        name.getStyleClass().add("sequence-name");
        Label detail = new Label(participant.detail());
        detail.getStyleClass().add("sequence-type");
        VBox box = participant.detail().isEmpty() ? new VBox(name) : new VBox(name, detail);
        box.setAlignment(Pos.CENTER);
        box.setPrefSize(150, 44);
        box.getStyleClass().add("sequence-participant");
        box.setAccessibleText(participant.name() + " " + participant.detail());
        return box;
    }

    private String describe(Message message, Map<Lane, Participant> participants) {
        String description = switch (message.type()) {
            case CALL -> "Aufruf " + message.label(values);
            case CREATE -> "Objekterzeugung, beobachteter Konstruktor " + message.constructor(values);
            case RETURN -> "Rückkehr aus " + MethodNames.display(message.method())
                + (values && !message.transfer().isEmpty() ? ", Wert " + message.label(true) : "");
            case RESULT -> "Ergebnis des new-Ausdrucks";
            case THROW -> "Ausnahme " + message.label(values) + " in " + MethodNames.display(message.method());
            case GAP, COLLECTED -> message.label(values);
        };
        SourcePosition source = message.source();
        return description + "\n" + participants.get(message.from()).name() + " → "
            + participants.get(message.to()).name()
            + (source == null ? "" : "\n" + source.file() + ", Zeile " + source.line());
    }

    private Button messageButton(Message message) {
        Button button = new Button();
        button.setManaged(false);
        button.getStyleClass().add("sequence-message");
        Tooltip tip = new Tooltip();
        tip.setShowDelay(Duration.millis(400));
        tip.setWrapText(true);
        tip.setMaxWidth(420);
        button.setTooltip(tip);
        button.setOnAction(event -> {
            stopFollowing();
            select(message);
        });
        button.focusedProperty().addListener((obs, previous, focused) -> {
            if (focused && shown) {
                stopFollowing();
                ensureVisible(message, true, true);
            }
        });
        button.setOnKeyPressed(event -> {
            if (event.getCode() != KeyCode.UP && event.getCode() != KeyCode.DOWN) return;
            int increment = event.getCode() == KeyCode.UP ? -1 : 1;
            for (int i = rendered.indexOf(message) + increment; i >= 0 && i < rendered.size(); i += increment) {
                Message next = rendered.get(i);
                if (next.isNotice()) continue;
                buttons.get(next.sequence()).requestFocus();
                select(next);
                break;
            }
            event.consume();
        });
        chart.getChildren().add(button);
        return button;
    }

    private void stopFollowing() {
        if (!following) return;
        setFollowing(false);
        onReview.run();
    }

    private void select(Message message) {
        reviewed = message;
        reviewedSource.set(message == null ? null : message.source());
        updateBands();
    }

    private void updateBands() {
        long live = rendered.isEmpty() ? 0 : rendered.getLast().sequence();
        for (var entry : bands.entrySet()) {
            boolean chosen = reviewed != null && reviewed.sequence() == entry.getKey();
            Rectangle band = entry.getValue();
            band.setFill(chosen || (following && live == entry.getKey()) ? SELECTED : Color.TRANSPARENT);
            band.setStroke(chosen ? CALL : Color.TRANSPARENT);
        }
    }

    private void followLast(boolean immediate) {
        if (rendered.isEmpty()) return;
        Message latest = rendered.getLast();
        if (latest.type() != Type.COLLECTED) {
            ensureVisible(latest, false, immediate);
            return;
        }
        double x = horizontalOffset();
        double w = scroll.getViewportBounds().getWidth();
        double center = x + w / 2;
        double mark = latest.reclaimed().stream().map(columns::get)
            .min(Comparator.comparingDouble(col -> Math.abs(col - center))).orElse(center);
        double y = rowY(rendered.size() - 1);
        revealBounds(mark - 16, mark + 103, y - 18, y + 20, immediate);
    }

    private void ensureVisible(Message message, boolean focused, boolean immediate) {
        Button button = buttons.get(message.sequence());
        if (button == null) return;
        double w = scroll.getViewportBounds().getWidth();
        double left = Math.min(button.getLayoutX(), Math.min(columns.get(message.from()), columns.get(message.to()))) - 20;
        double right = Math.max(button.getLayoutX() + button.getWidth(),
            Math.max(columns.get(message.from()), columns.get(message.to()))) + 20;
        if (right - left > w) {
            left = button.getLayoutX() - 8;
            right = button.getLayoutX() + button.getWidth() + 8;
            if (!focused) {
                double target = columns.get(message.to());
                left = Math.min(left, target - 90);
                right = Math.max(right, target + 90);
            }
            if (right - left > w) {
                double center = button.getLayoutX() + button.getWidth() / 2;
                left = center - w / 2;
                right = center + w / 2;
            }
        }
        revealBounds(left, right, button.getLayoutY() - 8, button.getLayoutY() + ROW + 8, immediate);
    }

    private void revealBounds(double left, double right, double top, double bottom, boolean immediate) {
        double x = horizontalOffset(), y = verticalOffset();
        double w = scroll.getViewportBounds().getWidth(), h = scroll.getViewportBounds().getHeight();
        if (w <= 0 || h <= 0) return;
        if (left < x) x = left;
        if (right > x + w) x = right - w;
        if (top < y) y = top;
        if (bottom > y + h) y = bottom - h;
        if (immediate || !animations) {
            scrollTarget = null;
            setOffsets(x, y);
        } else {
            scrollTarget = new Point2D(Math.clamp(x, 0, horizontalRange()), Math.clamp(y, 0, verticalRange()));
        }
    }

    private double horizontalRange() { return Math.max(0, chart.getWidth() - scroll.getViewportBounds().getWidth()); }
    private double verticalRange() { return Math.max(0, chart.getHeight() - scroll.getViewportBounds().getHeight()); }
    private double horizontalOffset() { return scroll.getHvalue() * horizontalRange(); }
    private double verticalOffset() { return scroll.getVvalue() * verticalRange(); }

    private void setOffsets(double x, double y) {
        scroll.setHvalue(horizontalRange() == 0 ? 0 : Math.clamp(x / horizontalRange(), 0, 1));
        scroll.setVvalue(verticalRange() == 0 ? 0 : Math.clamp(y / verticalRange(), 0, 1));
        syncHeader();
    }

    private void syncHeader() {
        headers.setTranslateX(-horizontalOffset());
        double y = verticalOffset();
        pinned.forEach((lane, head) -> head.setVisible(!births.containsKey(lane) || births.get(lane) + 22 < y));
    }
}
