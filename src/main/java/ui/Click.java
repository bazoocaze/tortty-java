package ui;

import java.awt.event.MouseEvent;

/**
 * Who owns a press while a child holds the mouse (`B99`, Rust `042c53c`/`B88`).
 *
 * <p>{@code Shift} is the escape every other terminal gives: it takes every
 * button back — the selection on Left, the menu on Right, the paste on Middle.
 * {@code Alt} is the same escape on Left alone, where it also draws the block
 * (`B5`), which is why it does not take the menu or the paste. The wheel is not
 * here: it stays the child's, shift or not. With no child tracking the mouse
 * there is nothing to escape from, and every press is ours.
 *
 * <p>Pure, so the rule is checkable without a window: the alternative is a
 * synthetic `MouseEvent`, which waits on an event queue nobody pumps.
 */
public final class Click {

    private Click() {}

    public static boolean ours(int button, boolean shift, boolean alt, boolean childTracks) {
        if (!childTracks) return true;
        return shift || (alt && button == MouseEvent.BUTTON1);
    }
}
