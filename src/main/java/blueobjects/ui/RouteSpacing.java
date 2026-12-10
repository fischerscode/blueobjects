package blueobjects.ui;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import blueobjects.ui.ConnectionRoute.Curve;
import blueobjects.ui.ConnectionRoute.Segment;

/** Reserves the space around each routed line for the next lines in the diagram. */
final class RouteSpacing {
    private static final double GAP = 16;
    private final Map<Long, List<Line>> occupied = new HashMap<>();

    void reserve(Curve route) {
        sample(route, (start, end) -> {
            Line line = new Line(start,end.subtract(start));
            int left = cell(Math.min(start.getX(),end.getX())-GAP);
            int right = cell(Math.max(start.getX(),end.getX())+GAP);
            int top = cell(Math.min(start.getY(),end.getY())-GAP);
            int bottom = cell(Math.max(start.getY(),end.getY())+GAP);
            for (int x=left; x<=right; x++) {
                for (int y=top; y<=bottom; y++)
                    occupied.computeIfAbsent(key(x,y),unused -> new ArrayList<>()).add(line);
            }
        });
    }

    double cost(Curve route) {
        return cost(route,0);
    }

    private double cost(Curve route, double sideOffset) {
        if (occupied.isEmpty()) return 0;
        double[] cost = {0};
        sample(route, (start, end) -> {
            Point2D point = start.midpoint(end).add(sideOffset,0);
            List<Line> nearby = occupied.get(key(cell(point.getX()),cell(point.getY())));
            if (nearby == null) return;
            Point2D movement = end.subtract(start);
            double length = movement.magnitude();
            Point2D direction = movement.multiply(1/length);
            double penalty = 0;
            for (Line other : nearby) penalty = Math.max(penalty,other.proximity(point,direction));
            cost[0] += length * penalty * 9;
        });
        return cost[0];
    }

    /** A brief crossing is cheaper than sharing a stretch of line. */
    private record Line(Point2D start, Point2D delta, Point2D direction, double squaredLength) {
        Line(Point2D start, Point2D delta) {
            this(start,delta,delta.normalize(),delta.dotProduct(delta));
        }

        double proximity(Point2D point, Point2D travel) {
            Point2D offset = point.subtract(start);
            double projection = Math.clamp(offset.dotProduct(delta)/squaredLength,0d,1d);
            double gap = offset.subtract(delta.multiply(projection)).magnitude();
            if (gap >= GAP) return 0;
            double parallel = Math.abs(direction.dotProduct(travel));
            return (1-gap/GAP) * (.12 + .88*parallel*parallel);
        }
    }

    @FunctionalInterface
    private interface SampleConsumer {
        void line(Point2D start, Point2D end);
    }

    private static void sample(Curve route, SampleConsumer consumer) {
        for (Segment segment : route.segments()) {
            int count = Math.clamp((int)Math.ceil(segment.length()/8), 1, 128);
            Point2D start = segment.a();
            for (int i=1; i<=count; i++) {
                Point2D end = segment.at((double)i/count);
                if (!start.equals(end)) consumer.line(start,end);
                start = end;
            }
        }
    }

    private static int cell(double coordinate) { return (int)Math.floor(coordinate/(GAP*2)); }

    private static long key(int x, int y) { return ((long)x << 32) | (y & 0xffffffffL); }

    final class Choice {
        private Curve best;
        private double score = Double.POSITIVE_INFINITY;

        void offer(Curve route, double preference, List<Rectangle2D> obstacles) {
            offer(route,preference,obstacles,0);
        }

        void offer(Curve route, double preference, List<Rectangle2D> obstacles, double sideOffset) {
            if (route == null) return;
            double base = route.length()+preference;
            if (base >= score || !ConnectionRoute.clears(route,obstacles)) return;
            double total = base + cost(route);
            if (sideOffset != 0 && total < score) total += .75 * cost(route,sideOffset);
            if (total < score) {
                best = route;
                score = total;
            }
        }

        Curve best() { return best; }

        boolean needsMoreSpace() { return best == null || cost(best) > GAP; }
    }
}
