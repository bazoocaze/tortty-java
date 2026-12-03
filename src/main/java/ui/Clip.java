package ui;

/**
 * A copy that did not land, and who gets told (`B94`, Rust's "a copy that does
 * not land says so, once per kind of ask").
 *
 * <p>A clipboard can be missing for one reason here: the toolkit needs a display
 * to keep one, and a session without one has none — no code in this app can
 * invent it. What the app can do is not stay quiet:
 *
 * <ul>
 *   <li>a copy a <b>chord</b> asked for speaks every time. A key that silently
 *       does nothing is the worse failure, because the owner finds out at the
 *       paste, somewhere else, with the text gone;</li>
 *   <li>a copy <b>nobody asked for</b> — the drag's PRIMARY, or a program's
 *       {@code OSC 52} — says it once per kind. The drag happens on every
 *       selection and a program can ask every second; a box for each would cover
 *       the grid the owner is reading.</li>
 * </ul>
 */
public final class Clip {

    /** Why a copy can fail at all, in the words the owner reads. */
    public static final String GONE =
            "no clipboard in this session: the toolkit needs a display to keep one";

    /** The CLIPBOARD, written because a chord or a menu asked. */
    public static final int ASKED = 0;
    /** The PRIMARY selection, written because a drag ended. */
    public static final int PRIMARY = 1;
    /** The CLIPBOARD, written because a program sent `OSC 52`. */
    public static final int OSC52 = 2;
    /** A paste that found no clipboard at all (not an empty one). */
    public static final int PASTE = 3;

    private static final int KINDS = 4;

    private final boolean[] said = new boolean[KINDS];

    /**
     * Whether this failure should be told now, and remembers it. A chord is
     * always told; the rest once per kind, for the life of the panel.
     */
    public boolean tell(int kind) {
        if (kind == ASKED) return true;
        if (kind < 0 || kind >= KINDS) return false;
        if (said[kind]) return false;
        said[kind] = true;
        return true;
    }

    /** Whether this kind has already spoken — what a test reads. */
    public boolean spoken(int kind) {
        return kind >= 0 && kind < KINDS && said[kind];
    }

    /** Forgets everything, so a test (or a fresh session) starts quiet. */
    public void forget() {
        java.util.Arrays.fill(said, false);
    }
}
