package blueobjects.ui;

import javafx.geometry.Point2D;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polyline;

import java.util.List;

public final class SequenceArrowTest {
    public static void main(String[] args) {
        SequenceArrow reply = new SequenceArrow(
            List.of(new Point2D(210, 50), new Point2D(110, 50)), Color.GREEN, true);
        Polyline shaft = (Polyline) reply.getChildren().getFirst();
        require(!shaft.getStrokeDashArray().isEmpty(), "A reply keeps its dashed shaft during travel");
        reply.setProgress(0);
        require(!shaft.isVisible() && !reply.getChildren().get(1).isVisible(), "A new arrow starts at the sender");
        reply.setProgress(.3);
        require(packet(reply).isVisible() && packet(reply).getCenterX() == 180, "A reply travels toward the left");
        require(!reply.getChildren().get(1).isVisible(), "The arrow tip appears at arrival");
        reply.setProgress(1);
        require(shaft.getPoints().equals(List.of(210.0, 50.0, 110.0, 50.0))
            && reply.getChildren().get(1).isVisible() && !packet(reply).isVisible(),
            "After arrival the finished arrow remains visible");

        SequenceArrow loop = new SequenceArrow(List.of(new Point2D(20, 10), new Point2D(60, 10),
            new Point2D(60, 30), new Point2D(20, 30)), Color.BLUE, false);
        loop.setProgress(.5);
        require(packet(loop).getCenterX() == 60 && packet(loop).getCenterY() == 20,
            "The packet follows the vertical bend halfway through a self-call");
        loop.setProgress(.8);
        require(packet(loop).getCenterX() == 40 && packet(loop).getCenterY() == 30,
            "The packet continues along the final leg of a self-call");
        System.out.println("PASS: sequence arrow direction, dashed reply, self-call bends, and arrival");
    }

    private static Circle packet(SequenceArrow arrow) { return (Circle) arrow.getChildren().getLast(); }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
