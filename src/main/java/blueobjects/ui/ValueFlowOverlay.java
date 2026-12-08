package blueobjects.ui;

import blueobjects.protocol.Wire.Transfer;
import blueobjects.protocol.Wire.TransferValue;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;

/** A transient value packet: reference tickets point to a shared identity, not to a copy. */
final class ValueFlowOverlay {
    private static final Color INK = Color.web("#1D1D1F"), MUTED = Color.web("#6E6E73");
    private static final Color REFERENCE = Color.web("#5742A0"), REF_FILL = Color.web("#F1EDFC");
    private static final int ROW = 25, MAX_ROWS = 3;

    record Target(String name, Rectangle2D card) {}
    private record Row(String parameter, String text, long reference) {}
    record Layout(Rectangle2D packet, Rectangle2D original, List<Row> rows,
                  int hidden, int referenceRow, Point2D target, boolean returnValue,
                  boolean docked, Color accent, String details) {}

    private ValueFlowOverlay() {}

    static Layout layout(Transfer transfer, Point2D point, Point2D source, boolean docked,
                         boolean returnValue, double width, double height, Rectangle2D sender,
                         Rectangle2D recipient, List<Rectangle2D> cards, Color accent, LongFunction<Target> targets) {
        if (transfer.isEmpty()) return null;
        List<Row> rows = new ArrayList<>();
        List<String> details = new ArrayList<>();
        for (TransferValue value : transfer.values()) {
            Target target = value.reference() == 0 ? null : targets.apply(value.reference());
            String text = target != null ? target.name : value.text();
            if (rows.size() < MAX_ROWS) rows.add(new Row(value.parameter(), text, value.reference()));
            String label = value.parameter().isEmpty() ? "Rückgabe" : value.parameter();
            details.add(label + ": " + text + (value.reference() != 0 ? " (Referenz)" : ""));
        }
        if (transfer.omitted() > 0) details.add("+" + transfer.omitted() + " weitere Parameter");
        if (transfer.values().stream().anyMatch(value -> value.reference()!=0))
            details.add("Kopiert wird die Referenz, nicht das Objekt.");
        int hidden = transfer.values().size() - rows.size() + transfer.omitted();
        int reference = -1;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).reference != 0) { reference = i; break; }
        }
        double packetW = returnValue ? 156 : 198;
        double packetH = 10 + rows.size()*ROW + (hidden > 0 ? 21 : 0);
        Rectangle2D packet = packet(point, packetW, packetH, width, height, docked ? recipient : null, cards);
        Rectangle2D original = null;
        Point2D pointer = null;
        if (reference >= 0) {
            Row referenceValue = rows.get(reference);
            if (source != null && point.distance(source) >= 18) {
                // The original ticket stays put. If the moving packet passes
                // over it, just wait until the two tickets visually separate.
                Rectangle2D candidate = packet(source,124,26,width,height,sender,cards);
                if (!candidate.intersects(packet)) original = candidate;
            }
            Target actual = targets.apply(referenceValue.reference);
            if (actual != null && !packet.intersects(actual.card)) pointer = closestSide(actual.card, packet);
        }
        return new Layout(packet, original, List.copyOf(rows), hidden, reference, pointer, returnValue,
            docked, accent, String.join("\n",details));
    }

    private static Rectangle2D packet(Point2D p, double w, double h, double width, double height,
                                      Rectangle2D attached, List<Rectangle2D> occupied) {
        List<Rectangle2D> candidates = new ArrayList<>();
        if (attached != null) {
            double right = attached.getMaxX()+12, left = attached.getMinX()-w-12;
            double top = attached.getMinY()-h-10, bottom = attached.getMaxY()+10;
            candidates.add(place(right,p.getY()-h/2,w,h,width,height));
            candidates.add(place(left,p.getY()-h/2,w,h,width,height));
            for (double x : new double[]{p.getX()-w/2, attached.getMinX(), attached.getMaxX()-w}) {
                candidates.add(place(x,top,w,h,width,height));
                candidates.add(place(x,bottom,w,h,width,height));
            }
        }
        for (double x : new double[]{p.getX()+14,p.getX()-w-14,p.getX()-w/2}) {
            candidates.add(place(x,p.getY()-h-10,w,h,width,height));
            candidates.add(place(x,p.getY()+13,w,h,width,height));
        }
        Rectangle2D best = candidates.getFirst();
        double score = Double.POSITIVE_INFINITY;
        for (Rectangle2D box : candidates) {
            double overlap = 0;
            for (Rectangle2D card : occupied) {
                double dx = Math.min(box.getMaxX(),card.getMaxX()+4)-Math.max(box.getMinX(),card.getMinX()-4);
                double dy = Math.min(box.getMaxY(),card.getMaxY()+4)-Math.max(box.getMinY(),card.getMinY()-4);
                if (dx > 0 && dy > 0) overlap += dx*dy;
            }
            double distance = p.distance(box.getMinX()+w/2,box.getMinY()+h/2);
            double candidate = 3*overlap+distance;
            if (candidate < score) { score = candidate; best = box; }
        }
        return best;
    }

    private static Rectangle2D place(double x, double y, double w, double h, double width, double height) {
        return new Rectangle2D(Math.max(8,Math.min(x,width-w-8)),
            Math.max(8,Math.min(y,height-h-8)),w,h);
    }

    private static Point2D closestSide(Rectangle2D rect, Rectangle2D packet) {
        double x = packet.getMinX()+packet.getWidth()/2, y = packet.getMinY()+packet.getHeight()/2;
        double cx = Math.max(rect.getMinX()+13, Math.min(x,rect.getMaxX()-13));
        double cy = Math.max(rect.getMinY()+13, Math.min(y,rect.getMaxY()-13));
        Point2D best = new Point2D(rect.getMinX(),cy);
        for (Point2D point : new Point2D[]{new Point2D(rect.getMaxX(),cy),
                new Point2D(cx,rect.getMinY()),new Point2D(cx,rect.getMaxY())}) {
            if (point.distance(x,y)<best.distance(x,y)) best=point;
        }
        return best;
    }

    static void drawTether(GraphicsContext g, Layout layout) {
        if (layout == null || layout.target == null) return;
        Rectangle2D packet = layout.packet;
        double x = layout.target.getX() < packet.getMinX()+packet.getWidth()/2 ? packet.getMinX() : packet.getMaxX();
        double y = packet.getMinY()+5+(layout.referenceRow+.5)*ROW;
        g.save();
        g.setStroke(REFERENCE); g.setLineWidth(1.6); g.setLineDashes(2.5,4);
        g.beginPath(); g.moveTo(x,y);
        g.quadraticCurveTo((x+layout.target.getX())/2,y,layout.target.getX(),layout.target.getY());
        g.stroke(); g.restore();
    }

    static void drawPackets(GraphicsContext g, Layout layout) {
        if (layout == null) return;
        g.save();
        if (layout.target != null) {
            double x=layout.target.getX(),y=layout.target.getY();
            g.setFill(Color.WHITE); g.fillOval(x-5,y-5,10,10);
            g.setStroke(REFERENCE); g.setLineWidth(1.8); g.strokeOval(x-5,y-5,10,10);
        }
        if (layout.original != null) {
            Rectangle2D box=layout.original;
            g.setFill(REF_FILL); g.fillRoundRect(box.getMinX(),box.getMinY(),box.getWidth(),box.getHeight(),12,12);
            g.setStroke(REFERENCE); g.setLineWidth(1); g.strokeRoundRect(box.getMinX(),box.getMinY(),box.getWidth(),box.getHeight(),12,12);
            chain(g,box.getMinX()+14,box.getMinY()+13);
            g.setFill(REFERENCE); g.setFont(Font.font("System",FontWeight.SEMI_BOLD,12));
            g.fillText(shortText(layout.rows.get(layout.referenceRow).text,16),box.getMinX()+27,box.getMinY()+17,90);
        }
        Rectangle2D box=layout.packet;
        double x=box.getMinX(),y=box.getMinY(),w=box.getWidth(),h=box.getHeight();
        g.setFill(Color.WHITE); g.fillRoundRect(x,y,w,h,13,13);
        g.setStroke(layout.accent); g.setLineWidth(layout.docked ? 2 : 1.4);
        g.strokeRoundRect(x,y,w,h,13,13);

        for (int i=0; i<layout.rows.size(); i++) {
            Row row=layout.rows.get(i);
            double ry=y+5+i*ROW;
            boolean ref=row.reference!=0;
            if (ref) {
                g.setFill(REF_FILL); g.fillRoundRect(x+4,ry+1,w-8,ROW-2,8,8);
            }
            if (layout.returnValue) returnArrow(g,x+15,ry+ROW/2,layout.accent);
            else {
                g.setFill(MUTED); g.setFont(Font.font("System",13));
                g.fillText(shortText(row.parameter,13),x+10,ry+17,80);
            }
            double textRight=x+w-10;
            if (ref) {
                chain(g,layout.returnValue ? x+37 : x+98,ry+ROW/2);
            }
            g.setTextAlign(TextAlignment.RIGHT);
            g.setFill(ref ? REFERENCE : INK);
            g.setFont(Font.font(ref ? "System" : "Monospaced",FontWeight.SEMI_BOLD,13));
            g.fillText(shortText(row.text,ref ? 15 : 17),textRight,ry+17,
                layout.returnValue ? w-54 : ref ? w-119 : w-99);
            g.setTextAlign(TextAlignment.LEFT);
        }
        if (layout.hidden > 0) {
            g.setFill(MUTED); g.setFont(Font.font("System",12));
            g.fillText("+"+layout.hidden,x+10,y+h-9);
        }
        g.restore();
    }

    private static String shortText(String s, int maximum) {
        int count=s.codePointCount(0,s.length());
        return count>maximum ? s.substring(0,s.offsetByCodePoints(0,maximum-1))+"…" : s;
    }

    private static void chain(GraphicsContext g, double x, double y) {
        g.save(); g.translate(x,y); g.rotate(-32);
        g.setStroke(REFERENCE); g.setLineWidth(1.45);
        g.strokeRoundRect(-7,-3.3,7,6.6,5,5);
        g.strokeRoundRect(0,-3.3,7,6.6,5,5);
        g.restore();
    }

    private static void returnArrow(GraphicsContext g, double x, double y, Color color) {
        g.setStroke(color); g.setLineWidth(1.6);
        g.beginPath(); g.moveTo(x+7,y-5); g.lineTo(x+7,y-1);
        g.quadraticCurveTo(x+7,y+3,x+3,y+3); g.lineTo(x-6,y+3); g.stroke();
        g.strokeLine(x-6,y+3,x-2,y-1); g.strokeLine(x-6,y+3,x-2,y+7);
    }
}
