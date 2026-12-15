package blueobjects.ui;

/** Horizontal targets in diagram coordinates, independent of the current magnification. */
final class SequenceViewport {
    private SequenceViewport() {}

    static double reveal(double offset, double width, double left, double right) {
        if (right - left > width) return (left + right - width) / 2;
        return Math.clamp(offset, right - width, left);
    }

    static double follow(double offset, double width, double sender, double receiver,
                         double cardHalfWidth, double labelLeft, double labelRight) {
        double left = Math.min(Math.min(sender, receiver) - cardHalfWidth, labelLeft);
        double right = Math.max(Math.max(sender, receiver) + cardHalfWidth, labelRight);
        if (right - left <= width) return reveal(offset, width, left, right);

        double receiverLeft = receiver - cardHalfWidth;
        double receiverRight = receiver + cardHalfWidth;
        if (width < 2 * cardHalfWidth) return receiver - width / 2;

        left = Math.min(receiverLeft, labelLeft);
        right = Math.max(receiverRight, labelRight);
        double candidate = reveal(offset, width, left, right);
        // Keep the entire receiving card in view even if the message spans many columns.
        return Math.clamp(candidate, receiverRight - width, receiverLeft);
    }
}
