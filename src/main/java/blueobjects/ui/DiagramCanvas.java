package blueobjects.ui;

import blueobjects.protocol.MethodNames;
import blueobjects.protocol.Wire.*;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.MouseButton;
import javafx.scene.control.Tooltip;
import javafx.util.Duration;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import java.util.*;

final class DiagramCanvas extends Canvas {
    private static final double W = 250, HEADER = 58, FIELD = 28, METHOD = 30, PAD = 9, GAP = 97;
    private static final Color INK = Color.web("#1D1D1F"), MUTED = Color.web("#6E6E73"),
        ACTIVE = Color.web("#007AFF"), ACTION = Color.web("#0066D6"), RETURN = Color.web("#237344"),
        EDGE = Color.web("#7D7D85"), BORDER = Color.web("#D9D9DF"),
        SURFACE = Color.web("#F5F5F7"), SELECTION = Color.web("#DCEEFF"),
        UNREACHABLE = Color.web("#EDEDF0"), UNREACHABLE_OUTLINE = Color.web("#85858B");
    private final Map<Long, Point2D> positions = new LinkedHashMap<>();
    private Map<Long, Node> nodes = new LinkedHashMap<>();
    private Frame frame;
    private Curve previousWire;
    private Set<Long> previouslyReachable = Set.of();
    private final Tooltip unreachableHint = new Tooltip(
        "Ohne sichtbare Wurzel (Objektbank/aktive Methoden). Andere Referenzen können das Objekt noch halten.");
    private boolean hintInstalled;
    private long hoveredId;
    private boolean showMethods = true;
    private double progress = 1, viewportWidth = 800, viewportHeight = 500;
    private long dragging;
    private Point2D dragOffset;

    DiagramCanvas() {
        super(800, 500);
        setAccessibleText("Live-Objektdiagramm");
        unreachableHint.setShowDelay(Duration.millis(400));
        unreachableHint.setWrapText(true);
        unreachableHint.setMaxWidth(300);
        setOnMouseMoved(e -> {
            hoveredId = headerAt(e.getX(), e.getY());
            Node hovered = nodes.get(hoveredId);
            setCursor(hovered == null ? Cursor.DEFAULT : Cursor.OPEN_HAND);
            setUnreachableHint(hovered != null && !visiblyReachable(hovered));
        });
        setOnMouseExited(e -> { hoveredId = 0; setUnreachableHint(false); });
        setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY) return;
            dragging = headerAt(e.getX(), e.getY());
            if (dragging != 0) {
                dragOffset = new Point2D(e.getX(), e.getY()).subtract(positions.get(dragging));
                setCursor(Cursor.CLOSED_HAND);
                e.consume();
            }
        });
        setOnMouseDragged(e -> {
            if (dragging == 0) return;
            positions.put(dragging, new Point2D(Math.max(18, e.getX() - dragOffset.getX()),
                Math.max(18, e.getY() - dragOffset.getY())));
            extent(); draw(); e.consume();
        });
        setOnMouseReleased(e -> { dragging = 0; setCursor(Cursor.DEFAULT); });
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

    private boolean visiblyReachable(Node node) {
        // Keep an old target alive visually until its old cable has retracted.
        if (!node.visiblyReachable() && isRewiring() && frame.previousTarget() != 0
            && previouslyReachable.contains(node.id())) {
            double detachEnd = frame.to() == 0 ? 1 : .47;
            if (progress < detachEnd) return true;
        }
        return node.visiblyReachable();
    }

    private long headerAt(double x, double y) {
        for (Node n : nodes.values()) {
            Point2D p = positions.get(n.id());
            if (x >= p.getX() && x <= p.getX() + W && y >= p.getY() && y <= p.getY() + HEADER) return n.id();
        }
        return 0;
    }

    void setViewport(double w, double h) {
        viewportWidth = w; viewportHeight = h; extent(); draw();
    }
    void reset() {
        frame = null; previousWire = null; previouslyReachable = Set.of();
        hoveredId = 0; setUnreachableHint(false); positions.clear(); nodes.clear(); dragging = 0; extent(); draw();
    }
    void setShowMethods(boolean show) {
        showMethods = show;
        if (show && overlaps()) arrange();
        else { extent(); draw(); }
    }
    void setFrame(Frame f, double p) {
        previousWire = null;
        previouslyReachable = f.kind() == Kind.REWIRE
            ? new HashSet<>(nodes.values().stream().filter(Node::visiblyReachable).map(Node::id).toList())
            : Set.of();
        if (f.kind() == Kind.REWIRE && f.previousTarget() != 0) {
            Node oldSource = nodes.get(f.from()), oldTarget = nodes.get(f.previousTarget());
            int row = fieldRow(oldSource, f.field());
            if (row >= 0 && oldTarget != null) previousWire = reference(oldSource, row, oldTarget);
        }
        frame = f; progress = p;
        Map<Long, Node> updated = new LinkedHashMap<>();
        for (Node node : f.nodes()) updated.put(node.id(), node);
        nodes = updated;
        positions.keySet().retainAll(nodes.keySet());
        if (!nodes.containsKey(dragging)) dragging = 0;
        for (Node node : graphOrder()) positions.computeIfAbsent(node.id(), id -> allocate(node));
        setAccessibleText("Objektdiagramm: " + String.join(", ", nodes.values().stream()
            .map(n -> n.name() + " : " + simpleType(n.type())
                + (n.visiblyReachable() ? "" : " (ohne sichtbare Wurzel)")).toList()));
        updateHoverHint();
        extent(); draw();
    }
    void setProgress(double value) { progress = value; updateHoverHint(); draw(); }

    private void updateHoverHint() {
        Node hovered = nodes.get(hoveredId);
        setUnreachableHint(hovered != null && !visiblyReachable(hovered));
    }

    void arrange() {
        hoveredId = 0; setUnreachableHint(false); positions.clear();
        for (Node node : graphOrder()) positions.put(node.id(), allocate(node));
        extent(); draw();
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
        Set<String> methods = new LinkedHashSet<>(n.methods());
        if (frame != null) {
            for (Activity activity : frame.activities())
                if (activity.object() == n.id()) methods.add(activity.method());
            if (isCall()) {
                long callee = frame.kind() == Kind.ENTER ? frame.to() : frame.from();
                long caller = frame.kind() == Kind.ENTER ? frame.from() : frame.to();
                if (callee == n.id() && !frame.method().isEmpty()) methods.add(frame.method());
                if (caller == n.id() && !frame.caller().isEmpty()) methods.add(frame.caller());
            }
        }
        return List.copyOf(methods);
    }

    private double methodsStart(Node n) { return HEADER + n.fields().size() * FIELD + PAD; }
    private double height(Node n) {
        return methodsStart(n) + (showMethods ? methods(n).size() * METHOD : 0) + PAD;
    }
    private double layoutHeight(Node n) {
        return showMethods ? methodsStart(n) + Math.max(n.methods().size() + 1, methods(n).size()) * METHOD + PAD : height(n);
    }
    private void extent() {
        double w = viewportWidth, h = viewportHeight;
        for (Node n : nodes.values()) {
            Point2D p = positions.get(n.id());
            w = Math.max(w, p.getX() + W + 85);
            h = Math.max(h, p.getY() + height(n) + 65);
        }
        setWidth(Math.max(100, w)); setHeight(Math.max(100, h));
    }

    private record Curve(Point2D a, Point2D b, Point2D c, Point2D d) {
        Point2D at(double t) {
            double s = 1 - t;
            return a.multiply(s*s*s).add(b.multiply(3*s*s*t)).add(c.multiply(3*s*t*t)).add(d.multiply(t*t*t));
        }
    }

    private Curve reference(Node from, int row, Node target) {
        Point2D p = positions.get(from.id()), q = positions.get(target.id());
        double sy = p.getY() + HEADER + row * FIELD + FIELD / 2;
        double ty = q.getY() + HEADER / 2;
        if (from.id() == target.id() || Math.abs(p.getX()-q.getX()) < W * .8) {
            double sx=p.getX()+W, tx=q.getX()+W;
            return new Curve(new Point2D(sx,sy), new Point2D(sx+72,sy),
                new Point2D(tx+72,ty), new Point2D(tx,ty));
        }
        boolean right = q.getX() >= p.getX();
        double sx = p.getX() + (right ? W : 0), tx = q.getX() + (right ? 0 : W);
        double bend = Math.max(52, Math.abs(tx-sx)*.45);
        return new Curve(new Point2D(sx,sy), new Point2D(sx+(right?bend:-bend),sy),
            new Point2D(tx+(right?-bend:bend),ty), new Point2D(tx,ty));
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
            Curve old = target != null ? reference(source, row, target) : previousWire;
            return old == null ? null : new RewireVisual(old, 1-smooth(progress/split), true);
        }
        if (hasNew) {
            Node target = nodes.get(frame.to());
            double t = Math.max(0, (progress-split)/(1-split));
            return target == null ? null : new RewireVisual(reference(source,row,target), smooth(t), false);
        }
        return null;
    }

    private Curve callCurve() {
        if (frame == null || frame.from() == 0 || frame.to() == 0 || frame.from() == frame.to()) return null;
        Node caller = nodes.get(frame.kind() == Kind.EXIT ? frame.to() : frame.from());
        Node callee = nodes.get(frame.kind() == Kind.EXIT ? frame.from() : frame.to());
        if (caller == null || callee == null) return null;
        int matching = -1;
        for (int i = 0; i < caller.fields().size(); i++) {
            if (caller.fields().get(i).target() == callee.id()) {
                if (matching != -1) return null;
                matching = i;
            }
        }
        return matching == -1 ? null : reference(caller, matching, callee);
    }

    private Point2D methodPoint(long id, String method) {
        Node node = nodes.get(id); Point2D p = positions.get(id);
        if (node == null || p == null) return null;
        if (!showMethods) return p.add(W-17, HEADER/2);
        int index = methods(node).indexOf(method);
        return index < 0 ? p.add(W-17, HEADER/2)
            : p.add(W-19, methodsStart(node) + (index+.5)*METHOD);
    }

    private Curve directCurve() {
        Point2D p = positions.get(frame.from()), q = positions.get(frame.to());
        if (p == null || q == null || frame.from() == frame.to()) return null;
        Point2D a = p.add(W/2, 0), d = q.add(W/2,0);
        double y = Math.min(a.getY(), d.getY()) - 35;
        return new Curve(a, new Point2D(a.getX(),y), new Point2D(d.getX(),y), d);
    }

    private void draw() {
        GraphicsContext g = getGraphicsContext2D();
        double w = getWidth(), h = getHeight();
        g.setFill(Color.WHITE); g.fillRect(0,0,w,h);
        g.setFill(Color.web("#E6E6EB"));
        if (w * h < 4_000_000) {
            for (double x = 10; x < w; x += 24)
                for (double y = 10; y < h; y += 24) g.fillOval(x,y,1.5,1.5);
        }
        if (nodes.isEmpty()) {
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
        RewireVisual rewire = rewireVisual();
        Curve actual = travelling ? callCurve() : null;
        for (Node node : nodes.values()) {
            for (int i=0; i<node.fields().size(); i++) {
                Node target = nodes.get(node.fields().get(i).target());
                if (target == null) continue;
                if (isRewiring() && node.id() == frame.from()
                    && node.fields().get(i).key().equals(frame.field())) continue;
                Curve curve = reference(node, i, target);
                boolean highlighted = actual != null && actual.equals(curve);
                boolean orphan = !visiblyReachable(node);
                Color wireColor = highlighted ? eventColor() : orphan ? UNREACHABLE_OUTLINE : EDGE;
                paintCurve(g, curve, wireColor, highlighted ? 3 : 1.8, orphan && !highlighted);
                arrow(g, curve, wireColor);
            }
        }
        Curve moving = actual;
        if (moving == null && travelling) {
            moving = directCurve();
            if (moving != null) paintCurve(g, moving, eventColor(), 2, true);
        }
        if (rewire != null) partialWire(g, rewire);
        for (Node node : nodes.values()) card(g, node);
        if (rewire != null) {
            Point2D start = rewire.curve.a, end = rewire.curve.at(rewire.length);
            g.setStroke(rewire.color()); g.setLineWidth(2.2);
            g.strokeOval(start.getX()-7,start.getY()-7,14,14);
            dot(g,end,rewire.color());
        }
        if (isRewiring()) return;
        if (!travelling) return;
        double t = smooth(Math.min(1, progress / .70));
        if (moving != null) {
            if (actual != null && frame.kind() == Kind.EXIT) t = 1-t;
            dot(g, moving.at(t), eventColor());
        } else if (frame.from() == frame.to() && frame.from() != 0) {
            String source = frame.kind() == Kind.ENTER ? frame.caller() : frame.method();
            String target = frame.kind() == Kind.ENTER ? frame.method() : frame.caller();
            Point2D a = methodPoint(frame.from(), source), b = methodPoint(frame.to(), target);
            if (a != null && b != null) dot(g, a.multiply(1-t).add(b.multiply(t)), eventColor());
        } else {
            long id = frame.to() != 0 ? frame.to() : frame.from();
            Point2D p = positions.get(id);
            if (p != null) dot(g, p.add(W/2 + (t-.5)*40, 2), eventColor());
        }
    }
    private Color eventColor() { return frame.kind() == Kind.EXIT ? RETURN : ACTION; }
    private static double smooth(double p) { return p*p*(3-2*p); }
    private static void paintCurve(GraphicsContext g, Curve c, Color color, double width, boolean dashed) {
        g.setStroke(color); g.setLineWidth(width);
        g.setLineDashes(dashed ? new double[]{6,5} : new double[0]);
        g.beginPath(); g.moveTo(c.a.getX(),c.a.getY());
        g.bezierCurveTo(c.b.getX(),c.b.getY(),c.c.getX(),c.c.getY(),c.d.getX(),c.d.getY()); g.stroke();
        g.setLineDashes();
    }
    private static void partialWire(GraphicsContext g, RewireVisual wire) {
        g.setStroke(wire.color()); g.setLineWidth(3);
        g.setLineDashes(wire.retracting ? new double[]{6,5} : new double[0]);
        g.beginPath(); g.moveTo(wire.curve.a.getX(),wire.curve.a.getY());
        int steps=Math.max(1,(int)Math.ceil(wire.length*50));
        for (int i=1;i<=steps;i++) {
            Point2D p=wire.curve.at(wire.length*i/steps);
            g.lineTo(p.getX(),p.getY());
        }
        g.stroke(); g.setLineDashes();
    }

    private static void arrow(GraphicsContext g, Curve c, Color color) {
        Point2D end = c.d, direction = end.subtract(c.at(.97)).normalize();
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
        boolean active=!running.isEmpty(), suspended=!waiting.isEmpty() && !active;
        boolean orphan=!visiblyReachable(n);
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
        if (active) gear(g,x+W-23,y+HEADER/2,ACTION);
        else if (suspended) pause(g,x+W-23,y+HEADER/2,MUTED);
        else if (orphan) brokenLink(g,x+W-23,y+HEADER/2);

        for (int i=0; i<n.fields().size(); i++) {
            Field f=n.fields().get(i); double rowY=y+HEADER+i*FIELD;
            boolean rewired=isRewiring() && n.id()==frame.from() && f.key().equals(frame.field());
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
                g.setFill(Color.WHITE); g.fillOval(curve.a.getX()-4,curve.a.getY()-4,8,8);
                g.strokeOval(curve.a.getX()-4,curve.a.getY()-4,8,8);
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
                if (works) gear(g,x+W-22,ry+METHOD/2,ACTION);
                else if (waits) pause(g,x+W-22,ry+METHOD/2,MUTED);
            }
        }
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
    private void gear(GraphicsContext g,double x,double y,Color color) {
        g.setStroke(color); g.setLineWidth(1.7);
        g.strokeOval(x-5,y-5,10,10);
        double angle = (System.nanoTime()/35_000_000.0)*.08;
        for (int i=0;i<8;i++) {
            double a=angle+i*Math.PI/4;
            g.strokeLine(x+6*Math.cos(a),y+6*Math.sin(a),x+8.5*Math.cos(a),y+8.5*Math.sin(a));
        }
    }
    private static void pause(GraphicsContext g,double x,double y,Color color) {
        g.setFill(color); g.fillRoundRect(x-4,y-6,3,12,2,2); g.fillRoundRect(x+2,y-6,3,12,2,2);
    }
}
