package blueobjects.ui;

import javafx.scene.shape.Rectangle;

/** A bar grows toward the current message, then continues below it if the call stays open. */
final class SequenceActivation extends Rectangle {
    private final double previousHeight;
    private final double messageHeight;
    private final double finalHeight;
    private final boolean open;

    SequenceActivation(double x, double start, double previousEnd, double messageY, double end, boolean open) {
        super(x - 5, start, 10, 0);
        finalHeight = Math.max(12, end - start);
        previousHeight = Math.clamp(previousEnd - start, 0, finalHeight);
        messageHeight = Math.clamp(messageY - start, previousHeight, finalHeight);
        this.open = open;
    }

    void show(double approach, double arrival) {
        double height = previousHeight + approach * (messageHeight - previousHeight)
            + arrival * (finalHeight - messageHeight);
        setHeight(height);
        setVisible(height > 0);
        boolean dashed = open || arrival < 1;
        if (dashed && getStrokeDashArray().isEmpty()) getStrokeDashArray().setAll(4.0, 3.0);
        else if (!dashed) getStrokeDashArray().clear();
    }
}
