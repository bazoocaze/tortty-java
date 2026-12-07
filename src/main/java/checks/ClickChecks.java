package checks;

import java.awt.event.MouseEvent;
import ui.Click;

/**
 * `B99`: who owns a press while a child holds the mouse (Rust `B88`). The table
 * is Rust's own test, plus the case Java has and Rust does not — a child that
 * never asked for the mouse leaves every button to us.
 */
public final class ClickChecks {

    private ClickChecks() {
    }

    public static void run(Check c) {
        theTable(c);
    }

    private static void theTable(Check c) {
        int left = MouseEvent.BUTTON1, middle = MouseEvent.BUTTON2, right = MouseEvent.BUTTON3;
        c.is("with the child tracking, a bare left press is its",
                !Click.ours(left, false, false, true));
        c.is("and so are the other two", !Click.ours(middle, false, false, true)
                && !Click.ours(right, false, false, true));

        c.is("Shift takes the left press back", Click.ours(left, true, false, true));
        c.is("Shift takes the menu back", Click.ours(right, true, false, true));
        c.is("Shift takes the paste back", Click.ours(middle, true, false, true));

        c.is("Alt draws a block, so the left press is ours", Click.ours(left, false, true, true));
        c.is("Alt is not the menu's", !Click.ours(right, false, true, true));
        c.is("nor the paste's", !Click.ours(middle, false, true, true));

        c.is("a child that never asked leaves every button to us",
                Click.ours(left, false, false, false) && Click.ours(right, false, false, false)
                        && Click.ours(middle, false, false, false));
    }
}
