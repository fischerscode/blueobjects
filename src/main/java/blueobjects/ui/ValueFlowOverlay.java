package blueobjects.ui;

import blueobjects.protocol.Wire.Transfer;
import blueobjects.protocol.Wire.TransferValue;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;

/** The badge stays at a fixed offset from the same point that moves along the wire. */
final class ValueFlowOverlay {
    private static final Color REFERENCE = Color.web("#5742A0");
    private static final Color INK = Color.web("#1D1D1F");
    private static final Font LABEL_FONT = Font.font("Monospaced", 12);
    private static final int MAX_LABELS = 3;

    record Layout(Rectangle2D badge, String label, String details, List<Pointer> pointers, double opacity) {}
    record Pointer(Point2D start, Point2D end, double opacity) {}

    private ValueFlowOverlay() {}

    static Layout layout(Transfer transfer, Point2D point, double width, double height, double progress,
                         LongFunction<Rectangle2D> target) {
        List<String> labels = new ArrayList<>();
        List<String> details = new ArrayList<>();
        List<Pointer> pointers = new ArrayList<>();
        int scalarCount = 0;
        for (TransferValue value : transfer.values()) {
            if (value.reference() != 0) continue;
            scalarCount++;
            String parameter = value.parameter();
            details.add(parameter.isEmpty() ? "Rückgabe " + value.text() : parameter + " = " + value.text());
            if (labels.size() < MAX_LABELS) {
                String prefix = parameter.isEmpty() ? "" : shorten(parameter, 10) + "=";
                labels.add(prefix + shorten(value.text(), 14));
            }
        }
        int hidden = scalarCount - labels.size() + transfer.omitted();
        if (hidden > 0) labels.add("+" + hidden);
        if (transfer.omitted() > 0) details.add("+" + transfer.omitted() + " weitere Werte");
        String label = shorten(String.join("  ", labels), Math.max(12,(int)((width-30)/7.3)));
        Rectangle2D badge = null;
        if (!label.isEmpty()) {
            Text measure = new Text(label);
            measure.setFont(LABEL_FONT);
            double badgeWidth = Math.ceil(measure.getLayoutBounds().getWidth())+16;
            badge = new Rectangle2D(clamp(point.getX()-badgeWidth/2,6,width-badgeWidth-6),
                clamp(point.getY()-34,6,height-28),badgeWidth,22);
        }

        for (long id : transfer.values().stream().mapToLong(TransferValue::reference)
                .filter(id -> id != 0).distinct().limit(3).toArray()) {
            Rectangle2D card = target.apply(id);
            if (card == null || card.contains(point)) continue;
            Point2D end = edgeToward(card,point);
            double distance = point.distance(end);
            if (distance <= 12) continue;
            Point2D start = point.add(end.subtract(point).normalize().multiply(7));
            pointers.add(new Pointer(start,end,Math.min(1,(distance-12)/32)));
        }
        double opacity = Math.min(1,Math.min(progress/.09,(1-progress)/.14));
        return new Layout(badge,label,String.join("\n",details),pointers,Math.max(0,opacity));
    }

    private static Point2D edgeToward(Rectangle2D card, Point2D point) {
        double halfWidth = card.getWidth()/2, halfHeight = card.getHeight()/2;
        Point2D center = new Point2D(card.getMinX()+halfWidth,card.getMinY()+halfHeight);
        Point2D ray = point.subtract(center);
        double factor = Math.max(Math.abs(ray.getX())/halfWidth,Math.abs(ray.getY())/halfHeight);
        return center.add(ray.multiply(1/factor));
    }

    static void drawArrows(GraphicsContext g, Layout layout) {
        if (layout == null) return;
        g.save();
        g.setStroke(REFERENCE);
        g.setLineWidth(1.35);
        for (Pointer pointer : layout.pointers) {
            g.setGlobalAlpha(.82*layout.opacity*pointer.opacity);
            g.setLineDashes(2.5,4);
            g.strokeLine(pointer.start.getX(),pointer.start.getY(),pointer.end.getX(),pointer.end.getY());
            g.setLineDashes();
            Point2D direction = pointer.end.subtract(pointer.start).normalize();
            Point2D base = pointer.end.subtract(direction.multiply(7));
            Point2D side = new Point2D(-direction.getY(),direction.getX()).multiply(3.5);
            g.strokeLine(base.getX()+side.getX(),base.getY()+side.getY(),pointer.end.getX(),pointer.end.getY());
            g.strokeLine(base.getX()-side.getX(),base.getY()-side.getY(),pointer.end.getX(),pointer.end.getY());
        }
        g.restore();
    }

    static void drawBadge(GraphicsContext g, Layout layout) {
        if (layout == null || layout.badge == null) return;
        Rectangle2D box = layout.badge;
        g.save();
        g.setGlobalAlpha(layout.opacity);
        g.setFill(Color.web("#FAFAFC"));
        g.fillRoundRect(box.getMinX(),box.getMinY(),box.getWidth(),box.getHeight(),10,10);
        g.setStroke(Color.web("#D9D9DF"));
        g.setLineWidth(1);
        g.strokeRoundRect(box.getMinX(),box.getMinY(),box.getWidth(),box.getHeight(),10,10);
        g.setFont(LABEL_FONT);
        g.setFill(INK);
        g.fillText(layout.label,box.getMinX()+8,box.getMinY()+15);
        g.restore();
    }

    private static String shorten(String text,int limit) {
        return text.codePointCount(0,text.length()) > limit
            ? text.substring(0,text.offsetByCodePoints(0,limit-1))+"…" : text;
    }

    private static double clamp(double value,double minimum,double maximum) {
        return Math.max(minimum,Math.min(value,maximum));
    }
}
