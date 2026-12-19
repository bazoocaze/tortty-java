package ui;

/**
 * The pointer's shade over the chrome (`B100`, Rust `acd767d`): the one answer a
 * tab or a card gives without being pressed.
 *
 * <p>The rule is a <b>crossing</b> and not motion. The question — which button is
 * under the pointer — is asked on every move, and only a changed answer asks for
 * a frame: moving inside one button is the same tint, and moving over anything
 * that is not a button (the strip past the last tab, the grid) is not the chrome's
 * business at all. The divider (`B103`) is the one place where the chrome answers
 * outside a chip or a card, because a bar with no label has nothing else to say:
 * it is asked through this same rule, with the two states as the crossing.
 */
public final class Hover {

    private Hover() {
    }

    /** Nothing the chrome paints is under the pointer. */
    public static final int NONE = -1;

    /**
     * Did the answer move onto a button, off one, or from one to another? Only
     * then does the tint under the pointer owe the eye a new frame.
     */
    public static boolean draws(int was, int now) {
        return was != now && (was != NONE || now != NONE);
    }
}
