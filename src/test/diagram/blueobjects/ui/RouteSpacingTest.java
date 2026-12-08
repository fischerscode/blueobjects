package blueobjects.ui;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

import java.util.List;

import blueobjects.ui.ConnectionRoute.Curve;

public final class RouteSpacingTest {
    public static void main(String[] args) {
        RouteSpacing spacing = new RouteSpacing();
        Curve occupied = line(0,0,180,0);
        spacing.reserve(occupied);
        double parallel = spacing.cost(line(180,7,0,7));
        check(parallel > spacing.cost(line(90,-85,90,85)) * 10,
            "parallel lines in opposite directions should cost more than a crossing");
        check(spacing.cost(line(0,18,180,18)) == 0, "a free lane should have no spacing penalty");

        var choice = spacing.new Choice();
        List<Rectangle2D> obstacles = List.of(new Rectangle2D(65,-45,50,54));
        ConnectionRoute.offerHorizontalLanes(choice,occupied,0,obstacles);
        Curve separated = choice.best();
        check(separated != null && ConnectionRoute.clears(separated,obstacles),
            "the available lane must go around the object");
        check(separated.a().equals(occupied.a()) && separated.d().equals(occupied.d()),
            "spacing must preserve both endpoints when the ports are fixed");
        check(separated.at(.5).getY() >= 16 && spacing.cost(separated) < parallel,
            "the route should leave the shared line away from the ports");

        Rectangle2D target = new Rectangle2D(180,-40,100,80);
        Curve tether = ConnectionRoute.toCard(new Point2D(0,0),target,List.of(target),spacing);
        check(tether != null && tether.d().getY()!=0 && spacing.cost(tether) < parallel,
            "a temporary reference should seek space away from a reserved route");
        System.out.println("PASS: route spacing, crossings, obstacle avoidance and floating references");
    }

    private static Curve line(double x1, double y1, double x2, double y2) {
        Point2D start = new Point2D(x1,y1), end = new Point2D(x2,y2);
        return new Curve(start,start.interpolate(end,1d/3),start.interpolate(end,2d/3),end);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
