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
        checkPortBends(220,-220);
        checkPortBends(-220,220);
        System.out.println("PASS: route spacing, crossings, obstacle avoidance and floating references");
    }

    private static void checkPortBends(double startX, double endX) {
        List<Rectangle2D> obstacles = List.of(new Rectangle2D(-155,-1_000,310,1_100));
        RouteSpacing spacing = new RouteSpacing();
        var firstChoice = spacing.new Choice();
        ConnectionRoute.offerHorizontalLanes(firstChoice,line(startX,12,endX,14),0,obstacles);
        Curve first = firstChoice.best();
        check(first != null, "the first wire needs a route below the obstacle");
        spacing.reserve(first);

        var secondChoice = spacing.new Choice();
        Curve secondDirect = line(startX,40,endX,42);
        ConnectionRoute.offerHorizontalLanes(secondChoice,secondDirect,0,obstacles);
        Curve second = secondChoice.best();
        check(second != null && ConnectionRoute.clears(second,obstacles), "the second route must also clear the obstacle");
        check(second.a().equals(secondDirect.a()) && second.d().equals(secondDirect.d()),
            "moving a bend must keep the original ports");
        for (boolean right : new boolean[]{true,false}) {
            double gap = Math.abs(bendX(first,72,right)-bendX(second,72,right));
            check(gap >= 16, "neighboring bends need separate tracks beside the cards, got " + gap);
        }
    }

    private static double bendX(Curve route, double y, boolean right) {
        return route.segments().stream()
            .filter(segment -> segment.a().getX() == segment.d().getX() && (segment.a().getX() > 0) == right)
            .filter(segment -> Math.min(segment.a().getY(),segment.d().getY()) < y
                && Math.max(segment.a().getY(),segment.d().getY()) > y)
            .findFirst().orElseThrow().a().getX();
    }

    private static Curve line(double x1, double y1, double x2, double y2) {
        Point2D start = new Point2D(x1,y1), end = new Point2D(x2,y2);
        return new Curve(start,start.interpolate(end,1d/3),start.interpolate(end,2d/3),end);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
