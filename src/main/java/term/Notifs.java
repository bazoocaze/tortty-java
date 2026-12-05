package term;

/**
 * The notifications of one terminal, newest at the front (`B96`).
 *
 * <p>Bounded ({@link #LIST_MAX}) and keyed by {@code (source, id)}: a program that
 * updates one thing in a loop occupies **one** entry, not eight — and the same
 * {@code id} under another source is another notification, because `i=1` from
 * `OSC 99` means nothing to `id=1` from `OSC 7501`.
 *
 * <p>The list is where the text waits. The mark on the tab says "come back"; it
 * lives while there are entries, and the tab's visit retires them — which is the
 * whole of the "a notification is a call" rule.
 */
public final class Notifs {

    /** Entries kept per terminal: the oldest pays for the newest. */
    public static final int LIST_MAX = 8;
    /** One field of one entry (`title` or `body`), after cleaning. */
    public static final int FIELD_MAX = 512;

    private final java.util.ArrayDeque<Notif> entries = new java.util.ArrayDeque<>();

    /**
     * Pushes one notification, replacing the entry with the same
     * {@code (source, id)} — and moving it to the front, because the newest
     * position is the one that counts as "last".
     *
     * <p>Both free fields are cleaned (control characters out, each capped at
     * {@link #FIELD_MAX}, an empty one becomes null). {@code false} means there
     * was nothing to keep — a message of control characters only — and the caller
     * must not count it as an event.
     */
    public boolean push(Notif.Source source, String id, String title, String body, Notif.Shade shade) {
        String key = clean(id);
        String t = clean(title);
        String b = clean(body);
        // `OSC 9` has no title and no id; the BEL has neither. An entry that says
        // nothing at all is still an entry: it is the BEL's whole content.
        if (t == null && b == null && source != Notif.Source.BELL) return false;
        if (key != null) {
            entries.removeIf(e -> e.source() == source && key.equals(e.id()));
        } else if (source == Notif.Source.BELL) {
            // the BEL has no id and always says the same thing ("nothing"): one
            // entry per tab, the newest bell
            entries.removeIf(e -> e.source() == Notif.Source.BELL);
        }
        while (entries.size() >= LIST_MAX) entries.removeLast();
        entries.addFirst(new Notif(source, key, t, b, shade));
        return true;
    }

    /** Pushes an already-built notification. */
    public boolean push(Notif n) {
        return push(n.source(), n.id(), n.title(), n.body(), n.shade());
    }

    /** The entries, newest first: the first one is what the tab's mark is about. */
    public java.util.List<Notif> entries() {
        return java.util.List.copyOf(entries);
    }

    /** The newest entry, or null when the list is empty. */
    public Notif newest() {
        return entries.peekFirst();
    }

    /** The newest entry's text, or an empty string. */
    public String newestText() {
        Notif n = entries.peekFirst();
        return n == null ? "" : n.text();
    }

    /**
     * Retires the entry with this {@code (source, id)} — the `OSC 99` `p=close` —
     * and says whether there was one (a close of an absent id is ignored).
     */
    public boolean remove(Notif.Source source, String id) {
        return entries.removeIf(e -> e.source() == source && java.util.Objects.equals(id, e.id()));
    }

    /** Drops the entry an arrival left, by identity: the same object the list holds. */
    public boolean drop(Notif n) {
        return n != null && entries.remove(n);
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public void clear() {
        entries.clear();
    }

    /** A free field from the child: control characters out, cap, empty becomes null. */
    static String clean(String text) {
        if (text == null) return null;
        StringBuilder sb = new StringBuilder(Math.min(text.length(), FIELD_MAX));
        for (int i = 0; i < text.length() && sb.length() < FIELD_MAX; i++) {
            char c = text.charAt(i);
            if (!Character.isISOControl(c)) sb.append(c);
        }
        String out = sb.toString().trim();
        return out.isEmpty() ? null : out;
    }
}
