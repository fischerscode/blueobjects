package blueobjects.ui;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

import java.util.ArrayList;
import java.util.List;

/** A single route shared by the visible wire and anything animated along it. */
final class ConnectionRoute {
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

        Point2D at(double t) {
            if (segments.size()==1) return segments.getFirst().at(t);
            double distance = t * segments.stream().mapToDouble(Segment::length).sum();
            for (Segment segment : segments) {
                double length = segment.length();
                if (distance <= length && length > 0) return segment.at(distance/length);
                distance -= length;
            }
            return d();
        }
    }

    private ConnectionRoute() {}

    static Curve aroundCards(Curve direct, List<Rectangle2D> cards) {
        Point2D start = direct.a(), end = direct.d();
        double direction = Math.signum(end.getX()-start.getX());
        if (cards.isEmpty() || Math.abs(end.getX()-start.getX()) < 50 || clears(direct,cards)) return direct;

        Point2D exit = start.add(direction*22,0), entrance = end.add(-direction*22,0);
        List<Point2D> best = null;
        double bestLength = Double.POSITIVE_INFINITY;
        double spacing = 14 + Math.floorMod(Math.round(start.getY()),3)*4;
        for (Rectangle2D card : cards) {
            for (double y : new double[]{card.getMinY()-spacing,card.getMaxY()+spacing}) {
                List<Point2D> route = List.of(start,exit,new Point2D(exit.getX(),y),
                    new Point2D(entrance.getX(),y),entrance,end);
                double length = Math.abs(y-start.getY()) + Math.abs(y-end.getY());
                if (length < bestLength && clears(route,cards)) {
                    best = route;
                    bestLength = length;
                }
            }
        }
        if (best == null) return direct;
        Curve rounded = rounded(best);
        if (clears(rounded,cards)) return rounded;
        List<Segment> corners = new ArrayList<>();
        for (int i=1;i<best.size();i++) corners.add(line(best.get(i-1),best.get(i)));
        return new Curve(List.copyOf(corners));
    }

    private static boolean clears(Curve route, List<Rectangle2D> cards) {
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

    private static boolean clears(Point2D a, Point2D b, List<Rectangle2D> cards) {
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
