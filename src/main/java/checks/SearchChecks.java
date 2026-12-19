package checks;

import util.Search;

/**
 * A selection that can become a web search (`B104`).
 *
 * <p>The menu row is the visible half; this is the half that decides it, so the
 * checks are on the decision and not on the widget: the words collapse to one
 * query, the length that stops being a query, and the address the row promises.
 */
public final class SearchChecks {

    private SearchChecks() {}

    public static void run(Check c) {
        c.eq("the runs between words collapse to one space",
                Search.query("hello   world\nagain"), "hello world again");
        c.eq("the ends of a selection are not a word", Search.query("  one  "), "one");
        c.eq("a selection of nothing is not a query", Search.query("\n \t "), null);
        c.eq("and a selection with no word is not one either", Search.query(null), null);

        // whitespace is Unicode's White_Space, the same set the reference reads
        c.eq("a no-break space is whitespace", Search.query("a\u00A0b"), "a b");
        c.eq("and alone it is no word at all", Search.query("\u00A0"), null);
        c.eq("the next-line separator is whitespace too", Search.query("\u0085"), null);
        c.eq("so is the figure space", Search.query("\u2007"), null);
        c.eq("so is the narrow no-break space", Search.query("\u202F"), null);
        c.eq("so is the ogham space", Search.query("\u1680"), null);
        c.eq("so is the ideographic space", Search.query("\u3000"), null);
        c.eq("runs inside keep the two words", Search.query("one\u3000\u202Ftwo"), "one two");
        c.eq("leading and trailing Unicode space is trimmed", Search.query("\u00A0one\u2007"), "one");
        c.eq("the file separator is not White_Space and stays in the word",
                Search.query("\u001Cone"), "\u001Cone");

        // 80 characters is the edge: at it the row acts, past it the reader meant a file
        String at = "a".repeat(Search.MAX_CHARS);
        c.eq("the longest thing that is still a query", Search.query(at), at);
        c.eq("one character more is not", Search.query("a".repeat(Search.MAX_CHARS + 1)), null);
        c.eq("the count is characters, not the row's width", Search.MAX_CHARS, 80);
        // a wide glyph is one character even when its bytes are four
        c.eq("an emoji is one character in the count", Search.query("🔥".repeat(Search.MAX_CHARS)),
                "🔥".repeat(Search.MAX_CHARS));

        // the address: the engine fixed in the code, the term percent-encoded
        c.eq("the words go to the engine as one term", Search.url("hello world"),
                "https://google.com/search?q=hello%20world");
        c.eq("non-alphanumeric is encoded, a dot is not a letter", Search.url("a.b"),
                "https://google.com/search?q=a%2Eb");
        c.eq("the query keeps its letters as they are", Search.url("abc123"),
                "https://google.com/search?q=abc123");
        c.eq("a name outside ASCII travels as UTF-8", Search.url("café"),
                "https://google.com/search?q=caf%C3%A9");
        c.eq("so does a code point past the plane", Search.url("😀"),
                "https://google.com/search?q=%F0%9F%98%80");

        // the row and the address cannot disagree: the menu dims on this very answer,
        // and the address is built from what it hands back
        c.eq("the address is built from the query the rule gives",
                Search.url(Search.query("hello   world\nagain")), Search.url("hello world again"));
        c.is("and a row with no query has no address to open", Search.query(" ") == null);
    }
}
