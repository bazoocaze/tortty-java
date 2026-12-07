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
 * <p>How much of the history one event is worth is the other half of the rule
 * ({@link #lines}): a detent pays {@link #DETENT_LINES} and a finger pays
 * {@link #TOUCHPAD_LINES} per unit of travel.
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

    /**
     * Lines of history a wheel detent is worth — the D4's factor, which also
     * matches xterm. A detent reaches the app twice, press and release ~1 ms
     * apart, and the caller drops the second ({@link #twin}): a real wheel click
     * that paid both was six lines, which is Rust's own finding (`B86`).
     */
    public static final double DETENT_LINES = 3.0;

    /**
     * Lines of history one unit of <b>touchpad</b> travel is worth (`B100`, Rust
     * `cee1ed4`): a finger reports fractions of a unit, never the exact ±1 of a
     * detent, and a swipe has to cross the grid the way it crosses a page. The
     * owner measured the family band at 150–250 lines per swipe with 3 and 4
     * inside it; 4 is the one that felt right. Because the caller accumulates in
     * lines, a small movement still reaches one line.
     */
    public static final double TOUCHPAD_LINES = 4.0;

    /** How close two events must be to be one detent's press and release. */
    public static final long TWIN_NANOS = 10_000_000L;

    /**
     * Is this event the twin of the one just before it? A detent arrives as a
     * press and a release in the same direction, ~1 ms apart, and every path that
     * counts notches has to see one — the child's arrows, the strip's cycle, the
     * column's walk and the history alike. X11 on JDK 21 answered one event per
     * click to the history when this was measured, so the guard costs nothing
     * there and still saves the double where the twin does arrive.
     */
    public static boolean twin(int dir, int lastDir, long sinceNanos) {
        return dir == lastDir && sinceNanos < TWIN_NANOS;
    }

    /**
     * Lines of history one wheel event is worth, before the caller's whole-line
     * rounding. An exact ±1 is the detent — X11 turns the wheel's buttons into
     * exactly that, and a touchpad never lands there.
     */
    public static double lines(double raw) {
        return Math.abs(raw) == 1.0 ? raw * DETENT_LINES : raw * TOUCHPAD_LINES;
    }
}
