package ui;

/**
 * Where a program's progress shows (`B93`, the {@code progress_show} key): in
 * the bar at the foot of the tab and the card, on the label as a percentage, or
 * nowhere at all.
 *
 * <p>The rule is here, apart from the drawing, for one reason: the name of a tab
 * is asked for in four places — the strip, the window title, the sidebar card and
 * the debug socket — and they have to agree even when there is no frame to ask.
 * Progress is a state, not a call: it never marks a tab, and it ends by itself.
 */
public final class Progress {

    private Progress() {
    }

    /** {@code progress_show none}: the progress exists in the term and is not drawn. */
    public static final int NONE = 0;
    /** {@code progress_show title}: the percentage rides on the label. */
    public static final int TITLE = 1;
    /** {@code progress_show bar}: the 2 px bar, the default. */
    public static final int BAR = 2;

    /**
     * The word a state gets when the program gave no measure. The states are
     * `OSC 9;4`'s: 1 working, 2 error, 3 indeterminate (still work, just no
     * number), 4 paused.
     */
    public static String stateWord(int state) {
        return switch (state) {
            case 2 -> "error";
            case 4 -> "paused";
            default -> "working";
        };
    }

    /**
     * What a title carries under {@code progress_show title}: {@code " 42%"} when
     * there is a measure, the state's word when there is not, and nothing at all
     * when the program is not working — a finished job leaves no trace on a name.
     */
    public static String suffix(int state, int pct) {
        if (state == 0) return "";
        if (pct >= 0) return " " + Math.min(100, pct) + "%";
        return " " + stateWord(state);
    }

    /**
     * The label a tab wears, with the badge, the home rule and the suffix
     * together: the room the suffix takes comes out of the title, never out of
     * the suffix, because `42%` cut is not a progress report.
     *
     * @param title   what the tab is called (already the short form of a path)
     * @param badge   whether the tab is asking for attention
     * @param show    one of {@link #NONE}, {@link #TITLE}, {@link #BAR}
     * @param max     the widest label the strip allows, in characters
     */
    public static String label(String title, boolean badge, int show, int state, int pct, int max) {
        String mark = badge ? "\u2022 " : "";
        String suffix = show == TITLE ? suffix(state, pct) : "";
        if (suffix.isEmpty()) return mark + shorten(title, max);
        int room = Math.max(4, max - suffix.length());
        return mark + shorten(title, room) + suffix;
    }

    /** A title cut to {@code max} characters, with one of them spent on the ellipsis. */
    private static String shorten(String s, int max) {
        if (s.length() <= max) return s;
        return s.substring(0, Math.max(1, max - 1)) + "\u2026";
    }
}
