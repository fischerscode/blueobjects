package blueobjects.ui;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** A single route shared by the visible wire and anything animated along it. */
final class ConnectionRoute {
    private static final double PORT_LEAD = 22;
    private static final double[] PORT_LEADS = {PORT_LEAD,42,8,62};

    record Segment(Point2D a, Point2D b, Point2D c, Point2D d) {
        Point2D at(double t) {
            double s = 1-t;
            return a.multiply(s*s*s).add(b.multiply(3*s*s*t)).add(c.multiply(3*s*t*t)).add(d.multiply(t*t*t));
        }

        double length() { return (a.distance(d) + a.distance(b) + b.distance(c) + c.distance(d))/2; }
    }

    record Curve(List<Segment> segments) {
        Curve(Point2D a, Point2D b, Point2D c, Point2D d) {
            this(List.of(new Segment(a,b,c,d)));
        }

        Point2D a() { return segments.getFirst().a(); }
        Point2D d() { return segments.getLast().d(); }
        double length() { return segments.stream().mapToDouble(Segment::length).sum(); }

        Point2D at(double t) {
            if (segments.size()==1) return segments.getFirst().at(t);
            double distance = t * length();
            for (Segment segment : segments) {
                double length = segment.length();
                if (distance <= length && length > 0) return segment.at(distance/length);
                distance -= length;
            }
            return d();
        }
    }

    private ConnectionRoute() {}

    static Point2D outsideCards(Point2D point, List<Rectangle2D> cards) {
        if (cards.stream().noneMatch(card -> touchesMarker(point,card))) return point;
        Point2D nearest = point;
        double distance = Double.POSITIVE_INFINITY;
        for (Rectangle2D card : cards) {
            for (Point2D candidate : List.of(
                    new Point2D(card.getMinX()-9,point.getY()), new Point2D(card.getMaxX()+9,point.getY()),
                    new Point2D(point.getX(),card.getMinY()-9), new Point2D(point.getX(),card.getMaxY()+9))) {
                double gap = candidate.distance(point);
                if (gap < distance && cards.stream().noneMatch(other -> touchesMarker(candidate,other))) {
                    nearest = candidate;
                    distance = gap;
                }
            }
        }
        return nearest;
    }

    private static boolean touchesMarker(Point2D point, Rectangle2D card) {
        double margin = 8;
        return point.getX() >= card.getMinX()-margin && point.getX() <= card.getMaxX()+margin
            && point.getY() >= card.getMinY()-margin && point.getY() <= card.getMaxY()+margin;
    }

    static Point2D cardEdge(Rectangle2D card, Point2D point) {
        double halfWidth = card.getWidth()/2, halfHeight = card.getHeight()/2;
        Point2D center = new Point2D(card.getMinX()+halfWidth,card.getMinY()+halfHeight);
        Point2D ray = point.subtract(center);
        double factor = Math.max(Math.abs(ray.getX())/halfWidth,Math.abs(ray.getY())/halfHeight);
        return factor == 0 ? center.add(0,-halfHeight) : center.add(ray.multiply(1/factor));
    }

    static Curve between(Point2D start, Point2D end, List<Rectangle2D> cards) {
        if (cards.stream().anyMatch(card -> card.contains(start) || card.contains(end))) return null;
        if (clears(start,end,cards)) return new Curve(List.of(line(start,end)));
        List<Point2D> route = detour(start,end,end,cards);
        return route == null ? null : fitCorners(route,cards);
    }

    /** A floating marker can reach any side of a card. Reserve space outside it for the arrowhead. */
    static Curve toCard(Point2D start, Rectangle2D target, List<Rectangle2D> cards, RouteSpacing spacing) {
        if (target.contains(start) || cards.stream().anyMatch(card -> card.contains(start))) return null;
        List<Rectangle2D> corridor = new ArrayList<>(cards.stream().filter(card -> !card.equals(target)).toList());
        List<Rectangle2D> obstacles = List.copyOf(corridor);
        Point2D direct = cardEdge(target,start);
        Curve straight = new Curve(List.of(line(start,direct)));
        if (clears(start,direct,obstacles) && spacing.cost(straight) < 12) return straight;
        var choice = spacing.new Choice();
        choice.offer(straight,0,obstacles);

        corridor.add(inset(target));
        double x = clamp(start.getX(),target.getMinX()+12,target.getMaxX()-12);
        double y = clamp(start.getY(),target.getMinY()+12,target.getMaxY()-12);
        for (Point2D end : List.of(new Point2D(target.getMinX(),y),new Point2D(target.getMaxX(),y),
                new Point2D(x,target.getMinY()),new Point2D(x,target.getMaxY()))) {
            Point2D approach = end.add(end.getX()==target.getMinX() ? -14 : end.getX()==target.getMaxX() ? 14 : 0,
                end.getY()==target.getMinY() ? -14 : end.getY()==target.getMaxY() ? 14 : 0);
            if (clears(start,approach,corridor))
                choice.offer(fitCorners(List.of(start,approach,end),corridor),16,corridor);
            else {
                List<Point2D> route = detour(start,approach,end,corridor);
                if (route != null) choice.offer(fitCorners(route,corridor),16,corridor);
            }
        }
        return choice.best();
    }

    static Rectangle2D inset(Rectangle2D card) {
        return new Rectangle2D(card.getMinX()+.5,card.getMinY()+.5,card.getWidth()-1,card.getHeight()-1);
    }

    private static List<Point2D> detour(Point2D start, Point2D approach, Point2D end, List<Rectangle2D> cards) {
        List<Double> xs = new ArrayList<>(List.of(start.getX(),approach.getX()));
        List<Double> ys = new ArrayList<>(List.of(start.getY(),approach.getY()));
        for (Rectangle2D card : cards) {
            xs.add(card.getMinX()-14); xs.add(card.getMaxX()+14);
            ys.add(card.getMinY()-14); ys.add(card.getMaxY()+14);
        }
        List<Point2D> best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (double lane : xs) {
            List<Point2D> route = List.of(start,new Point2D(lane,start.getY()),new Point2D(lane,approach.getY()),approach,end);
            double length = length(route);
            if (length < distance && clears(route,cards)) { best = route; distance = length; }
        }
        for (double lane : ys) {
            List<Point2D> route = List.of(start,new Point2D(start.getX(),lane),new Point2D(approach.getX(),lane),approach,end);
            double length = length(route);
            if (length < distance && clears(route,cards)) { best = route; distance = length; }
        }
        return best;
    }

    private static double length(List<Point2D> route) {
        double distance = 0;
        for (int i=1;i<route.size();i++) distance += route.get(i-1).distance(route.get(i));
        return distance;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min,Math.min(max,value));
    }

    static void offerHorizontalLanes(RouteSpacing.Choice choice, Curve direct, double preference,
                                     List<Rectangle2D> cards) {
        Point2D start = direct.a(), end = direct.d();
        double span = end.getX()-start.getX();
        double direction = Math.signum(span);
        choice.offer(direct,preference,cards);
        if (Math.abs(span) < 50) return;
        double center = (start.getY()+end.getY())/2;
        var lanes = new LinkedHashSet<Double>();
        for (double offset : new double[]{0,-22,22,-44,44})
            lanes.add(center+offset);
        double left = Math.min(start.getX(),end.getX()), right = Math.max(start.getX(),end.getX());
        for (Rectangle2D card : cards) {
            if (card.getMaxX() <= left || card.getMinX() >= right) continue;
            for (double margin : new double[]{14,32,50}) {
                lanes.add(card.getMinY()-margin);
                lanes.add(card.getMaxY()+margin);
            }
        }
        // Vary both vertical legs so wires on separate horizontal lanes can also
        // pass each other beside their ports.
        for (double sourceLead : PORT_LEADS) {
            Point2D exit = start.add(direction*sourceLead,0);
            for (double targetLead : PORT_LEADS) {
                if (sourceLead+targetLead >= Math.abs(span)) continue;
                Point2D entrance = end.add(-direction*targetLead,0);
                for (double y : lanes)
                    offerLane(choice,start,end,exit,entrance,y,preference,cards);
                if (sourceLead == PORT_LEAD && targetLead == PORT_LEAD && !choice.needsMoreSpace())
                    return;
            }
        }
    }

    private static void offerLane(RouteSpacing.Choice choice, Point2D start, Point2D end,
                                  Point2D exit, Point2D entrance, double y, double preference,
                                  List<Rectangle2D> cards) {
        List<Point2D> route = List.of(start,exit,new Point2D(exit.getX(),y),
            new Point2D(entrance.getX(),y),entrance,end);
        if (clears(route,cards)) choice.offer(fitCorners(route,cards),preference+20,cards);
    }

    private static Curve fitCorners(List<Point2D> route, List<Rectangle2D> cards) {
        List<Point2D> waypoints = new ArrayList<>();
        for (Point2D point : route) {
            if (waypoints.isEmpty() || !waypoints.getLast().equals(point)) waypoints.add(point);
        }
        Curve rounded = rounded(waypoints);
        if (clears(rounded,cards)) return rounded;
        List<Segment> corners = new ArrayList<>();
        for (int i=1;i<waypoints.size();i++) corners.add(line(waypoints.get(i-1),waypoints.get(i)));
        return new Curve(List.copyOf(corners));
    }

    static boolean clears(Curve route, List<Rectangle2D> cards) {
        for (Segment segment : route.segments()) {
            Point2D from = segment.a();
            for (int i=1;i<=16;i++) {
                Point2D to = segment.at(i/16d);
                if (!clears(from,to,cards)) return false;
                from = to;
            }
        }
        return true;
    }

    private static boolean clears(List<Point2D> route, List<Rectangle2D> cards) {
        for (int i=1;i<route.size();i++) if (!clears(route.get(i-1),route.get(i),cards)) return false;
        return true;
    }

    static boolean clears(Point2D a, Point2D b, List<Rectangle2D> cards) {
        double x = Math.min(a.getX(),b.getX()), y = Math.min(a.getY(),b.getY());
        double w = Math.max(.1,Math.abs(a.getX()-b.getX())), h = Math.max(.1,Math.abs(a.getY()-b.getY()));
        for (Rectangle2D card : cards) if (card.intersects(x,y,w,h)) return false;
        return true;
    }

    private static Curve rounded(List<Point2D> route) {
        List<Segment> segments = new ArrayList<>();
        Point2D start = route.getFirst();
        for (int i=1;i<route.size()-1;i++) {
            Point2D corner = route.get(i);
            Point2D prev = route.get(i-1), next = route.get(i+1);
            double radius = Math.min(12,Math.min(corner.distance(prev),corner.distance(next))/2);
            if (radius == 0) continue;
            Point2D enter = corner.add(prev.subtract(corner).normalize().multiply(radius));
            Point2D leave = corner.add(next.subtract(corner).normalize().multiply(radius));
            segments.add(line(start,enter));
            segments.add(new Segment(enter,enter.interpolate(corner,2d/3),leave.interpolate(corner,2d/3),leave));
            start = leave;
        }
        segments.add(line(start,route.getLast()));
        return new Curve(List.copyOf(segments));
    }

    private static Segment line(Point2D start, Point2D end) {
        return new Segment(start,start.interpolate(end,1d/3),start.interpolate(end,2d/3),end);
    }
}
