package blueobjects.ui;

import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Shape;

import java.util.ArrayList;
import java.util.List;

/** A sequence message travels along its actual route, including self-call bends. */
final class SequenceArrow extends Group {
    private final List<Point2D> route;
    private final double length;
    private final Polyline shaft = new Polyline();
    private final Shape tip;
    private final Circle packet;
    private double progress = -1;

    SequenceArrow(List<Point2D> route, Color color, boolean dashed) {
        this.route = route;
        double distance = 0;
        for (int i = 1; i < route.size(); i++) distance += route.get(i - 1).distance(route.get(i));
        length = distance;

        shaft.setStroke(color);
        shaft.setStrokeWidth(1.7);
        Point2D end = route.getLast();
        double back = end.getX() - 8 * Math.signum(end.getX() - route.get(route.size() - 2).getX());
        if (dashed) {
            shaft.getStrokeDashArray().setAll(5.0, 4.0);
            tip = new Polyline(back, end.getY() - 4, end.getX(), end.getY(), back, end.getY() + 4);
            tip.setStroke(color);
            tip.setStrokeWidth(1.7);
        } else {
            tip = new Polygon(end.getX(), end.getY(), back, end.getY() - 4.5, back, end.getY() + 4.5);
            tip.setFill(color);
        }
        packet = new Circle(3.6, color);
        packet.setStroke(Color.WHITE);
        packet.setStrokeWidth(1);
        getChildren().addAll(shaft, tip, packet);
    }

    void setProgress(double next) {
        if (next == progress) return;
        progress = next;
        double remaining = length * next;
        Point2D end = route.getFirst();
        List<Double> points = new ArrayList<>(2 * route.size());
        points.add(end.getX());
        points.add(end.getY());
        for (int i = 1; i < route.size(); i++) {
            Point2D at = route.get(i - 1);
            Point2D target = route.get(i);
            double distance = at.distance(target);
            boolean full = remaining >= distance || next == 1;
            end = full ? target : at.interpolate(target, remaining / distance);
            points.add(end.getX());
            points.add(end.getY());
            if (!full) break;
            remaining -= distance;
        }
        shaft.getPoints().setAll(points);
        shaft.setVisible(next > 0);
        tip.setVisible(next == 1);
        packet.setVisible(next > 0 && next < 1);
        packet.setCenterX(end.getX());
        packet.setCenterY(end.getY());
    }
}
