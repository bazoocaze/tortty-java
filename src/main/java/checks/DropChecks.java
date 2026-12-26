package checks;

import util.ShellQuote;

/**
 * A dropped file becomes a quoted path (`B33`). The quoting is the part worth
 * testing without a screen: everything else is the DnD plumbing Swing owns.
 */
public final class DropChecks {

    private DropChecks() {}

    public static void run(Check c) {
        String root = PlatformCheckFixtures.TEMP;
        // the common case stays readable
        c.eq("a plain path is not quoted", ShellQuote.quote("/home/user/notes.txt"), "/home/user/notes.txt");
        String odd = root + "/a-b_c.d+e=1:2@3,4";
        c.eq("dots, dashes and pluses are safe", ShellQuote.quote(odd), odd);
        c.eq("a relative path is left alone", ShellQuote.quote("docs/FEATURES.md"), "docs/FEATURES.md");

        // everything the shell would interpret is single-quoted
        String spaced = root + "/a b";
        c.eq("a space is quoted", ShellQuote.quote(spaced), "'" + spaced + "'");
        String apostrophe = root + "/it's";
        c.eq("a quote is closed and escaped", ShellQuote.quote(apostrophe),
                "'" + root + "/it'\\''s'");
        c.eq("two quotes are escaped twice", ShellQuote.quote("a'b'c"), "'a'\\''b'\\''c'");
        String dollar = root + "/$HOME";
        c.eq("a dollar is defused", ShellQuote.quote(dollar), "'" + dollar + "'");
        String newline = root + "/a\nb";
        c.eq("a newline travels inside the quotes", ShellQuote.quote(newline), "'" + newline + "'");
        String backslash = root + "/a\\b";
        c.eq("a backslash is quoted", ShellQuote.quote(backslash), "'" + backslash + "'");
        String semicolon = root + "/a;rm -rf /";
        c.eq("a semicolon is quoted", ShellQuote.quote(semicolon), "'" + semicolon + "'");
        String accented = root + "/ção.txt";
        c.eq("an accented name is quoted", ShellQuote.quote(accented), "'" + accented + "'");
        c.eq("an empty path is an empty argument", ShellQuote.quote(""), "''");

        // several files are one paste, in order, separated by one space
        java.util.List<String> many = java.util.List.of(root + "/a.png", root + "/b c.png");
        c.eq("a drop of two files is one line", ShellQuote.quoteAll(many),
                root + "/a.png '" + root + "/b c.png'");
        c.eq("nothing dropped, nothing pasted", ShellQuote.quoteAll(java.util.List.of()), "");
    }
}
