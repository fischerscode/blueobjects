package blueobjects.ui;

import blueobjects.protocol.MethodNames;
import blueobjects.protocol.Wire.*;
import blueobjects.ui.ConnectionRoute.Curve;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.MouseButton;
import javafx.scene.input.ZoomEvent;
import javafx.scene.control.Tooltip;
import javafx.util.Duration;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import java.util.*;

final class DiagramCanvas extends Canvas {
    private static final double W = 250, HEADER = 58, FIELD = 28, METHOD = 30, PAD = 9, GAP = 97;
    private static final double RETURN_PORT_GAP = 22;
    private static final Color INK = Color.web("#1D1D1F"), MUTED = Color.web("#6E6E73"),
        ACTIVE = Color.web("#007AFF"), ACTION = Color.web("#0066D6"), RETURN = Color.web("#237344"),
        EDGE = Color.web("#7D7D85"), BORDER = Color.web("#D9D9DF"), EXPRESSION = Color.web("#5742A0"),
        SURFACE = Color.web("#F5F5F7"), SELECTION = Color.web("#DCEEFF"),
        UNREACHABLE = Color.web("#EDEDF0"), UNREACHABLE_OUTLINE = Color.web("#85858B");
    private final Map<Long, Point2D> positions = new LinkedHashMap<>();
    private final Map<SideWire, Curve> wirePaths = new HashMap<>();
    private RouteSpacing routeSpacing;
    private List<Rectangle2D> routeObstacles;
    private Curve returnRoute;
    private boolean returnRouteComputed;
    private Map<Long, Node> nodes = new LinkedHashMap<>();
    private Frame frame;
    private Curve previousWire;
    private long birthObject;
    private Activity receivingActivity;
    private Set<Long> transferredParameters = Set.of();
    private final Tooltip unreachableHint = new Tooltip(
        "Ohne sichtbaren Pfad von der Objektbank oder einer aktiven Methode.");
    private boolean hintInstalled;
    private final Tooltip detailHint = new Tooltip();
    private boolean detailHintInstalled;
    private ValueFlowOverlay.Layout valueLayout;
    private Point2D resultAnchor;
    private Point2D parameterAnchor;
    private double mouseX = Double.NaN, mouseY = Double.NaN;
    private boolean showValues;
    private long hoveredId;
    private boolean showMethods = true;
    private double progress = 1, viewportWidth = 800, viewportHeight = 500;
    private double visualTime;
    private final DiagramCamera camera = new DiagramCamera();
    private boolean following = true;
    private boolean autoPaused;
    private Runnable manualNavigation = () -> {};
    private Point2D panPoint;
    private long dragging;
    private Point2D dragOffset;

    DiagramCanvas() {
        super(800, 500);
        setAccessibleText("Live-Objektdiagramm");
        unreachableHint.setShowDelay(Duration.millis(400));
        unreachableHint.setWrapText(true);
        unreachableHint.setMaxWidth(300);
        detailHint.setShowDelay(Duration.millis(260));
        detailHint.setWrapText(true);
        detailHint.setMaxWidth(360);
        setOnMouseMoved(event -> {
            mouseX = event.getX();
            mouseY = event.getY();
            if (showingParameterTransfer() && transferredParameters.size() > 1) draw();
            else updateHoverHint();
            setCursor(hoveredId == 0 ? Cursor.OPEN_HAND : Cursor.HAND);
        });
        setOnMouseExited(event -> {
            mouseX = Double.NaN;
            mouseY = Double.NaN;
            if (showingParameterTransfer() && transferredParameters.size() > 1) draw();
            else updateHoverHint();
        });
        setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY && event.getButton() != MouseButton.MIDDLE) return;
            Point2D world = camera.toWorld(event.getX(),event.getY());
            dragging = event.getButton() == MouseButton.PRIMARY ? headerAt(world.getX(),world.getY()) : 0;
            if (dragging != 0) dragOffset = world.subtract(positions.get(dragging));
            panPoint = new Point2D(event.getX(),event.getY());
            setCursor(Cursor.CLOSED_HAND);
            event.consume();
        });
        setOnMouseDragged(event -> {
            if (panPoint == null) return;
            Point2D pointer = new Point2D(event.getX(),event.getY());
            Point2D delta = pointer.subtract(panPoint);
            if (delta.magnitude() == 0) return;
            if (following) manualNavigation.run();
            if (dragging == 0) camera.pan(delta.getX(),delta.getY());
            else {
                Point2D location = camera.toWorld(pointer.getX(),pointer.getY()).subtract(dragOffset);
                positions.put(dragging,location);
                invalidateRoutes();
            }
            panPoint = pointer;
            draw();
            event.consume();
        });
        setOnMouseReleased(event -> { dragging = 0; panPoint = null; setCursor(Cursor.OPEN_HAND); });
        setOnScroll(event -> {
            if (event.getDeltaY() == 0) return;
            zoom(Math.exp(Math.max(-.55,Math.min(.55,event.getDeltaY()*.0032))),event.getX(),event.getY());
            event.consume();
        });
        addEventHandler(ZoomEvent.ZOOM,event -> {
            zoom(event.getZoomFactor(),event.getX(),event.getY());
            event.consume();
        });
    }

    void onManualNavigation(Runnable handler) { manualNavigation = handler; }

    void setFollowing(boolean value) {
        following = value;
        if (following && !autoPaused && !focusAction()) fitAll();
        if (!following) camera.stop();
    }

    void stopFollowingMotion() {
        autoPaused = true;
        if (following) camera.stop();
    }

    void resumeFollowingMotion() {
        autoPaused = false;
        if (following) focusAction();
    }

    int zoomPercent() { return (int)Math.round(camera.scale()*100); }

    void zoom(double factor) { zoom(factor,viewportWidth/2,viewportHeight/2); }

    private void zoom(double factor, double atX, double atY) {
        manualNavigation.run();
        camera.zoomAt(factor,atX,atY);
    }

    void fitAll() {
        Rectangle2D bounds = null;
        for (long id : nodes.keySet()) bounds = union(bounds,cardBounds(id));
        if (bounds == null) {
            camera.reset();
            return;
        }
        wireSpacing();
        for (Curve curve : wirePaths.values()) bounds = includeRoute(bounds,curve);
        camera.fit(bounds,viewportWidth,viewportHeight,1.1);
    }

    private boolean focusAction() {
        if (autoPaused || frame == null || frame.kind() == Kind.SNAPSHOT) return false;
        Rectangle2D bounds = union(cardBounds(frame.from()),cardBounds(frame.to()));
        bounds = union(bounds,cardBounds(frame.previousTarget()));
        bounds = union(bounds,cardBounds(frame.resultReference()));
        Binding origin = frame.origins().receiver();
        if (origin != null) bounds = union(bounds,cardBounds(origin.object()));
        for (long target : transferredParameters) bounds = union(bounds,cardBounds(target));
        for (ArgumentOrigin argument : frame.origins().arguments())
            bounds = union(bounds,cardBounds(argument.binding().object()));
        if (frame.kind() == Kind.EXIT) bounds = includeRoute(bounds,returnCurve());
        if (frame.kind() == Kind.ENTER && origin != null) bounds = includeRoute(bounds,bindingCurve(origin,frame.to()));
        if (showValues) {
            for (TransferValue value : frame.transfer().values())
                if (value.reference() != 0) bounds = union(bounds,cardBounds(value.reference()));
        }
        if (showMethods) for (Activity activity : frame.activities()) {
            if (activity.thread() != frame.thread()
                    || (activity.object() != frame.from() && activity.object() != frame.to())) continue;
            for (MethodReference reference : activity.references())
                bounds = union(bounds,cardBounds(reference.target()));
        }
        if (bounds == null) return false;
        camera.fit(bounds,viewportWidth,viewportHeight,1.28);
        return true;
    }

    private static Rectangle2D includeRoute(Rectangle2D bounds, Curve route) {
        if (route == null) return bounds;
        for (var segment : route.segments()) {
            for (int i=0; i<=8; i++) {
                Point2D point = segment.at(i/8d);
                bounds = union(bounds,new Rectangle2D(point.getX(),point.getY(),0,0));
            }
        }
        return bounds;
    }

    private static Rectangle2D union(Rectangle2D a, Rectangle2D b) {
        if (a == null) return b;
        if (b == null) return a;
        double x = Math.min(a.getMinX(),b.getMinX()), y = Math.min(a.getMinY(),b.getMinY());
        return new Rectangle2D(x,y,Math.max(a.getMaxX(),b.getMaxX())-x,Math.max(a.getMaxY(),b.getMaxY())-y);
    }

    void pulse(double seconds, boolean playing, double newProgress) {
        if (playing) visualTime += seconds;
        boolean moved = camera.advance(seconds);
        if (moved || newProgress != progress) {
            progress = newProgress;
            draw();
        }
    }

    private void setUnreachableHint(boolean show) {
        if (show == hintInstalled) return;
        hintInstalled = show;
        if (show) Tooltip.install(this, unreachableHint);
        else {
            unreachableHint.hide();
            Tooltip.uninstall(this, unreachableHint);
        }
    }

    private long headerAt(double x, double y) {
        for (Node n : nodes.values()) {
            Point2D p = positions.get(n.id());
            if (x >= p.getX() && x <= p.getX() + W && y >= p.getY() && y <= p.getY() + HEADER) return n.id();
        }
        return 0;
    }

    void setViewport(double w, double h) {
        viewportWidth = Math.max(1,w);
        viewportHeight = Math.max(1,h);
        setWidth(viewportWidth);
        setHeight(viewportHeight);
        if (following) focusAction();
        draw();
    }
    void reset() {
        frame = null; previousWire = null; birthObject = 0;
        invalidateRoutes();
        receivingActivity = null;
        transferredParameters = Set.of();
        hoveredId = 0; positions.clear(); nodes.clear(); dragging = 0; panPoint = null; camera.reset(); draw();
        refreshAccessible();
    }
    void setShowMethods(boolean show) {
        showMethods = show;
        invalidateRoutes();
        refreshAccessible();
        if (show && overlaps()) arrange();
        else { if (following) focusAction(); draw(); }
    }
    void setShowValues(boolean show) {
        showValues = show;
        if (following) focusAction();
        refreshAccessible();
        draw();
    }
    void setFrame(Frame f, double p) {
        boolean firstObjects = nodes.isEmpty() && !f.nodes().isEmpty();
        birthObject = f.kind() == Kind.CREATE && !nodes.containsKey(f.to()) ? f.to() : 0;
        previousWire = null;
        if (f.kind() == Kind.REWIRE && f.previousTarget() != 0) {
            Node oldSource = nodes.get(f.from()), oldTarget = nodes.get(f.previousTarget());
            int row = fieldRow(oldSource, f.field());
            if (row >= 0 && oldTarget != null) previousWire = reference(oldSource, row, oldTarget);
        }
        frame = f; progress = p;
        Map<Long, Node> updated = new LinkedHashMap<>();
        for (Node node : f.nodes()) updated.put(node.id(), node);
        nodes = updated;
        invalidateRoutes();
        receivingActivity = f.kind() == Kind.ENTER || f.kind() == Kind.CREATE
            ? f.activities().stream().filter(a -> a.running() && a.thread()==f.thread() && a.object()==f.to()
                && a.method().equals(f.method())).findFirst().orElse(null)
            : null;
        transferredParameters = receivingActivity == null ? Set.of()
            : new LinkedHashSet<>(receivingActivity.references().stream().filter(MethodReference::parameter)
                .map(MethodReference::target).toList());
        positions.keySet().retainAll(nodes.keySet());
        if (!nodes.containsKey(dragging)) dragging = 0;
        for (Node node : graphOrder()) positions.computeIfAbsent(node.id(), id -> allocate(node));
        if (following && !autoPaused && !focusAction() && firstObjects) fitAll();
        refreshAccessible();
        draw();
    }
    void setProgress(double value) { progress = value; draw(); }

    private void refreshAccessible() {
        String summary = "Objektdiagramm: " + String.join(", ", nodes.values().stream()
            .map(n -> n.name() + " : " + simpleType(n.type())
                + (n.onBench() ? " (Objektbank)" : "")
                + (constructing(n) ? " (wird initialisiert)" : n.visiblyReachable() ? "" : " (ohne sichtbare Wurzel)")).toList());
        if (frame != null && nodes.containsKey(frame.resultReference()))
            summary += ". " + resultHint();
        if (frame != null && frame.origins().receiver() != null)
            summary += ". Empfänger gelesen aus " + bindingName(frame.origins().receiver());
        if (showValues && frame != null && !frame.transfer().isEmpty()) {
            List<String> values = new ArrayList<>();
            for (TransferValue value : frame.transfer().values()) {
                String label = value.parameter().isEmpty() ? "Rückgabe" : value.parameter();
                values.add(label + (value.reference() != 0 ? " als Referenz" : " = " + value.text()));
            }
            summary += ". " + String.join(", ", values);
        }
        if (showMethods && frame != null) {
            Set<String> details = new LinkedHashSet<>();
            for (Activity activity : frame.activities()) {
                for (String reference : referenceDetails(activity)) {
                    Node owner = nodes.get(activity.object());
                    details.add((owner == null ? "" : owner.name() + ".") + MethodNames.display(activity.method())
                        + (activity.running() ? "" : " (wartet)") + " · " + reference);
                }
            }
            if (!details.isEmpty()) summary += ". " + String.join(", ", details);
        }
        setAccessibleText(summary);
    }

    private void updateHoverHint() {
        Point2D world = camera.toWorld(mouseX,mouseY);
        String details = valueLayout != null && valueLayout.badge() != null && valueLayout.badge().contains(mouseX,mouseY)
            ? valueLayout.details() : referenceHint(world);
        if (!details.equals(detailHint.getText())) detailHint.setText(details);
        boolean hasDetails = !details.isEmpty();
        if (hasDetails != detailHintInstalled) {
            detailHintInstalled = hasDetails;
            if (detailHintInstalled) Tooltip.install(this,detailHint);
            else { detailHint.hide(); Tooltip.uninstall(this,detailHint); }
        }
        hoveredId = headerAt(world.getX(),world.getY());
        Node hovered = nodes.get(hoveredId);
        setUnreachableHint(details.isEmpty() && hovered != null && !hovered.visiblyReachable());
    }

    private String resultHint() {
        Node target = nodes.get(frame.resultReference());
        if (target == null) return "";
        return (frame.kind() == Kind.NEW_RESULT ? "Ergebnis des new-Ausdrucks" : "Rückgabewert") + " → " + target.name();
    }

    private String referenceHint(Point2D pointer) {
        if (frame == null || !Double.isFinite(pointer.getX())) return "";
        if (resultAnchor != null && pointer.distance(resultAnchor) <= 11) return resultHint();
        if (parameterAnchor != null && pointer.distance(parameterAnchor) <= 10)
            return String.join("\n", transferredParameters.stream().map(this::parameterHint).toList());
        Binding receiver = frame.origins().receiver();
        if (receiver != null) {
            Point2D start = bindingAnchor(receiver,frame.to());
            if (start != null && pointer.distance(start) <= 10) return "Empfänger über " + bindingName(receiver);
        }
        if (showingParameterTransfer() && transferredParameters.size() > 1) {
            long target = transferTargetAt(pointer);
            if (target != 0) return parameterHint(target);
        }
        for (Node n : nodes.values()) {
            Point2D p = positions.get(n.id());
            if (n.onBench() && pointer.distance(benchAnchor(p)) <= 11) return "Objektbank → " + n.name();
            if (showReceiverReference(n) && pointer.distance(thisAnchor(p)) <= 11)
                return (constructing(n) ? "Konstruktor · this → " : "Empfänger · this → ") + n.name();
        }
        return methodHint(pointer);
    }

    private String bindingName(Binding binding) {
        Node owner = nodes.get(binding.object());
        if (binding.kind() == BindingKind.FIELD) {
            int row = fieldRow(owner,binding.slot());
            if (row >= 0) return owner.name() + "." + owner.fields().get(row).name();
        }
        return binding.slot();
    }

    private String parameterHint(long target) {
        Node node = nodes.get(target);
        if (node == null || receivingActivity == null) return "";
        List<String> labels = new ArrayList<>();
        for (MethodReference reference : receivingActivity.references()) {
            if (reference.parameter() && reference.target() == target)
                labels.add("Parameter " + reference.name() + " → " + node.name());
        }
        for (ArgumentOrigin argument : frame.origins().arguments()) {
            if (argument.target() == target && bindingAnchor(argument.binding(),target) != null)
                labels.add(argument.parameter() + " aus " + bindingName(argument.binding()));
        }
        return String.join("\n",labels);
    }

    private String methodHint(Point2D pointer) {
        if (!showMethods || frame == null) return "";
        Set<String> lines = new LinkedHashSet<>();
        for (Activity activity : frame.activities()) {
            Point2D point = methodPoint(activity.object(), activity.method());
            Rectangle2D bounds = cardBounds(activity.object());
            if (activity.object() == 0) {
                Point2D anchor = detachedMethodAnchor(activity);
                if (anchor != null && pointer.distance(anchor) <= 10) {
                    lines.add(MethodNames.display(activity.method()));
                    lines.addAll(referenceDetails(activity));
                }
                continue;
            }
            if (point != null && bounds != null && bounds.contains(pointer)
                    && Math.abs(pointer.getY() - point.getY()) < METHOD / 2) {
                lines.addAll(referenceDetails(activity));
            }
        }
        return String.join("\n", lines);
    }

    private List<String> referenceDetails(Activity activity) {
        List<String> details = new ArrayList<>();
        for (MethodReference reference : activity.references()) {
            Node target = nodes.get(reference.target());
            if (target != null) details.add((reference.parameter() ? "Parameter " : "Lokale Variable ")
                + reference.name() + " → " + target.name());
        }
        return details;
    }

    void arrange() {
        invalidateRoutes();
        hoveredId = 0; setUnreachableHint(false); positions.clear();
        for (Node node : graphOrder()) positions.put(node.id(), allocate(node));
        fitAll(); draw();
    }

    private List<Node> graphOrder() {
        Set<Long> incoming = new HashSet<>(), visited = new HashSet<>();
        Set<Long> queued = new HashSet<>();
        for (Node n : nodes.values()) for (Field f : n.fields())
            if (f.target() != n.id()) incoming.add(f.target());
        Queue<Node> pending = new ArrayDeque<>();
        nodes.values().stream().filter(n -> !incoming.contains(n.id()))
            .sorted(Comparator.comparingLong(Node::id)).forEach(n -> { pending.add(n); queued.add(n.id()); });
        List<Node> order = new ArrayList<>();
        while (order.size() < nodes.size()) {
            if (pending.isEmpty()) {
                Node next = nodes.values().stream().filter(n -> !visited.contains(n.id()))
                    .min(Comparator.comparingLong(Node::id)).orElseThrow();
                pending.add(next); queued.add(next.id());
            }
            Node node = pending.remove();
            if (!visited.add(node.id())) continue;
            order.add(node);
            for (Field f : node.fields()) {
                Node target = nodes.get(f.target());
                if (target != null && queued.add(target.id())) pending.add(target);
            }
        }
        return order;
    }

    private boolean overlaps() {
        List<Node> values = new ArrayList<>(nodes.values());
        for (int i = 0; i < values.size(); i++) {
            Node a = values.get(i); Point2D p = positions.get(a.id());
            for (int j = i+1; j < values.size(); j++) {
                Node b = values.get(j); Point2D q = positions.get(b.id());
                if (p.getX() < q.getX()+W && p.getX()+W > q.getX()
                    && p.getY() < q.getY()+height(b) && p.getY()+height(a) > q.getY()) return true;
            }
        }
        return false;
    }

    private Point2D allocate(Node node) {
        int columns = Math.max((int) Math.ceil(Math.sqrt(nodes.size())),
            Math.max(1, (int) ((Math.max(700, viewportWidth) - 35) / (W + GAP))));
        double rowHeight = Math.max(170, nodes.values().stream().mapToDouble(this::layoutHeight).max().orElse(150) + 55);
        for (int slot = 0; slot < 1200; slot++) {
            int row = slot / columns;
            int col = row % 2 == 0 ? slot % columns : columns - 1 - slot % columns;
            Point2D candidate = new Point2D(40 + col * (W + GAP), 35 + row * rowHeight);
            boolean occupied = false;
            for (var e : positions.entrySet()) {
                Point2D p = e.getValue();
                Node n = nodes.get(e.getKey());
                double height = n != null ? layoutHeight(n) : 220;
                if (candidate.getX() < p.getX() + W + 30 && candidate.getX() + W + 30 > p.getX()
                    && candidate.getY() < p.getY() + height + 35
                    && candidate.getY() + layoutHeight(node) + 35 > p.getY()) {
                    occupied = true; break;
                }
            }
            if (!occupied) return candidate;
        }
        return new Point2D(40, getHeight() + 45);
    }

    private List<String> methods(Node n) {
        return MethodRows.visible(n, frame);
    }

    private boolean constructing(Node node) {
        if (frame == null) return false;
        if (frame.kind() == Kind.CONSTRUCTOR_EXIT && frame.from() == node.id()) return true;
        return frame.activities().stream().anyMatch(a ->
            a.object() == node.id() && MethodNames.isConstructor(a.method()));
    }

    private boolean showReceiverReference(Node node) {
        if (constructing(node)) return true;
        if (node.onBench()) return false;
        if (frame.activities().stream().noneMatch(a -> a.object() == node.id())) return false;
        for (Node owner : nodes.values()) {
            if (owner.id() == node.id() || !owner.visiblyReachable()) continue;
            for (Field field : owner.fields()) if (field.target() == node.id()) return false;
        }
        return true;
    }

    private boolean birthAnimating() {
        return birthObject != 0 && frame != null && frame.kind() == Kind.CREATE && progress < 1
            && nodes.containsKey(birthObject);
    }

    private boolean hasCreator() {
        return birthAnimating() && frame.from() != birthObject && nodes.containsKey(frame.from());
    }

    private double birthReveal() {
        if (!birthAnimating()) return 1;
        double start = hasCreator() ? .38 : .08;
        return smooth(Math.max(0, Math.min(1, (progress-start)/(.85-start))));
    }

    private double methodsStart(Node n) { return HEADER + n.fields().size() * FIELD + PAD; }
    private double height(Node n) {
        return methodsStart(n) + (showMethods ? methods(n).size() * METHOD : 0) + PAD;
    }
    private double layoutHeight(Node n) {
        return showMethods ? methodsStart(n) + Math.max(n.methods().size() + 1, methods(n).size()) * METHOD + PAD : height(n);
    }
    private Curve reference(Node from, int row, Node target) {
        return sideCurve(fieldWire(from.id(),row,target.id()));
    }

    private record SideWire(long source, long target, double row, double headerOffset) {}

    private static SideWire fieldWire(long source, int row, long target) {
        return new SideWire(source,target,HEADER+(row+.5)*FIELD,HEADER/2);
    }

    private SideWire methodWire(long source, Point2D row, long target) {
        return new SideWire(source,target,row.getY()-positions.get(source).getY(),HEADER*.72);
    }

    private Curve sideCurve(SideWire wire) {
        RouteSpacing spacing = wireSpacing();
        return wirePaths.computeIfAbsent(wire,key -> routeSideWire(key,spacing));
    }

    private RouteSpacing wireSpacing() {
        if (routeSpacing != null) return routeSpacing;
        routeSpacing = new RouteSpacing();
        for (long id : nodes.keySet().stream().sorted().toList()) {
            List<Field> fields = nodes.get(id).fields();
            for (int i=0; i<fields.size(); i++) {
                long target = fields.get(i).target();
                if (nodes.containsKey(target)) reserve(fieldWire(id,i,target));
            }
        }
        if (showMethods) {
            Set<SideWire> methods = new TreeSet<>(Comparator.comparingLong(SideWire::source)
                .thenComparingDouble(SideWire::row).thenComparingLong(SideWire::target));
            for (Activity activity : frame.activities()) {
                Point2D row = methodPoint(activity.object(),activity.method());
                if (row == null) continue;
                for (MethodReference reference : activity.references())
                    if (nodes.containsKey(reference.target())) methods.add(methodWire(activity.object(),row,reference.target()));
            }
            methods.forEach(this::reserve);
        }
        return routeSpacing;
    }

    private void reserve(SideWire wire) {
        Curve route = routeSideWire(wire,routeSpacing);
        wirePaths.put(wire,route);
        routeSpacing.reserve(route);
    }

    private Curve routeSideWire(SideWire wire, RouteSpacing spacing) {
        Point2D p = positions.get(wire.source()), q = positions.get(wire.target());
        double sy = p.getY()+wire.row(), ty = q.getY()+wire.headerOffset();
        Rectangle2D source = cardBounds(wire.source()), target = cardBounds(wire.target());
        List<Rectangle2D> obstacles = new ArrayList<>();
        for (Rectangle2D card : cards()) {
            if (card.equals(source) || card.equals(target)) continue;
            obstacles.add(new Rectangle2D(card.getMinX()-6,card.getMinY()-6,card.getWidth()+12,card.getHeight()+12));
        }
        obstacles.add(ConnectionRoute.inset(source));
        if (wire.source()!=wire.target()) obstacles.add(ConnectionRoute.inset(target));
        var choice = spacing.new Choice();
        boolean right = q.getX() >= p.getX();
        boolean facing = Math.abs(q.getX()-p.getX()) >= W+12;
        Curve preferred = sideBend(p,q,sy,ty,facing ? right : true, facing ? !right : true,0);
        choice.offer(preferred,0,obstacles);
        if (choice.best() != null && spacing.cost(preferred) < 1) return preferred;
        for (double offset : new double[]{0,-12,12,-24,24}) {
            double header = wire.headerOffset()+offset;
            if (header < 9 || header > HEADER-9) continue;
            double end = q.getY()+header, adjustment = Math.abs(offset)*.8;
            if (facing) {
                Curve direct = sideBend(p,q,sy,end,right,!right,0);
                choice.offer(direct,adjustment,obstacles);
                if (Math.abs(offset) <= 12) ConnectionRoute.offerHorizontalLanes(choice,direct,adjustment,obstacles);
            } else {
                for (double bend : new double[]{0,26,52,78}) {
                    choice.offer(sideBend(p,q,sy,end,true,true,bend),adjustment,obstacles);
                    choice.offer(sideBend(p,q,sy,end,false,false,bend),adjustment+10,obstacles);
                }
            }
        }
        return choice.best() == null ? preferred : choice.best();
    }

    private static Curve sideBend(Point2D p, Point2D q, double sy, double ty, boolean sourceRight,
                                  boolean targetRight, double extraBend) {
        double sx = p.getX()+(sourceRight ? W : 0), tx = q.getX()+(targetRight ? W : 0);
        double gap = Math.abs(tx-sx);
        double bend = sourceRight == targetRight ? 72+extraBend : Math.min(gap*.75,Math.max(52,gap*.45));
        return new Curve(new Point2D(sx,sy),new Point2D(sx+(sourceRight ? bend : -bend),sy),
            new Point2D(tx+(targetRight ? bend : -bend),ty),new Point2D(tx,ty));
    }

    private void invalidateRoutes() {
        wirePaths.clear();
        routeSpacing = null;
        routeObstacles = null;
        returnRoute = null;
        returnRouteComputed = false;
    }

    private List<Rectangle2D> cards() {
        if (routeObstacles == null) routeObstacles = nodes.keySet().stream().map(this::cardBounds).toList();
        return routeObstacles;
    }

    private void drawMethodReferences(GraphicsContext g, double reveal) {
        if (!showMethods) return;
        Set<Curve> drawn = new HashSet<>();
        for (Activity activity : frame.activities()) {
            if (activity.object() == 0) {
                drawDetachedReferences(g, activity);
                continue;
            }
            Point2D row = methodPoint(activity.object(), activity.method());
            if (row == null || (activity.object() == birthObject && reveal < .45)) continue;
            Color color = activity.running() ? ACTION : MUTED;
            Map<Long, List<MethodReference>> byTarget = new LinkedHashMap<>();
            for (MethodReference reference : activity.references()) {
                long id = reference.target();
                if (!nodes.containsKey(id) || (id == birthObject && reveal < .45)) continue;
                if (parameterInTransit(activity, reference)) continue;
                byTarget.computeIfAbsent(id,key -> new ArrayList<>()).add(reference);
            }
            for (var entry : byTarget.entrySet()) {
                long id = entry.getKey();
                Curve curve = sideCurve(methodWire(activity.object(),row,id));
                if (!drawn.add(curve)) continue;
                boolean written = frame.kind() == Kind.LOCAL_WRITE && activity.thread() == frame.thread()
                    && activity.running() && activity.method().equals(frame.method())
                    && entry.getValue().stream().anyMatch(reference -> reference.name().equals(frame.field()));
                paintCurve(g, curve, color, written ? 2 : activity.running() ? 1.5 : 1.15, true);
                drawMethodPorts(g, curve, color, Math.min(3,entry.getValue().size()));
                arrow(g, curve, color);
            }
        }
    }

    private static void drawMethodPorts(GraphicsContext g, Curve curve, Color color, int count) {
        Point2D start = curve.a(), joint = curve.at(.055);
        double x = start.getX() + Math.copySign(3,joint.getX()-start.getX());
        g.setStroke(color); g.setLineWidth(1.3);
        g.setFill(Color.WHITE);
        for (int i=0; i<count; i++) {
            double y = start.getY() + (i-(count-1)/2d)*7;
            if (count > 1) g.strokeLine(x, y, joint.getX(), joint.getY());
            g.fillOval(x-3, y-3, 6, 6);
            g.strokeOval(x-3, y-3, 6, 6);
        }
    }

    private Point2D detachedMethodAnchor(Activity activity) {
        for (MethodReference reference : activity.references()) {
            Point2D position = positions.get(reference.target());
            if (position != null) return ConnectionRoute.outsideCards(
                position.add(24 + Math.floorMod(activity.method().hashCode(),5)*25,-24),cards());
        }
        return null;
    }

    private void drawDetachedReferences(GraphicsContext g, Activity activity) {
        Point2D anchor = detachedMethodAnchor(activity);
        if (anchor == null) return;
        Set<Long> drawn = new HashSet<>();
        Color color = activity.running() ? ACTION : MUTED;
        for (MethodReference reference : activity.references()) {
            long id = reference.target();
            Rectangle2D target = cardBounds(id);
            if (target == null || parameterInTransit(activity, reference) || !drawn.add(id)) continue;
            drawFloatingReference(g,anchor,target,color);
        }
        if (!drawn.isEmpty()) {
            double x = anchor.getX(), y = anchor.getY();
            g.setFill(Color.WHITE);
            g.setStroke(color);
            g.fillRoundRect(x-7,y-5,14,10,3,3);
            g.strokeRoundRect(x-7,y-5,14,10,3,3);
            g.strokeLine(x-3,y,x+3,y);
        }
    }

    private boolean parameterInTransit(Activity activity, MethodReference reference) {
        return reference.parameter() && progress < .70 && activity == receivingActivity;
    }

    private boolean isCall() {
        return frame != null && (frame.kind() == Kind.ENTER || frame.kind() == Kind.EXIT);
    }

    private static int fieldRow(Node node, String key) {
        if (node == null) return -1;
        for (int i=0; i<node.fields().size(); i++)
            if (node.fields().get(i).key().equals(key)) return i;
        return -1;
    }

    private boolean isRewiring() {
        return frame != null && frame.kind() == Kind.REWIRE && progress < 1;
    }

    private boolean wasRewired(Node node, Field field) {
        return frame.kind() == Kind.REWIRE && node.id() == frame.from() && field.key().equals(frame.field());
    }

    private record RewireVisual(Curve curve, double length, boolean retracting) {
        Color color() { return retracting ? Color.web("#805500") : ACTION; }
    }

    private RewireVisual rewireVisual() {
        if (!isRewiring()) return null;
        Node source = nodes.get(frame.from());
        int row = fieldRow(source, frame.field());
        if (row < 0) return null;
        boolean hasOld = frame.previousTarget() != 0, hasNew = frame.to() != 0;
        double split = hasOld && hasNew ? .47 : hasOld ? 1 : 0;
        boolean retract = hasOld && progress < split;
        if (retract) {
            Node target = nodes.get(frame.previousTarget());
            Curve old = previousWire != null ? previousWire : target != null ? reference(source,row,target) : null;
            return old == null ? null : new RewireVisual(old, 1-smooth(progress/split), true);
        }
        if (hasNew) {
            Node target = nodes.get(frame.to());
            double t = Math.max(0, (progress-split)/(1-split));
            return target == null ? null : new RewireVisual(reference(source,row,target), smooth(t), false);
        }
        return null;
    }

    private Point2D methodPoint(long id, String method) {
        Node node = nodes.get(id); Point2D p = positions.get(id);
        if (node == null || p == null) return null;
        if (!showMethods) return p.add(W-17, HEADER/2);
        int index = methods(node).indexOf(method);
        return index < 0 ? p.add(W-17, HEADER/2)
            : p.add(W-19, methodsStart(node) + (index+.5)*METHOD);
    }

    private Curve bindingCurve(Binding binding, long targetId) {
        Node target = nodes.get(targetId);
        if (target == null) return null;
        if (binding.kind() == BindingKind.FIELD) {
            Node source = nodes.get(binding.object());
            int row = fieldRow(source,binding.slot());
            return row < 0 || source.fields().get(row).target() != targetId ? null : reference(source,row,target);
        }
        if (binding.kind() != BindingKind.VARIABLE || !showMethods) return null;
        for (Activity caller : frame.activities()) {
            if (caller == receivingActivity || caller.thread()!=frame.thread() || caller.object()!=binding.object()
                    || !caller.method().equals(frame.caller())) continue;
            if (caller.references().stream().noneMatch(r -> r.name().equals(binding.slot()) && r.target()==targetId))
                return null;
            if (caller.object() == 0) {
                Point2D start = detachedMethodAnchor(caller);
                if (start == null) return null;
                return ConnectionRoute.toCard(start,cardBounds(targetId),cards(),wireSpacing());
            }
            Point2D row = methodPoint(caller.object(),caller.method());
            return row == null ? null : sideCurve(methodWire(caller.object(),row,targetId));
        }
        return null;
    }

    private Point2D bindingAnchor(Binding binding, long target) {
        if (binding.kind() == BindingKind.THIS) {
            Point2D position = positions.get(target);
            return binding.object() == target && position != null ? thisAnchor(position) : null;
        }
        Curve curve = bindingCurve(binding,target);
        return curve == null ? null : curve.a();
    }

    private Curve directCurve() {
        Point2D p = positions.get(frame.from()), q = positions.get(frame.to());
        if (p == null || q == null || frame.from() == frame.to()) return null;
        Point2D a = p.add(W/2, 0), d = q.add(W/2,0);
        double y = Math.min(a.getY(), d.getY()) - 35;
        return new Curve(a, new Point2D(a.getX(),y), new Point2D(d.getX(),y), d);
    }

    private Curve returnCurve() {
        if (returnRouteComputed) return returnRoute;
        returnRouteComputed = true;
        if (frame.from() == frame.to()) return null;
        Rectangle2D from = cardBounds(frame.from()), to = cardBounds(frame.to());
        if (from == null || to == null) return null;
        List<Rectangle2D> leadObstacles = cards().stream()
            .map(card -> card.equals(from) || card.equals(to) ? ConnectionRoute.inset(card) : card).toList();
        var choice = wireSpacing().new Choice();
        for (double offset : new double[]{0,18,36,54,72,90,108,126}) {
            double gap = RETURN_PORT_GAP+offset;
            double space = 2*gap+12;
            if (from.getMaxX()+space <= to.getMinX())
                offerReturn(choice,from,to,true,false,gap,offset*2,leadObstacles);
            else if (to.getMaxX()+space <= from.getMinX())
                offerReturn(choice,from,to,false,true,gap,offset*2,leadObstacles);
            offerReturn(choice,from,to,false,false,gap,18+offset*1.5,leadObstacles);
            offerReturn(choice,from,to,true,true,gap,18+offset*1.5,leadObstacles);
        }
        returnRoute = choice.best();
        return returnRoute;
    }

    private void offerReturn(RouteSpacing.Choice choice, Rectangle2D from, Rectangle2D to,
                             boolean fromRight, boolean toRight, double gap, double penalty,
                             List<Rectangle2D> leadObstacles) {
        Point2D start = new Point2D(fromRight ? from.getMaxX()+gap : from.getMinX()-gap,
            methodPoint(frame.from(),frame.method()).getY());
        Point2D end = new Point2D(toRight ? to.getMaxX()+gap : to.getMinX()-gap,
            methodPoint(frame.to(),frame.caller()).getY());
        // The horizontal leads must be clear as well as the animated middle section.
        if (ConnectionRoute.clears(returnRowEdge(from,start),start,leadObstacles)
                && ConnectionRoute.clears(end,returnRowEdge(to,end),leadObstacles)) {
            // Side corridors also need room next to the marker for its value badge.
            double badgeOffset = fromRight == toRight ? (fromRight ? 25 : -25) : 0;
            choice.offer(ConnectionRoute.between(start,end,cards()),penalty,cards(),badgeOffset);
        }
    }

    private void drawReturnLeads(GraphicsContext g, Curve path) {
        Point2D start = path.a(), end = path.d();
        Point2D sender = returnRowEdge(cardBounds(frame.from()),start);
        Point2D recipient = returnRowEdge(cardBounds(frame.to()),end);
        g.setStroke(EDGE); g.setLineWidth(1.7); g.setLineDashes(6,5);
        g.strokeLine(sender.getX(),sender.getY(),start.getX(),start.getY());
        g.strokeLine(end.getX(),end.getY(),recipient.getX(),recipient.getY());
        g.setLineDashes();
        drawOpenArrowTip(g,end,recipient);
    }

    private static Point2D returnRowEdge(Rectangle2D card, Point2D port) {
        return new Point2D(port.getX() < card.getMinX() ? card.getMinX() : card.getMaxX(),port.getY());
    }

    private ValueFlowOverlay.BadgeSide returnBadgeSide(Curve route) {
        Rectangle2D from = cardBounds(frame.from()), to = cardBounds(frame.to());
        if (route.a().getX() < from.getMinX() && route.d().getX() < to.getMinX()) return ValueFlowOverlay.BadgeSide.LEFT;
        if (route.a().getX() > from.getMaxX() && route.d().getX() > to.getMaxX()) return ValueFlowOverlay.BadgeSide.RIGHT;
        return ValueFlowOverlay.BadgeSide.ABOVE;
    }

    private Curve creationCurve() {
        if (!hasCreator()) return null;
        Point2D from = positions.get(frame.from()), to = positions.get(birthObject);
        if (from == null || to == null) return null;
        Point2D method = methodPoint(frame.from(), frame.caller());
        boolean right = to.getX() >= from.getX();
        Point2D a = new Point2D(from.getX() + (right ? W : 0),
            method == null ? from.getY() + HEADER/2 : method.getY());
        Point2D d = to.add(W/2, HEADER/2);
        double bend = Math.max(60, Math.abs(d.getX()-a.getX())*.45);
        return new Curve(a, a.add(right ? bend : -bend,0), d.add(right ? -bend : bend,-35),d);
    }

    private void drawBirthCard(GraphicsContext g, Node node, double reveal) {
        if (reveal <= 0) return;
        Point2D center = positions.get(node.id()).add(W/2, HEADER/2);
        double scale = .24 + .76*reveal;
        g.save();
        g.translate(center.getX(), center.getY());
        g.scale(scale,scale);
        g.translate(-center.getX(), -center.getY());
        g.setGlobalAlpha(.25 + .75*reveal);
        card(g,node);
        g.restore();
    }

    private void drawBirthMarker(GraphicsContext g, double reveal) {
        if (!birthAnimating()) return;
        Point2D center = positions.get(birthObject).add(W/2, HEADER/2);
        if (reveal < .65) {
            g.save();
            g.setGlobalAlpha(1-reveal/.65);
            double radius=14+6*Math.sin(Math.PI*Math.min(1,progress/.55));
            g.setFill(Color.WHITE);
            g.fillOval(center.getX()-radius,center.getY()-radius,radius*2,radius*2);
            g.setStroke(ACTION); g.setLineWidth(2.2);
            g.strokeOval(center.getX()-radius,center.getY()-radius,radius*2,radius*2);
            plus(g,center.getX(),center.getY(),7,ACTION);
            g.restore();
        }

    }

    private Point2D callPosition(Curve path, double t) {
        if (path != null) return path.at(t);
        if (frame.from() == frame.to() && frame.from() != 0) {
            boolean returning = frame.kind() == Kind.EXIT;
            Point2D from = methodPoint(frame.from(), returning ? frame.method() : frame.caller());
            Point2D to = methodPoint(frame.to(), returning ? frame.caller() : frame.method());
            if (from != null && to != null) return from.multiply(1-t).add(to.multiply(t));
        }
        Point2D source = positions.get(frame.from());
        Point2D destination = positions.get(frame.to());
        // When the other side is outside the graph, cross the top edge of the card.
        if (source == null && destination != null) return destination.add(W/2,-52*(1-t));
        if (destination == null && source != null) return source.add(W/2,-52*t);
        if (destination != null && frame.kind() == Kind.EXIT)
            return ConnectionRoute.outsideCards(destination.add(W/2,-20),cards());
        return null;
    }

    private Rectangle2D cardBounds(long id) {
        Node node=nodes.get(id);
        Point2D p=positions.get(id);
        return node == null || p == null ? null : new Rectangle2D(p.getX(),p.getY(),W,height(node));
    }

    private Point2D transferPoint(Curve path, Curve creation) {
        if (frame.kind() == Kind.CREATE) {
            double t = smooth(Math.min(1,progress/.45));
            if (creation != null) return creation.at(t);
            Point2D position = positions.get(frame.to());
            return position == null ? null : position.add(W/2,-25 * (1-t));
        }
        return callPosition(path,smooth(Math.min(1,progress/.70)));
    }

    private ValueFlowOverlay.Layout layoutValues(Point2D worldPoint, Curve returnPath) {
        if (!showValues || frame == null || frame.transfer().isEmpty() || progress >= 1) return null;
        Point2D screen = worldPoint != null ? camera.toScreen(worldPoint)
            : new Point2D(getWidth()/2-45+90*smooth(progress),72);
        ValueFlowOverlay.BadgeSide side = returnPath == null ? ValueFlowOverlay.BadgeSide.ABOVE : returnBadgeSide(returnPath);
        return ValueFlowOverlay.layout(frame.transfer(),screen,getWidth(),getHeight(),progress,side);
    }

    private static Point2D benchAnchor(Point2D position) { return position.add(-28, 17); }
    private static Point2D thisAnchor(Point2D position) { return position.add(-28, 40); }

    private void drawReferenceContext(GraphicsContext g, Point2D moving, double reveal) {
        for (Node node : nodes.values()) {
            Point2D p = positions.get(node.id());
            if (node.onBench()) {
                drawBenchReference(g,benchAnchor(p),p.add(0,17));
            }
            if (showReceiverReference(node) && (node.id() != birthObject || reveal > 0)) {
                Point2D start = thisAnchor(p);
                boolean working = frame.kind() == Kind.CONSTRUCTOR_EXIT && frame.from() == node.id()
                    || frame.activities().stream().anyMatch(a -> a.running() && a.object() == node.id());
                Color color = working ? ACTION : MUTED;
                // While the card unfolds, meet its real, scaled left edge.
                double scale = node.id() == birthObject && birthAnimating() ? .24 + .76*reveal : 1;
                Point2D end = p.add(W/2*(1-scale), HEADER/2+(40-HEADER/2)*scale);
                drawReceiverReference(g,start,end,color);
            }
        }
        drawResultReference(g, moving);
        drawParameterTransfer(g, moving);
    }

    private static void drawBenchReference(GraphicsContext g, Point2D start, Point2D end) {
        drawReferenceLine(g,start.add(6,0),end,INK,false);
        g.setFill(Color.WHITE); g.setStroke(INK);
        g.fillRoundRect(start.getX()-7,start.getY()-5,14,10,3,3);
        g.strokeRoundRect(start.getX()-7,start.getY()-5,14,10,3,3);
        g.strokeLine(start.getX()-4,start.getY()+2,start.getX()+4,start.getY()+2);
    }

    private static void drawReceiverReference(GraphicsContext g, Point2D start, Point2D end, Color color) {
        drawReferenceLine(g,start.add(5,0),end,color,true);
        g.setFill(Color.WHITE); g.setStroke(color);
        g.fillOval(start.getX()-5,start.getY()-5,10,10);
        g.strokeOval(start.getX()-5,start.getY()-5,10,10);
    }

    private boolean showingParameterTransfer() {
        return !transferredParameters.isEmpty() && (progress < .70 || !showMethods);
    }

    private long transferTargetAt(Point2D pointer) {
        for (long id : transferredParameters) {
            Rectangle2D target = cardBounds(id);
            if (target != null && target.contains(pointer)) return id;
        }
        return 0;
    }

    private void drawParameterTransfer(GraphicsContext g, Point2D moving) {
        if (!showingParameterTransfer()) return;
        Point2D source = moving;
        if (source == null) {
            Rectangle2D receiver = cardBounds(frame.to());
            source = receiver == null ? new Point2D(38,20)
                : new Point2D(receiver.getMinX()+W/2,receiver.getMinY()-25);
        }
        parameterAnchor = ConnectionRoute.outsideCards(source.add(0,15),cards());
        long tethered = transferredParameters.size()==1 ? transferredParameters.iterator().next()
            : transferTargetAt(camera.toWorld(mouseX,mouseY));
        g.save();
        if (showMethods && progress > .55) {
            double leaving = Math.min(1,(progress-.55)/.15);
            g.setGlobalAlpha(1-.8*smooth(leaving));
        }
        for (long id : transferredParameters) {
            Rectangle2D target = cardBounds(id);
            if (target == null) continue;
            if (id == tethered) drawFloatingReference(g,parameterAnchor,target,EXPRESSION);
            else drawOriginRing(g,ConnectionRoute.cardEdge(target,parameterAnchor));
        }
        drawDiamond(g,parameterAnchor,5.5);
        g.restore();
        if (progress < .42) {
            g.save();
            g.setGlobalAlpha(1-smooth(Math.max(0,(progress-.20)/.22)));
            Set<Point2D> marked = new HashSet<>();
            for (ArgumentOrigin argument : frame.origins().arguments()) {
                Point2D anchor = bindingAnchor(argument.binding(),argument.target());
                if (anchor == null || !marked.add(anchor)) continue;
                if (argument.binding().kind() == BindingKind.THIS && !showReceiverReference(nodes.get(argument.target()))) {
                    Point2D card = positions.get(argument.target());
                    drawReferenceLine(g,anchor.add(6,0),card.add(0,40),EXPRESSION,true);
                }
                drawOriginRing(g,anchor);
            }
            g.restore();
        }
    }

    private static void drawOriginRing(GraphicsContext g, Point2D origin) {
        g.setStroke(Color.WHITE); g.setLineWidth(4);
        g.strokeOval(origin.getX()-6,origin.getY()-6,12,12);
        g.setStroke(EXPRESSION); g.setLineWidth(1.7);
        g.strokeOval(origin.getX()-6,origin.getY()-6,12,12);
    }

    private void drawResultReference(GraphicsContext g, Point2D moving) {
        Rectangle2D target = cardBounds(frame.resultReference());
        if (target == null) return;
        Point2D sourceAboveTarget = new Point2D(target.getMinX()+W/2,target.getMinY()-28);
        Point2D source = moving == null ? sourceAboveTarget : moving;
        if (frame.kind() == Kind.NEW_RESULT) {
            Point2D p = positions.get(frame.from());
            Point2D row = methodPoint(frame.from(), frame.method());
            Point2D destination = row == null ? sourceAboveTarget : new Point2D(
                p.getX() + (p.getX() <= target.getMinX() ? W + 16 : -16), row.getY());
            Point2D initial = thisAnchor(positions.get(frame.resultReference()));
            double y = Math.min(target.getMinY()-46, destination.getY()-40);
            Curve path = new Curve(initial,new Point2D(initial.getX(),y),new Point2D(destination.getX(),y),destination);
            source = path.at(smooth(Math.min(1,progress/.80)));
        }
        resultAnchor = ConnectionRoute.outsideCards(source,cards());
        drawFloatingReference(g,resultAnchor,target,EXPRESSION);
        drawDiamond(g,resultAnchor,6);
    }

    private static void drawDiamond(GraphicsContext g, Point2D origin, double radius) {
        double x = origin.getX(), y = origin.getY();
        double[] xs = {x, x+radius, x, x-radius}, ys = {y-radius, y, y+radius, y};
        g.setFill(Color.WHITE);
        g.setStroke(EXPRESSION);
        g.setLineWidth(1.5);
        g.fillPolygon(xs,ys,4);
        g.strokePolygon(xs,ys,4);
    }

    private void drawFloatingReference(GraphicsContext g, Point2D anchor, Rectangle2D target, Color color) {
        Curve route = ConnectionRoute.toCard(anchor,target,cards(),wireSpacing());
        if (route == null) {
            drawOriginRing(g,ConnectionRoute.cardEdge(target,anchor));
            return;
        }
        g.setStroke(color); g.setLineWidth(1.5);
        g.setLineDashes(2.5,3.5);
        strokeCurve(g,route);
        g.setLineDashes();
        var finalSegment = route.segments().getLast();
        drawOpenArrowTip(g,finalSegment.c(),route.d());
    }

    private static void drawReferenceLine(GraphicsContext g, Point2D from, Point2D to, Color color, boolean dashed) {
        g.setStroke(color); g.setLineWidth(1.5);
        if (dashed) g.setLineDashes(2.5,3.5);
        g.strokeLine(from.getX(),from.getY(),to.getX(),to.getY());
        g.setLineDashes();
        drawOpenArrowTip(g,from,to);
    }

    private static void drawOpenArrowTip(GraphicsContext g, Point2D from, Point2D to) {
        Point2D direction = to.subtract(from).normalize();
        Point2D base = to.subtract(direction.multiply(5));
        Point2D side = new Point2D(-direction.getY(), direction.getX()).multiply(3);
        g.strokeLine(to.getX(),to.getY(),base.getX()+side.getX(),base.getY()+side.getY());
        g.strokeLine(to.getX(),to.getY(),base.getX()-side.getX(),base.getY()-side.getY());
    }

    private void applyCamera(GraphicsContext g) {
        g.translate(camera.x(),camera.y());
        g.scale(camera.scale(),camera.scale());
    }

    private void drawGrid(GraphicsContext g) {
        g.setFill(Color.web("#E6E6EB"));
        for (double x = 10; x < getWidth(); x += 24)
            for (double y = 10; y < getHeight(); y += 24) g.fillOval(x,y,1.5,1.5);
    }

    private void draw() {
        resultAnchor = null;
        parameterAnchor = null;
        GraphicsContext g = getGraphicsContext2D();
        double w = getWidth(), h = getHeight();
        g.setFill(Color.WHITE); g.fillRect(0,0,w,h);
        drawGrid(g);
        if (nodes.isEmpty()) {
            valueLayout=layoutValues(null,null);
            if (valueLayout != null) {
                ValueFlowOverlay.drawBadge(g,valueLayout);
                updateHoverHint();
                return;
            }
            updateHoverHint();
            double cx = Math.max(100, viewportWidth / 2), cy = Math.max(100, viewportHeight / 2);
            g.setStroke(Color.web("#85858B")); g.setLineWidth(1.8);
            g.strokeRoundRect(cx-22, cy-37, 44, 34, 8, 8);
            g.strokeLine(cx-22,cy-26,cx+22,cy-26);
            g.strokeLine(cx,cy-20,cx,cy-9); g.strokeLine(cx-5.5,cy-14.5,cx+5.5,cy-14.5);
            g.setFill(MUTED); g.setFont(Font.font("System", 14));
            g.setTextAlign(javafx.scene.text.TextAlignment.CENTER);
            g.fillText("Objekt in BlueJ erzeugen", cx, cy+23);
            g.setTextAlign(javafx.scene.text.TextAlignment.LEFT);
            return;
        }
        boolean travelling = isCall() && progress < .70;
        double reveal = birthReveal();
        Curve creation = birthAnimating() ? creationCurve() : null;
        RewireVisual rewire = rewireVisual();
        Binding receiver = frame.origins().receiver();
        Curve receiverPath = frame.kind() == Kind.ENTER && receiver != null ? bindingCurve(receiver,frame.to()) : null;
        Curve returnPath = frame.kind() == Kind.EXIT ? returnCurve() : null;
        Curve callPath = frame.kind() == Kind.EXIT ? returnPath : receiverPath != null ? receiverPath
            : frame.kind() == Kind.ENTER ? directCurve() : null;
        Point2D moving = isCall() || frame.kind() == Kind.CREATE
            ? transferPoint(callPath,creation) : null;
        valueLayout = layoutValues(moving,returnPath);
        g.save();
        applyCamera(g);
        for (Node node : nodes.values()) {
            for (int i=0; i<node.fields().size(); i++) {
                Node target = nodes.get(node.fields().get(i).target());
                if (target == null) continue;
                if (reveal < .95 && (node.id()==birthObject || target.id()==birthObject)) continue;
                boolean rewired = wasRewired(node,node.fields().get(i));
                boolean updating = rewired && isRewiring();
                Curve curve = reference(node, i, target);
                boolean orphan = !node.visiblyReachable();
                Color wireColor = rewired ? ACTION : orphan ? UNREACHABLE_OUTLINE : EDGE;
                paintCurve(g, curve, wireColor, updating ? 1.25 : rewired ? 2.3 : 1.8, orphan || updating);
                arrow(g, curve, wireColor);
            }
        }
        if (travelling && callPath != null && receiverPath == null) {
            paintCurve(g,callPath,EDGE,1.7,true);
            if (returnPath != null) drawReturnLeads(g,returnPath);
        }
        if (rewire != null) partialWire(g, rewire);
        if (creation != null && progress < .45) paintCurve(g,creation,ACTION,1.8,true);
        drawMethodReferences(g, reveal);
        if (receiverPath != null) {
            paintCurve(g,receiverPath,ACTION,travelling ? 2.8 : 1.8,receiver.kind()!=BindingKind.FIELD);
            arrow(g,receiverPath,ACTION);
        }
        for (Node node : nodes.values()) {
            if (birthAnimating() && node.id()==birthObject && reveal < 1) drawBirthCard(g,node,reveal);
            else card(g,node);
        }
        drawBirthMarker(g,reveal);
        drawReferenceContext(g,moving,reveal);
        if (rewire != null && !rewire.retracting()) {
            Point2D start = rewire.curve.a(), end = rewire.curve.at(rewire.length);
            g.setStroke(rewire.color()); g.setLineWidth(2.2);
            g.strokeOval(start.getX()-7,start.getY()-7,14,14);
            dot(g,end,rewire.color());
        }
        boolean creationTravelling = creation != null && progress < .45;
        if (moving != null && frame.resultReference() == 0 && (travelling || creationTravelling || valueLayout != null)) {
            g.save();
            if (!travelling && !creationTravelling) g.setGlobalAlpha(valueLayout.opacity());
            if (frame.kind() == Kind.EXIT) returnMarker(g,moving);
            else dot(g,moving,ACTION);
            g.restore();
        }
        g.restore();
        ValueFlowOverlay.drawBadge(g,valueLayout);
        updateHoverHint();
    }
    private static double smooth(double p) { return p*p*(3-2*p); }
    private static void paintCurve(GraphicsContext g, Curve c, Color color, double width, boolean dashed) {
        g.setStroke(color); g.setLineWidth(width);
        g.setLineDashes(dashed ? new double[]{6,5} : new double[0]);
        strokeCurve(g,c);
        g.setLineDashes();
    }

    private static void strokeCurve(GraphicsContext g, Curve c) {
        g.beginPath(); g.moveTo(c.a().getX(),c.a().getY());
        for (var segment : c.segments()) {
            var b = segment.b(); var control = segment.c(); var end = segment.d();
            g.bezierCurveTo(b.getX(), b.getY(), control.getX(), control.getY(), end.getX(), end.getY());
        }
        g.stroke();
    }
    private static void partialWire(GraphicsContext g, RewireVisual wire) {
        g.setStroke(wire.color()); g.setLineWidth(3);
        g.setLineDashes(wire.retracting ? new double[]{6,5} : new double[0]);
        // The previous value is history as soon as the write succeeds.
        // Leave a gap at the field while that route fades toward its old target.
        double from = wire.retracting ? 1 - .85*wire.length() : 0;
        double to = wire.retracting ? 1 : wire.length();
        Point2D start = wire.curve.at(from);
        g.beginPath(); g.moveTo(start.getX(),start.getY());
        int steps=Math.max(1,(int)Math.ceil((to-from)*50));
        for (int i=1;i<=steps;i++) {
            Point2D p=wire.curve.at(from + (to-from)*i/steps);
            g.lineTo(p.getX(),p.getY());
        }
        g.stroke(); g.setLineDashes();
    }

    private static void arrow(GraphicsContext g, Curve c, Color color) {
        Point2D end = c.d(), direction = end.subtract(c.at(.97)).normalize();
        Point2D base = end.subtract(direction.multiply(10));
        Point2D normal = new Point2D(-direction.getY(), direction.getX()).multiply(5);
        g.setFill(color);
        g.fillPolygon(new double[]{end.getX(),base.add(normal).getX(),base.subtract(normal).getX()},
            new double[]{end.getY(),base.add(normal).getY(),base.subtract(normal).getY()},3);
    }
    private static void dot(GraphicsContext g, Point2D p, Color color) {
        g.setFill(Color.WHITE); g.fillOval(p.getX()-9,p.getY()-9,18,18);
        g.setFill(color); g.fillOval(p.getX()-6.5,p.getY()-6.5,13,13);
    }

    private static void returnMarker(GraphicsContext g, Point2D p) {
        g.setFill(Color.WHITE); g.fillOval(p.getX()-9,p.getY()-9,18,18);
        g.setStroke(RETURN); g.setLineWidth(1.7);
        g.strokeOval(p.getX()-6.5,p.getY()-6.5,13,13);
        g.setFill(RETURN); g.fillOval(p.getX()-3,p.getY()-3,6,6);
    }

    static void drawLegendGlyph(GraphicsContext g, DiagramLegend.Symbol glyph) {
        Point2D start = new Point2D(4,11.5), end = new Point2D(40,11.5);
        Point2D middle = start.midpoint(end);
        Curve line = new Curve(start,start,end,end);
        switch (glyph) {
            case FIELD, VARIABLE -> {
                boolean variable = glyph == DiagramLegend.Symbol.VARIABLE;
                paintCurve(g,line,EDGE,1.5,variable);
                if (variable) drawMethodPorts(g,line,EDGE,1);
                arrow(g,line,EDGE);
            }
            case BENCH -> drawBenchReference(g,new Point2D(12,11.5),end);
            case THIS -> drawReceiverReference(g,new Point2D(12,11.5),end,ACTION);
            case CALL -> {
                paintCurve(g,line,EDGE,1.4,true);
                dot(g,middle,ACTION);
            }
            case RETURN -> {
                paintCurve(g,line,EDGE,1.4,true);
                returnMarker(g,middle);
            }
            case VALUE -> {
                Point2D diamond = new Point2D(8,11.5), ring = new Point2D(37,11.5);
                drawReferenceLine(g,diamond.add(4,0),ring.add(-6,0),EXPRESSION,true);
                drawDiamond(g,diamond,5.5);
                drawOriginRing(g,ring);
            }
            case CONSTRUCTOR -> creationBadge(g,middle.getX(),middle.getY());
            case METHOD_STATE -> {
                gear(g,11,11.5,ACTION,0);
                pause(g,33,11.5,MUTED);
            }
            case REWIRE -> {
                paintCurve(g,new Curve(start,start,new Point2D(25,11),new Point2D(33,4)),Color.web("#805500"),1.5,true);
                Curve next = new Curve(new Point2D(4,17),new Point2D(14,17),new Point2D(30,17),new Point2D(41,17));
                paintCurve(g,next,ACTION,1.6,false);
                arrow(g,next,ACTION);
            }
            case UNREACHABLE -> {
                g.setFill(UNREACHABLE); g.fillRoundRect(4,3,36,17,5,5);
                g.setStroke(UNREACHABLE_OUTLINE); g.setLineWidth(1.3); g.setLineDashes(4,3);
                g.strokeRoundRect(4,3,36,17,5,5); g.setLineDashes();
            }
            case CODE -> {
                g.setFill(Color.web("#FFF4D8")); g.fillRoundRect(4,5,36,13,3,3);
                g.setStroke(Color.web("#805500")); g.setLineWidth(2); g.strokeLine(5,5,5,18);
                g.setStroke(MUTED); g.setLineWidth(1.4); g.strokeLine(11,11.5,34,11.5);
            }
        }
    }

    private void card(GraphicsContext g, Node n) {
        Point2D p = positions.get(n.id());
        double x=p.getX(), y=p.getY(), h=height(n);
        var activities = frame.activities().stream().filter(a -> a.object()==n.id()).toList();
        Set<String> running = new HashSet<>(), waiting = new HashSet<>();
        for (Activity a : activities) (a.running() ? running : waiting).add(a.method());
        if (progress < .70 && isCall() && frame.to()==n.id()) {
            String target = frame.kind() == Kind.ENTER ? frame.method() : frame.caller();
            if (running.remove(target)) waiting.add(target);
        }
        boolean building=constructing(n);
        boolean active=!running.isEmpty() || building, suspended=!waiting.isEmpty() && !active;
        boolean orphan=!n.visiblyReachable();
        g.setFill(orphan ? SURFACE : Color.WHITE); g.fillRoundRect(x,y,W,h,12,12);
        g.setFill(active ? SELECTION : orphan ? UNREACHABLE : SURFACE);
        g.fillRoundRect(x,y,W,HEADER,12,12); g.fillRect(x,y+HEADER-10,W,10);
        g.setStroke(active ? ACTIVE : orphan ? UNREACHABLE_OUTLINE : BORDER);
        g.setLineWidth(active ? 2.5 : orphan ? 1.7 : 1);
        if (orphan && !active) g.setLineDashes(6,4);
        g.strokeRoundRect(x,y,W,h,12,12);
        g.setLineDashes();
        g.setStroke(BORDER); g.setLineWidth(1); g.strokeLine(x+1,y+HEADER,x+W-1,y+HEADER);
        g.setFill(orphan ? MUTED : INK); g.setFont(Font.font("System",FontWeight.SEMI_BOLD,17));
        g.fillText(n.name(),x+13,y+23,W-54);
        g.setFill(MUTED); g.setFont(Font.font("System",13));
        g.fillText(simpleType(n.type()),x+13,y+43,W-49);
        if (building) creationBadge(g,x+W-23,y+HEADER/2);
        else if (active) gear(g,x+W-23,y+HEADER/2,ACTION,visualTime*2.3);
        else if (suspended) pause(g,x+W-23,y+HEADER/2,MUTED);
        else if (orphan) brokenLink(g,x+W-23,y+HEADER/2);

        for (int i=0; i<n.fields().size(); i++) {
            Field f=n.fields().get(i); double rowY=y+HEADER+i*FIELD;
            boolean rewired=wasRewired(n,f);
            if (rewired) {
                g.setFill(SELECTION); g.fillRoundRect(x+7,rowY+1,W-14,FIELD-2,7,7);
                g.setStroke(ACTIVE); g.setLineWidth(1.3);
                g.strokeRoundRect(x+7,rowY+1,W-14,FIELD-2,7,7);
            }
            if (i>0) { g.setStroke(BORDER); g.setLineWidth(.6); g.strokeLine(x+13,rowY,x+W-13,rowY); }
            g.setFont(Font.font("System",14)); g.setFill(orphan ? MUTED : INK);
            g.fillText(f.name(),x+13,rowY+19,W*.48);
            Node target = nodes.get(f.target());
            if (target != null) {
                Curve curve = reference(n, i, target);
                g.setStroke(EDGE); g.setLineWidth(1.7);
                g.setFill(Color.WHITE); g.fillOval(curve.a().getX()-4,curve.a().getY()-4,8,8);
                g.strokeOval(curve.a().getX()-4,curve.a().getY()-4,8,8);
                // The wire and the destination label already express the reference.
            } else {
                g.setFill(MUTED); g.setFont(Font.font("Monospaced",13));
                g.setTextAlign(javafx.scene.text.TextAlignment.RIGHT);
                g.fillText(f.value(),x+W-13,rowY+19,W*.46);
                g.setTextAlign(javafx.scene.text.TextAlignment.LEFT);
            }
        }

        if (showMethods) {
            List<String> methods = methods(n);
            double start = y+methodsStart(n);
            if (!methods.isEmpty() && !n.fields().isEmpty()) {
                g.setStroke(BORDER); g.setLineWidth(1); g.strokeLine(x+12,start-4,x+W-12,start-4);
            }
            for (int i=0; i<methods.size(); i++) {
                String method = methods.get(i);
                double ry = start+i*METHOD;
                boolean works = running.contains(method), waits = waiting.contains(method);
                g.setFill(works ? SELECTION : orphan || waits ? UNREACHABLE : Color.web("#FAFAFA"));
                g.fillRoundRect(x+8,ry+1,W-16,METHOD-3,7,7);
                if (works) {
                    g.setStroke(ACTIVE); g.setLineWidth(1.5);
                    g.strokeRoundRect(x+8,ry+1,W-16,METHOD-3,7,7);
                }
                g.setFont(Font.font("System",works ? FontWeight.SEMI_BOLD : FontWeight.NORMAL,14));
                g.setFill(works ? ACTION : orphan ? MUTED : INK);
                String shortLabel = MethodNames.display(method);
                String label = shortLabel;
                long same = methods.stream().filter(m -> MethodNames.display(m).equals(shortLabel)).count();
                if (same>1) {
                    int dot = method.lastIndexOf('.', method.indexOf('('));
                    if (dot>0) label = simpleType(method.substring(0,dot)) + "." + label;
                }
                g.fillText(label,x+16,ry+20,W-50);
                if (works) gear(g,x+W-22,ry+METHOD/2,ACTION,visualTime*2.3);
                else if (waits) pause(g,x+W-22,ry+METHOD/2,MUTED);
            }
        }
    }

    private static void plus(GraphicsContext g, double x, double y, double radius, Color color) {
        g.setStroke(color); g.setLineWidth(1.9);
        g.strokeLine(x-radius,y,x+radius,y);
        g.strokeLine(x,y-radius,x,y+radius);
    }

    private static void creationBadge(GraphicsContext g, double x, double y) {
        g.setStroke(ACTION); g.setLineWidth(1.8);
        g.strokeOval(x-10,y-10,20,20);
        plus(g,x,y,4.5,ACTION);
    }

    private static void brokenLink(GraphicsContext g, double x, double y) {
        g.save();
        g.translate(x,y); g.rotate(-40);
        g.setStroke(MUTED); g.setLineWidth(1.6);
        g.strokeRoundRect(-10,-3.5,7,7,5,5);
        g.strokeRoundRect(3,-3.5,7,7,5,5);
        g.strokeLine(-1,-8,1,-5); g.strokeLine(-1,5,1,8);
        g.restore();
    }

    private static String simpleType(String type) {
        return type.substring(Math.max(type.lastIndexOf('.'), type.lastIndexOf('$'))+1);
    }
    private static void gear(GraphicsContext g,double x,double y,Color color,double angle) {
        g.setStroke(color); g.setLineWidth(1.7);
        g.strokeOval(x-5,y-5,10,10);
        for (int i=0;i<8;i++) {
            double a=angle+i*Math.PI/4;
            g.strokeLine(x+6*Math.cos(a),y+6*Math.sin(a),x+8.5*Math.cos(a),y+8.5*Math.sin(a));
        }
    }
    private static void pause(GraphicsContext g,double x,double y,Color color) {
        g.setFill(color); g.fillRoundRect(x-4,y-6,3,12,2,2); g.fillRoundRect(x+2,y-6,3,12,2,2);
    }
}
