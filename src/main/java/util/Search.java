package util;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * A selection that can become a web search (`B104`).
 *
 * <p>Two decisions and nothing else: whether the words on the screen are a query,
 * and the address the browser is given. The row in the menu is the visible half;
 * this is the half that decides whether the row can act, so the same words decide
 * both and a row never dimmed itself for a reason the app disagrees with.
 *
 * <p>A query is the selection's <b>words</b>: every run of whitespace — the newline
 * between two selected lines included — collapses to one space. And a selection is
 * not a query when it has no word or is longer than {@link #MAX_CHARS}: past that
 * the reader meant a file, not a search.
 */
public final class Search {

    private Search() {}

    /** The most characters a selection may have to become a query. */
    public static final int MAX_CHARS = 80;

    /** The engine, fixed here: the address a search row is a promise about. */
    public static final String ENGINE = "https://google.com/search?q=";

    /**
     * Runs of whitespace, read the way the reference reads them: its
     * {@code split_whitespace} uses Unicode's {@code White_Space}, which is exactly
     * what {@code \s} with {@link Pattern#UNICODE_CHARACTER_CLASS} matches. The
     * segments are joined rather than replacing first and stripping after, because
     * {@code String.strip} strips U+001C–U+001F, which the reference keeps inside a
     * word.
     */
    private static final Pattern SPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    /** The selection's words as one query, or {@code null} when it is not one. */
    public static String query(String selection) {
        if (selection == null) return null;
        StringBuilder sb = new StringBuilder(selection.length());
        for (String part : SPACE.split(selection)) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(part);
        }
        if (sb.length() == 0) return null;
        String q = sb.toString();
        if (q.codePointCount(0, q.length()) > MAX_CHARS) return null;
        return q;
    }

    /** The address the browser opens, the term percent-encoded in the query. */
    public static String url(String query) {
        StringBuilder sb = new StringBuilder(ENGINE);
        for (int i = 0; i < query.length(); i++) {
            int cp = query.codePointAt(i);
            if (cp >= 'a' && cp <= 'z' || cp >= 'A' && cp <= 'Z' || cp >= '0' && cp <= '9') {
                sb.append((char) cp);
            } else {
                for (byte b : String.valueOf(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8)) {
                    sb.append('%').append(String.format("%02X", b & 0xFF));
                }
            }
            if (Character.isSupplementaryCodePoint(cp)) i++;
        }
        return sb.toString();
    }
}
