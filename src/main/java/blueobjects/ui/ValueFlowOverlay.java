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

/** The badge stays at a fixed offset from the same point that moves along the wire. */
final class ValueFlowOverlay {
    private static final Color INK = Color.web("#1D1D1F");
    private static final Font LABEL_FONT = Font.font("Monospaced", 12);
    private static final int MAX_LABELS = 3;

    enum BadgeSide { ABOVE, LEFT, RIGHT }
    record Layout(Rectangle2D badge, String label, String details, double opacity) {}

    private ValueFlowOverlay() {}

    static Layout layout(Transfer transfer, Point2D point, double width, double height, double progress, BadgeSide side) {
        List<String> labels = new ArrayList<>();
        List<String> details = new ArrayList<>();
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
            double x = switch (side) {
                case ABOVE -> point.getX()-badgeWidth/2;
                case LEFT -> point.getX()-badgeWidth-12;
                case RIGHT -> point.getX()+12;
            };
            double y = point.getY() - (side == BadgeSide.ABOVE ? 34 : 11);
            badge = new Rectangle2D(clamp(x,6,width-badgeWidth-6),clamp(y,6,height-28),badgeWidth,22);
        }

        double opacity = Math.min(1,Math.min(progress/.09,(1-progress)/.14));
        return new Layout(badge,label,String.join("\n",details),Math.max(0,opacity));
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
