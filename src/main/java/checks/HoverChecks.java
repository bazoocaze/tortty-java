package checks;

import ui.Chrome;
import ui.Hover;

/**
 * `B100` (Rust `acd767d`): the chrome's answer to the pointer without a press.
 *
 * <p>Two rules, both pure. The <b>body</b> is the bar's face lifted one step
 * toward the inactive ink, and one more step with the pointer on it — the same
 * lift for a tab and a card, and never a palette slot, so a theme moving a slot
 * does not drag the buttons with it. The <b>frame</b> is asked for on a
 * crossing only: motion inside one button is the same tint, and motion over
 * anything that is not a button asks for nothing at all.
 */
public final class HoverChecks {

    private HoverChecks() {
    }

    public static void run(Check c) {
        // ---- the frame follows the crossing, and nothing else
        c.is("the pointer arriving on a button asks for a frame",
                Hover.draws(Hover.NONE, 0));
        c.is("moving from one button to another does too",
                Hover.draws(0, 3));
        c.is("and leaving the chrome takes the tint back off",
                Hover.draws(2, Hover.NONE));
        c.is("motion inside one button is not a frame",
                !Hover.draws(1, 1));
        c.is("and motion with no button under it is nobody's business",
                !Hover.draws(Hover.NONE, Hover.NONE));

        // ---- the body: one step up from the bar, another under the pointer
        int bg = 0x000000; // the default theme's background
        java.awt.Color plain = Chrome.body(bg, false);
        java.awt.Color lit = Chrome.body(bg, true);
        c.is("an inactive button has a body of its own: " + plain,
                plain.getRGB() != bg);
        c.is("the pointer lifts it one more step: " + lit,
                lit.getRed() > plain.getRed());
        // one step is 14% of the way to #7f7f7f: 127 * 0.14 = 18, twice = 33
        c.eq("the first step is 14% of the way to the inactive ink", plain.getRed(), 18);
        c.eq("and the second is 14% of what is left of that distance", lit.getRed(), 33);
        c.is("the body stays between the background and the ink",
                plain.getRed() > bg && lit.getRed() < (Chrome.INK_INACTIVE & 0xFF));
        c.is("the three channels move together for a grey background",
                plain.getRed() == plain.getGreen() && plain.getGreen() == plain.getBlue());
        c.is("the ink is grey and not a palette slot",
                ((Chrome.INK_INACTIVE >> 16) & 0xFF) == ((Chrome.INK_INACTIVE >> 8) & 0xFF)
                        && ((Chrome.INK_INACTIVE >> 8) & 0xFF) == (Chrome.INK_INACTIVE & 0xFF));
    }
}
