package ui;

/**
 * What an arrival becomes (`B96`): the app's half of the notification model.
 *
 * <p>Progress is state and never asks; a notification is a **call**, and the call
 * has two lifetimes decided by one question — is the user looking at this tab?
 * If they are, the call is an echo (the toast, the label's mark fading): it says
 * what just happened and goes away. If they are not, it is a demand: the tab keeps a
 * dot, and the workspace's card gains one when the tab is not on screen (the
 * asking we can do inside our own window — the Rust version asks the window
 * manager instead, which the JDK cannot do; `B86`).
 *
 * <p>The rule is one pure function per question so it can be checked without a
 * window.
 */
public final class Attention {

    private Attention() {
    }

    /** Bell modes, as `config` reads them: no bell, a mark, a beep. */
    public static final int NONE = 0;
    public static final int VISUAL = 1;
    public static final int AUDIBLE = 2;

    /**
     * Is the arrival being looked at? The one question the whole rule turns on: the
     * tab is in front **and** the window has the focus. A tab in front of a window
     * behind another application is not being looked at, whatever the tab strip
     * says.
     */
    public static boolean looked(boolean front, boolean windowActive) {
        return front && windowActive;
    }

    /**
     * Does the arrival leave the dot? Only when nobody is looking — a dot on what
     * the user is watching would ask for what they already have, and would be a lie
     * to tell the workspace's card.
     */
    public static boolean marks(boolean front, boolean windowActive) {
        return !looked(front, windowActive);
    }

    /**
     * Does the arrival echo where the user is looking — the toast, and the label's
     * mark fading? An echo is the telling: it also settles the entry, so nothing is
     * left asking afterwards.
     */
    public static boolean echoes(boolean front, boolean windowActive) {
        return looked(front, windowActive);
    }

    /**
     * Does the **workspace's card** ask? The card is the workspace's own signal, so
     * it turns on the workspace, not on the tab: it speaks when there is something
     * pending and the user is not looking at that workspace — either because it is
     * not the one in front, or because the window has lost the desktop's focus.
     * A card that lit for a tab of the workspace the user is sitting in would be
     * asking for what the tab's own mark already says.
     */
    public static boolean card(boolean workspaceInFront, boolean windowActive, boolean pending) {
        return pending && !(workspaceInFront && windowActive);
    }

    /** The mark is not drawn. */
    public static final int MARK_NONE = 0;
    /** The mark waits for a visit: the arrival happened where nobody was looking. */
    public static final int MARK_UNTIL_VISIT = 1;
    /** The mark echoes: it was seen, and it goes away by itself. */
    public static final int MARK_FADING = 2;

    /**
     * Which mark a tab wears now. One drawing, two lifetimes — the arrival's and the
     * visit's: a demand stays until it is looked at, and an echo fades. This is
     * Rust's `Mark` (`app.rs:94`), kept here so the rule is checked without a frame.
     */
    public static int mark(boolean badge, long echoUntil, long now) {
        if (badge) return MARK_UNTIL_VISIT;
        return now < echoUntil ? MARK_FADING : MARK_NONE;
    }

    /**
     * Does the bell only make a sound? Then it makes one **wherever the tab is**:
     * a sound is not a call, so presence has nothing to say about it (Rust's own
     * rule — `pump(Bell::Audible, watching)` gives `beeps == 1`, no mark and no
     * entry), and a bell that rings while the tab is watched still rings.
     */
    public static boolean beeps(int bellMode) {
        return bellMode == AUDIBLE;
    }

    /**
     * Does the bell put an entry in the list at all? A `visual` bell does — that is
     * what makes it markable; an `audible` one only beeps, and `none` does neither
     * (`B96`: the bell is a source like any other, or it is nothing).
     */
    public static boolean notifies(int bellMode) {
        return bellMode == VISUAL;
    }
}
