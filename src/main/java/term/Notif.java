package term;

/**
 * One notification (`B96`): what the child asked the user to look at.
 *
 * <p>A notification is a **call to come back**, not a payload — the state lives in
 * the terminal's text, and this only answers "what was said". The concept is
 * the one the Rust version formalized: an entry names its {@link Source} (the
 * protocol, because an `id` means nothing outside the source that made it), the
 * {@code id} that lets a program update one thing instead of piling up eight,
 * and a {@link Shade} that is a rendering hint rather than a meaning.
 *
 * <p>{@code title} and {@code body} stay apart because a list wants both and the
 * one-line rendering flattens them ({@link #text()}), and a notification that
 * says nothing at all — the BEL — is still an entry: it is its whole content
 * ({@link #label()}).
 */
public record Notif(Source source, String id, String title, String body, Shade shade) {

    /** Who raised it. The name is also a label, for an entry that carries no text. */
    public enum Source {
        /** The BEL: says nothing, and is one entry per tab whatever rings it. */
        BELL("BEL"),
        /** `OSC 9;4`: the progress form, which speaks only when it reaches a final state. */
        PROGRESS("OSC 9;4"),
        /** `OSC 9;message` (iTerm2): the whole payload is the message. */
        OSC9("OSC 9"),
        /** `OSC 777;notify;title;body` (rxvt/urxvt). */
        OSC777("OSC 777"),
        /** `OSC 99` (kitty): phased, with an id and a lifecycle — the parser is `C`'s work. */
        OSC99("OSC 99"),
        /** `OSC 7501`, the Program Status Protocol — the parser is `C`'s work. */
        OSC7501("OSC 7501"),
        /** `OSC 133;D`: the shell saying how a command ended. */
        OSC133("OSC 133");

        private final String name;

        Source(String name) {
            this.name = name;
        }

        /** How a list says where an entry came from. */
        public String label() {
            return name;
        }
    }

    /** A rendering hint: the list may colour the entry with it. */
    public enum Shade {
        INFO, WARN, ERR;

        /**
         * The shade a report's state wears, kept next to the state table so the
         * two cannot disagree: `error` is red, a wait for the user is yellow.
         */
        public static Shade of(Status.State state) {
            return switch (state) {
                case ERROR -> ERR;
                case BLOCKED, PAUSED -> WARN;
                case DONE, IDLE, WORKING -> INFO;
            };
        }
    }

    /** One line, for a surface that has room for one only. */
    public String text() {
        String t = title == null || title.isEmpty() ? null : title;
        String b = body == null || body.isEmpty() ? null : body;
        if (t != null && b != null) return t + " \u2014 " + b;
        return t != null ? t : (b != null ? b : "");
    }

    /** What a list shows: the text, or — for an entry that says nothing — its source. */
    public String label() {
        String text = text();
        return text.isEmpty() ? source.label() : text;
    }
}
