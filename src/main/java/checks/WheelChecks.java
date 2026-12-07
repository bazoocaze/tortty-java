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

        // ---- how much one event is worth (`B100`, Rust `cee1ed4`)
        // the numbers themselves, not the function against its own constant: a
        // detent of 5 would otherwise pass every line below
        c.is("the detent's factor is the D4's three: " + Wheel.DETENT_LINES,
                Wheel.DETENT_LINES == 3.0);
        c.is("and a finger's unit is four: " + Wheel.TOUCHPAD_LINES,
                Wheel.TOUCHPAD_LINES == 4.0);
        c.eq("a detent up pays three lines", Wheel.lines(1.0), Wheel.DETENT_LINES);
        c.eq("and down the same", Wheel.lines(-1.0), -Wheel.DETENT_LINES);
        c.eq("a finger's unit pays four, not three", Wheel.lines(0.5), 2.0);
        c.is("so a finger's unit is worth more than a detent's: "
                + Wheel.lines(0.25) + " vs " + Wheel.lines(1.0),
                Wheel.lines(0.25) > 0.25 * Wheel.DETENT_LINES);
        c.eq("a small travel still accumulates: two quarters of a unit",
                Wheel.lines(0.25) + Wheel.lines(0.25), 2.0);
        c.eq("a swipe of ten units crosses forty lines", Wheel.lines(10.0), 40.0);
        c.eq("and a fraction of 1.0 is a finger, not a detent",
                Wheel.lines(0.999), 0.999 * Wheel.TOUCHPAD_LINES);

        // ---- one detent, not two (`B100`): the press and its release
        c.is("a detent a millisecond after itself is its own twin",
                Wheel.twin(1, 1, 1_000_000L));
        c.is("the same for the other direction", Wheel.twin(-1, -1, 1_000_000L));
        c.is("a second later it is a new click", !Wheel.twin(1, 1, 2_000_000_000L));
        c.is("the opposite direction is never a twin", !Wheel.twin(-1, 1, 1_000_000L));
        c.is("and neither is the first event of all",
                !Wheel.twin(1, 0, 0L));
    }
}
