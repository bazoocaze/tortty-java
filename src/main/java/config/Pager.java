package config;

/**
 * The pager a viewer tab runs (`B95`), and whether its dump may carry colour —
 * the pair is one decision, as in the Rust version:
 *
 * <ul>
 *   <li>{@code $PAGER} <b>unset</b> — we pick {@code less -R} and the dump keeps
 *       {@code SGR} ({@code -R}, never {@code -r}: attributes pass, cursor
 *       control never does);</li>
 *   <li>{@code $PAGER} <b>set</b> — the owner of the variable chose, so it is
 *       used as it is and the dump goes <b>plain text</b>: a pager we did not
 *       pick may not speak {@code SGR}, and escapes in a plain pager are soup
 *       that breaks its search.</li>
 * </ul>
 *
 * <p>Pure: the environment arrives as an argument, like {@link Editor}, so the
 * decision is checked without a process around it.
 */
public final class Pager {

    private Pager() {}

    /** What a viewer tab runs, and what its dump may carry. */
    public record Choice(String cmd, boolean colours) {

        /** The command line for a tab: the pager, and the file it reads. */
        public String command(java.nio.file.Path path) {
            return cmd + " " + util.ShellQuote.quote(path.toString());
        }
    }

    /** The choice this environment names — never empty. */
    public static Choice of(String pager) {
        if (pager != null && !pager.isBlank()) return new Choice(pager.trim(), false);
        return new Choice("less -R", true);
    }
}
