package checks;

import ui.Wheel;

/**
 * `B94`: whose the wheel is. Four answers, and the order between them is the
 * feature — on the alternate screen the history is behind a pager the user is
 * not looking at, so the wheel belongs to the child, as mouse reports if it
 * asked for them and as arrows if it did not.
 */
public final class WheelChecks {

    private WheelChecks() {
    }

    public static void run(Check c) {
        // ---- the alternate screen: never the history
        c.eq("a pager that did not ask for the mouse gets arrows",
                Wheel.owner(true, 0, false, 0, 500), Wheel.CHILD_ARROWS);
        c.eq("and Shift does not take the wheel back while it owns the screen",
                Wheel.owner(true, 0, true, 0, 500), Wheel.CHILD_ARROWS);
        c.eq("a child that asked for the mouse gets mouse reports",
                Wheel.owner(true, 2, false, 0, 500), Wheel.CHILD_MOUSE);
        c.eq("even with a history behind it", Wheel.owner(true, 1, false, 0, 9000), Wheel.CHILD_MOUSE);
        c.eq("a full-screen child with no history at all still gets arrows",
                Wheel.owner(true, 0, false, 0, 0), Wheel.CHILD_ARROWS);

        // ---- the main screen: ours when nobody asked, or when Shift insists
        c.eq("the history scrolls when the child did not ask for the mouse",
                Wheel.owner(false, 0, false, 0, 500), Wheel.HISTORY);
        c.eq("Shift asks for ours over a child that did",
                Wheel.owner(false, 2, true, 0, 500), Wheel.HISTORY);
        c.eq("a reader already back keeps the wheel",
                Wheel.owner(false, 2, false, 40, 500), Wheel.HISTORY);
        c.eq("a child that asked keeps it while the view is live",
                Wheel.owner(false, 2, false, 0, 500), Wheel.CHILD_MOUSE);
        c.eq("no history, no mouse: nothing to do",
                Wheel.owner(false, 0, false, 0, 0), Wheel.NOTHING);
        c.eq("a child that asked gets the wheel even with no history",
                Wheel.owner(false, 1, false, 0, 0), Wheel.CHILD_MOUSE);
        c.eq("and Shift over that child still finds no history to scroll",
                Wheel.owner(false, 1, true, 0, 0), Wheel.CHILD_MOUSE);

        // ---- the four answers are distinct, so a switch cannot confuse them
        c.is("the answers are distinct", Wheel.HISTORY != Wheel.CHILD_MOUSE
                && Wheel.CHILD_MOUSE != Wheel.CHILD_ARROWS
                && Wheel.CHILD_ARROWS != Wheel.NOTHING);
    }
}
