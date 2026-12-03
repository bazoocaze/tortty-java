package ui;

/**
 * Whose the wheel is (`B94`, Rust `B85`): the history behind the grid, the child
 * in front of it, or nobody.
 *
 * <p>The rule is here, apart from the event, because it has four answers and the
 * order between them is the whole feature:
 *
 * <ul>
 *   <li>on the <b>alternate screen</b> the history is not what the user sees —
 *       a pager covers the transcript — so the wheel never scrolls it. A child
 *       that asked for the mouse gets the wheel as mouse reports; one that did
 *       not (a `less` with no `--mouse`) gets it as <b>arrow keys</b>, xterm's
 *       {@code alternateScroll}, because that is what a pager reads natively;</li>
 *   <li>on the <b>main screen</b> with a history worth scrolling, the wheel is
 *       ours when the child did not ask for it, when Shift asks for ours anyway,
 *       or when the view is already back (the reader wants to come forward);</li>
 *   <li>otherwise it is the child's, if it asked, and nobody's if it did not.</li>
 * </ul>
 *
 * <p>A thumb that cannot move is worse than none, so the scrollbar follows the
 * same first rule: on the alternate screen there is nothing to point at.
 */
public final class Wheel {

    private Wheel() {
    }

    /** Scroll the history behind the grid. */
    public static final int HISTORY = 0;
    /** The child asked for the mouse: send it wheel reports. */
    public static final int CHILD_MOUSE = 1;
    /** The child did not ask for the mouse: send it arrow keys, one per notch. */
    public static final int CHILD_ARROWS = 2;
    /** Nobody wants it: the horizontal wheel, or a child with no history behind. */
    public static final int NOTHING = 3;

    public static int owner(boolean alt, int mouseMode, boolean shift, long viewOff, int history) {
        if (alt) return mouseMode == 0 ? CHILD_ARROWS : CHILD_MOUSE;
        if (history > 0 && (mouseMode == 0 || shift || viewOff > 0)) return HISTORY;
        return mouseMode == 0 ? NOTHING : CHILD_MOUSE;
    }
}
