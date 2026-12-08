package blueobjects.ui;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

/** World-to-viewport transformation. Retargeting keeps the current view continuous. */
final class DiagramCamera {
    private static final double MIN_ZOOM = .22;
    private static final double MAX_ZOOM = 3;
    private static final double RESPONSE_SECONDS = .21;
    private double scale = 1;
    private double x;
    private double y;
    private double targetScale = 1;
    private double targetX;
    private double targetY;

    double scale() { return scale; }
    double x() { return x; }
    double y() { return y; }

    Point2D toWorld(double screenX, double screenY) {
        return new Point2D((screenX-x)/scale,(screenY-y)/scale);
    }

    Point2D toScreen(Point2D world) {
        return new Point2D(world.getX()*scale+x,world.getY()*scale+y);
    }

    Rectangle2D toScreen(Rectangle2D world) {
        if (world == null) return null;
        return new Rectangle2D(world.getMinX()*scale+x,world.getMinY()*scale+y,
            world.getWidth()*scale,world.getHeight()*scale);
    }

    void reset() {
        scale = targetScale = 1;
        x = targetX = 0;
        y = targetY = 0;
    }

    void stop() {
        targetScale = scale;
        targetX = x;
        targetY = y;
    }

    void pan(double dx, double dy) {
        x += dx;
        y += dy;
        stop();
    }

    void zoomAt(double factor, double atX, double atY) {
        Point2D anchor = toWorld(atX,atY);
        targetScale = clamp(targetScale*factor,MIN_ZOOM,MAX_ZOOM);
        targetX = atX-anchor.getX()*targetScale;
        targetY = atY-anchor.getY()*targetScale;
    }

    void fit(Rectangle2D bounds, double width, double height, double maxZoom) {
        double margin = clamp(Math.min(width,height)*.11,18,70);
        double availableWidth = Math.max(1,width-2*margin);
        double availableHeight = Math.max(1,height-2*margin);
        targetScale = clamp(Math.min(availableWidth/Math.max(1,bounds.getWidth()),
            availableHeight/Math.max(1,bounds.getHeight())),MIN_ZOOM,maxZoom);
        targetX = width/2-(bounds.getMinX()+bounds.getWidth()/2)*targetScale;
        targetY = height/2-(bounds.getMinY()+bounds.getHeight()/2)*targetScale;
    }

    boolean advance(double seconds) {
        if (scale == targetScale && x == targetX && y == targetY) return false;
        double amount = -Math.expm1(-seconds/RESPONSE_SECONDS);
        scale += (targetScale-scale)*amount;
        x += (targetX-x)*amount;
        y += (targetY-y)*amount;
        if (Math.abs(scale-targetScale)<.00025 && Math.abs(x-targetX)<.2 && Math.abs(y-targetY)<.2) {
            scale = targetScale;
            x = targetX;
            y = targetY;
        }
        return true;
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum,Math.min(maximum,value));
    }
}
