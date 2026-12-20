package checks;

import ui.Chrome;

/**
 * The strip's menus (`B81`): what a tab offers and what the empty strip offers.
 *
 * The rows are constants, so what is worth checking is not that they exist but
 * that they stay what they claim: the empty strip cannot do more than a tab, a
 * row that opens a dialog carries the ellipsis and a row that acts at once does
 * not, and the list cannot be edited at runtime by whoever reads it.
 */
public final class MenuChecks {

    private MenuChecks() {}

    public static void run(Check c) {
        c.eq("a tab offers two rows", Chrome.TAB_MENU.size(), 2);
        c.eq("the first row of a tab opens one", Chrome.TAB_MENU.get(0), "New tab");
        c.eq("the second closes it", Chrome.TAB_MENU.get(1), "Close tab");
        c.eq("the empty strip offers one row", Chrome.BAR_MENU.size(), 1);
        c.eq("and it is the same opening row", Chrome.BAR_MENU.get(0), Chrome.TAB_MENU.get(0));
        c.is("the strip can do nothing a tab cannot",
                Chrome.TAB_MENU.containsAll(Chrome.BAR_MENU));

        // the grid's base is Rust's GRID_MENU: its link row depends on where the
        // pointer is, its search row on the selection (`B85`, `B104`), and the
        // picture rows are added at the click (`gridRows`)
        c.eq("the grid's base offers five rows", Chrome.GRID_MENU.size(), 5);
        c.eq("copy, search, paste, link, tab",
                String.join(",", Chrome.GRID_MENU),
                "Copy,Search web,Paste,Open link,New tab");
        c.is("the search sits right after the copy in the base list",
                Chrome.GRID_MENU.indexOf("Search web") == 1);
        c.is("the strip's and the grid's opening row are the same words",
                Chrome.GRID_MENU.get(4).equals(Chrome.TAB_MENU.get(0)));
        c.is("and the grid never offers a dialog", Chrome.GRID_MENU.stream().noneMatch(r -> r.endsWith("\u2026")));
        c.is("no grid row is blank", Chrome.GRID_MENU.stream().noneMatch(String::isBlank));

        // the picture rows are conditional at the click, right after Copy:
        // absent without a picture, Copy visible part only when the view cuts it
        c.eq("no picture: the base rows are the whole menu",
                Chrome.gridRows(false, true), Chrome.GRID_MENU);
        c.eq("and the cut flag changes nothing without a picture",
                Chrome.gridRows(false, false), Chrome.GRID_MENU);
        c.eq("a whole picture adds Copy image right after Copy",
                String.join(",", Chrome.gridRows(true, true)),
                "Copy,Copy image,Search web,Paste,Open link,New tab");
        c.eq("a cut picture adds Copy visible part after Copy image",
                String.join(",", Chrome.gridRows(true, false)),
                "Copy,Copy image,Copy visible part,Search web,Paste,Open link,New tab");
        c.is("the picture labels are the words the rows use",
                Chrome.COPY_IMAGE.equals("Copy image")
                        && Chrome.COPY_VISIBLE.equals("Copy visible part"));
        boolean immutable;
        try {
            Chrome.gridRows(true, false).add("x");
            immutable = false;
        } catch (UnsupportedOperationException e) {
            immutable = true;
        }
        c.is("the rows a click reads are immutable", immutable);

        // the card's menu is Rust's CARD_MENU: five rows, and the two moves are
        // in the middle so the list's order is edited where it is read (`B83`)
        c.eq("a card offers five rows", Chrome.CARD_MENU.size(), 5);
        c.eq("it opens and renames first",
                Chrome.CARD_MENU.get(0) + "," + Chrome.CARD_MENU.get(1), "New workspace,Rename\u2026");
        c.eq("the moves are the middle rows",
                Chrome.CARD_MENU.get(2) + "," + Chrome.CARD_MENU.get(3), "Move up,Move down");
        c.eq("and closing is the last word", Chrome.CARD_MENU.get(4), "Close workspace");
        c.is("the rows are the same ones the keymap can reach",
                Chrome.CARD_MENU.contains("Move up") && Chrome.CARD_MENU.contains("Move down"));

        // the bell's asking (`B86`, `B96`): the window's focus and the tab in front
        // decide, and a mode that does nothing gets nothing
        c.is("a visual bell puts an entry in the list, which is what makes it markable",
                ui.Attention.notifies(ui.Attention.VISUAL));
        c.is("an audible one only beeps, so it is not an entry",
                !ui.Attention.notifies(ui.Attention.AUDIBLE));
        c.is("and no bell at all is neither", !ui.Attention.notifies(ui.Attention.NONE));
        c.is("an audible bell beeps for the tab in front too: a sound is not a call",
                ui.Attention.beeps(ui.Attention.AUDIBLE));
        c.is("a visual bell never beeps", !ui.Attention.beeps(ui.Attention.VISUAL));
        c.is("and no bell at all is silent", !ui.Attention.beeps(ui.Attention.NONE));
        c.is("a notification in front and in focus is its toast, not a badge",
                !ui.Attention.marks(true, true));
        c.is("and anywhere else it is a badge", ui.Attention.marks(false, true)
                && ui.Attention.marks(true, false));
        c.is("the echo is only where the user is looking, tab and window both",
                ui.Attention.echoes(true, true) && !ui.Attention.echoes(false, true)
                        && !ui.Attention.echoes(true, false) && !ui.Attention.echoes(false, false));
        // the card is the workspace's signal, so it asks about the workspace
        c.is("a card stays quiet while the workspace in front is being watched",
                !ui.Attention.card(true, true, true));
        c.is("a parked workspace's card asks", ui.Attention.card(false, true, true));
        c.is("and so does the one in front when the window lost the focus",
                ui.Attention.card(true, false, true));
        c.is("nothing pending is nothing to ask for the whole column",
                !ui.Attention.card(false, false, false) && !ui.Attention.card(true, true, false));

        // one drawing, two lifetimes: the demand waits, the echo goes
        c.eq("a demand waits for a visit",
                ui.Attention.mark(true, 0, 1000), ui.Attention.MARK_UNTIL_VISIT);
        c.eq("a seen mark echoes", ui.Attention.mark(false, 1800, 1000), ui.Attention.MARK_FADING);
        c.eq("and goes when the echo is over",
                ui.Attention.mark(false, 1000, 1000), ui.Attention.MARK_NONE);
        c.eq("the demand outlives the echo",
                ui.Attention.mark(true, 1000, 5000), ui.Attention.MARK_UNTIL_VISIT);

        c.is("looking is the one question both answers turn on",
                ui.Attention.looked(true, true)
                        && ui.Attention.marks(true, true) == !ui.Attention.looked(true, true)
                        && ui.Attention.marks(true, false) == !ui.Attention.looked(true, false));

        // "Rename…" asks; these act. The ellipsis is the only signal the reader
        // gets before the click, so it must not be spent on a row that closes
        // something without a word.
        boolean asks = false;
        for (String row : Chrome.TAB_MENU) asks |= row.endsWith("\u2026");
        c.is("no strip row opens a dialog", !asks);
        long asking = Chrome.CARD_MENU.stream().filter(r -> r.endsWith("\u2026")).count();
        c.eq("and the card has exactly the one that does", asking, 1L);
        c.is("and no row is blank", Chrome.TAB_MENU.stream().noneMatch(String::isBlank));

        // A constant that can be appended to is not a constant: the menus are
        // read by the app on every right-click.
        boolean refused = false;
        try {
            Chrome.TAB_MENU.add("Something else");
        } catch (UnsupportedOperationException e) {
            refused = true;
        } catch (RuntimeException e) {
            refused = false;
        }
        c.is("the rows cannot be edited at runtime", refused);
    }
}
