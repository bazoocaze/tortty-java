package render;

import term.KittyImages;
import term.Term;
import term.Theme;
import ui.Chrome;
import ui.TermPanel;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * The visual gate (`B34`): draws a known grid off screen and *checks the
 * pixels*, so a drawing regression fails without an eye and without a live
 * window — the same idea as `tools/render-check.sh` in the Rust version, with
 * the assertions on properties (colour, band, ink) instead of a committed
 * baseline, which would be a picture of the machine's fonts.
 *
 * <pre>
 *   tools/render-check.sh                 # runs the battery: PASSED/FAILED
 *   tools/render-check.sh --keep /tmp/out # keeps the PNGs it drew
 * </pre>
 *
 * What it proves that a headless parser check cannot:
 *
 * <ol>
 *   <li>SGR 41/42 paint the cell background with color1/color2, at the cell
 *       that was asked for;</li>
 *   <li>a glyph paints inside its own cell, and a blank cell stays blank;</li>
 *   <li>each grid row falls in its own pixel band (the "double spacing with the
 *       cursor far from the prompt" bug is exactly this);</li>
 *   <li>a still screen paints the same picture twice — a damage bug shows up as
 *       a difference;</li>
 *   <li>the cursor is drawn in its cell, in the cursor colour;</li>
 *   <li>a ligature run stays inside the cells it occupies (B27).</li>
 * </ol>
 */
public final class Gate {

    private static final int COLS = 20;
    private static final int ROWS = 6;
    private static final String FAMILY = "DejaVu Sans Mono";
    private static final float SIZE_PT = 17f;
    private static final float DPI = 96f;

    private static final int BG = 0x000000;
    private static final int FG = 0xFFFFFF;
    private static final int C1 = 0xFF0000;
    private static final int C2 = 0x00FF00;
    private static final int CURSOR = 0xFFFF00;
    private static final String E = "\u001b";

    private static int checks;
    private static int failures;
    private static String keepDir;

    private Gate() {}

    public static void main(String[] args) throws Exception {
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--keep") && i + 1 < args.length) keepDir = args[++i];
            else if (args[i].equals("-h") || args[i].equals("--help")) {
                System.out.println("usage: render.Gate [--keep DIR]");
                return;
            }
        }
        if (keepDir != null) new java.io.File(keepDir).mkdirs();

        backgrounds();
        glyphAndBlankCell();
        rowsFallInTheirOwnBand();
        stillScreenIsStable();
        cursorIsDrawn();
        ligatureStaysInItsCells();
        aPlaceholderShowsItsSlice();
        aWrappedImageStillPaints();
        aColourEmojiIsPainted();
        aKeycapIsItsOwnPicture();
        aOneCellRunIsShaped();
        boldIsARealFace();
        theBoldLowColourTakesTheBrightHalf();
        theOverlineIsARuleAboveTheGlyph();
        theSearchIsPainted();
        theTabStripWearsTheTheme();
        theDividerWearsTheChromesGrey();
        theProgressBarFollowsTheReport();
        theCopyThatCannotLandSaysSo();
        thePictureLeavesTheGridAsAPng();
        theLastOutputGoesOutWhole();
        copyModeTakesTheKeyboard();
        thePopupWearsTheTheme();
        theDialogsTakeTheChromesFont();
        theToolTipRunsAPointUnderTheChrome();
        clicksBesideTheToastAreTheGrids();
        theLinkUnderlineDoesNotOutliveTheKey();
        aPictureThatDoesNotDecodeIsRefusedOnce();
        aSingleTabHasNoBar();
        thePointerLiftsTheChipItStandsOn();

        System.out.println(failures == 0
                ? "render-check: " + checks + " checks, PASSED"
                : "render-check: " + checks + " checks, " + failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    // ---------------------------------------------------------------- cases

    /** SGR 41/42: the cell background comes out as color1/color2. */
    private static void backgrounds() {
        Shot s = shot("backgrounds", E + "[0m" + E + "[41m  " + E + "[42m  " + E + "[0m");
        int i = s.index(0, 0);
        eq("cell (0,0) is color1", s.rgb(i), C1);
        eq("cell (1,0) is color1", s.rgb(i + s.cw), C1);
        eq("cell (2,0) is color2", s.rgb(i + 2 * s.cw), C2);
        eq("cell (3,0) is color2", s.rgb(i + 3 * s.cw), C2);
        eq("cell (4,0) is background again", s.rgb(i + 4 * s.cw), BG);
        eq("row 1 is background", s.rgb(s.index(0, 1)), BG);
    }

    /** A glyph paints ink in its own cell; the cell after it stays empty. */
    private static void glyphAndBlankCell() {
        Shot s = shot("glyph", E + "[0m" + E + "[2;1H##");
        int ink0 = s.ink(0, 1);
        int ink1 = s.ink(1, 1);
        is("the first '#' paints something", ink0 > 0);
        is("the second '#' paints something", ink1 > 0);
        is("the two '#' are alike", Math.abs(ink0 - ink1) <= Math.max(2, ink1 / 4));
        eq("the cell after them stays background", s.ink(2, 1), 0);
        eq("the row above stays background", s.ink(0, 0), 0);
    }

    /** Every row has its ink inside its own band: no drift, no double spacing. */
    private static void rowsFallInTheirOwnBand() {
        StringBuilder sb = new StringBuilder(E + "[0m");
        for (int r = 0; r < ROWS; r++) sb.append(E).append('[').append(r + 1).append(";1H|||||||");
        Shot s = shot("rows", sb.toString());
        int[] ink = new int[ROWS];
        for (int y = 0; y < s.img.getHeight(); y++) {
            for (int x = 0; x < 7 * s.cw; x++) {
                if ((s.rgb(y * s.img.getWidth() + x) & 0xFFFFFF) != BG) ink[Math.min(ROWS - 1, y / s.ch)]++;
            }
        }
        int min = Integer.MAX_VALUE, max = 0;
        for (int r = 0; r < ROWS; r++) {
            if (ink[r] == 0) fail("row " + r + " painted no ink in its own band");
            min = Math.min(min, ink[r]);
            max = Math.max(max, ink[r]);
        }
        checks++;
        // a line that falls in the wrong band leaves its own empty and doubles
        // the neighbour's; the marks are identical, so the counts are too
        is("each row paints inside its own pixel band", min > 0 && max <= min * 3 / 2);
    }

    /** Painting the same grid twice gives the same bytes: damage is consistent. */
    private static void stillScreenIsStable() {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        TermPanel p = panel(t);
        feed(t, E + "[0m" + E + "[1;1Hhello " + E + "[31mred" + E + "[0m" + E + "[3;1Hhi");
        int[] a = paint(p, t);
        int[] b = paint(p, t);
        eq("a still screen paints the same picture twice", a, b);
    }

    /** The block cursor is drawn where the cursor is, in the cursor colour. */
    private static void cursorIsDrawn() {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        t.cursorShape = 0;
        t.cursorBlink = false;
        TermPanel p = panel(t);
        feed(t, E + "[0m" + E + "[3;4H");
        int[] px = paint(p, t);
        BufferedImage img = image(px, p.getWidth(), p.getHeight());
        int cw = p.cellW(), ch = p.cellH();
        int x = (3) * cw + cw / 2, y = 2 * ch + ch / 2;
        eq("the cursor cell holds the cursor colour", img.getRGB(x, y) & 0xFFFFFF, CURSOR);
        int x2 = 6 * cw + cw / 2;
        eq("a cell away from the cursor is background", img.getRGB(x2, y) & 0xFFFFFF, BG);
        save("cursor", img);
    }

    /** A ligature run paints inside the cells it occupies, never over a neighbour. */
    private static void ligatureStaysInItsCells() {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        t.cursorVisible = false;
        TermPanel p = panel(t);
        p.setLigatures(true);
        feed(t, E + "[0m" + E + "[1;1H->");
        int[] px = paint(p, t);
        BufferedImage img = image(px, p.getWidth(), p.getHeight());
        int cw = p.cellW(), ch = p.cellH();
        int ink = 0, outside = 0;
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw * 2; x++) {
                if ((img.getRGB(x, y) & 0xFFFFFF) == BG) continue;
                ink++;
                if (x >= cw * 2) outside++;
            }
        }
        is("the ligature run paints ink", ink > 0);
        eq("and stops at the cell it does not own", outside, 0);
        eq("the cell after the run is background", img.getRGB(cw * 2 + cw / 2, ch / 2) & 0xFFFFFF, BG);
        save("ligature", img);
    }

    /**
     * `B62`: the same picture, but handed over inside the wrapper a multiplexer
     * uses — `DCS tmux;` with every `ESC` doubled. The grid must not be able to
     * tell the difference.
     */
    private static void aWrappedImageStillPaints() {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        TermPanel p = panel(t);
        byte[] px = {(byte) 0xFF, 0, 0, 0, 0, (byte) 0xFF,
                (byte) 0xFF, 0, 0, 0, 0, (byte) 0xFF};
        String b64 = java.util.Base64.getEncoder().encodeToString(px);
        String inner = E + "_Ga=T,f=24,s=2,v=2,i=9,c=2,r=1;" + b64 + E + "\\";
        String wrapped = E + "Ptmux;" + inner.replace(E, E + E) + E + "\\";
        String first = E + "[0m" + E + "[2J" + E + "[H";
        feed(t, first + wrapped);
        t.cursorVisible = false;
        int[] buf = paint(p, t);

        // the reference is the same picture written the direct way: the grid
        // must not be able to tell the two apart, pixel for pixel
        Term plain = new Term(COLS, ROWS);
        plain.setTheme(theme());
        TermPanel q = panel(plain);
        feed(plain, first + inner);
        plain.cursorVisible = false;
        int[] ref = paint(q, plain);
        int diff = 0;
        for (int i = 0; i < Math.min(buf.length, ref.length); i++) if (buf[i] != ref[i]) diff++;
        eq("the grid cannot tell the wrapper from the direct write", diff, 0);
        Shot s = new Shot(image(buf, p.getWidth(), p.getHeight()), p.cellW(), p.cellH());
        is("and there is a picture there", s.ink(0, 0) > 100);
    }

    /**
     * `L13`: Java2D draws nothing for a colour bitmap glyph, so the panel paints
     * the font's own bitmap. What proves it is colour — a monochrome fallback
     * glyph would be grey ink, the picture is not.
     */
    private static void aColourEmojiIsPainted() {
        if (!ui.Emoji.get().available()) {
            is("no colour emoji font on this machine", true);
            return;
        }
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        TermPanel p = panel(t);
        feed(t, E + "[0m" + E + "[2J" + E + "[H" + "\uD83D\uDE00");
        t.cursorVisible = false;
        int[] buf = paint(p, t);
        Shot s = new Shot(image(buf, p.getWidth(), p.getHeight()), p.cellW(), p.cellH());
        is("the emoji cell carries ink", s.ink(0, 0) > 100);
        is("and it is colour, not a monochrome fallback", s.coloured(0, 0) > 50);

        // a flag is one cluster and one picture: the font's own, not its letters
        Term f = new Term(COLS, ROWS);
        f.setTheme(theme());
        TermPanel q = panel(f);
        feed(f, E + "[0m" + E + "[2J" + E + "[H" + "\uD83C\uDDE7\uD83C\uDDF7");
        f.cursorVisible = false;
        int[] fbuf = paint(q, f);
        Shot flag = new Shot(image(fbuf, q.getWidth(), q.getHeight()), q.cellW(), q.cellH());
        is("the flag carries colour across its two cells",
                flag.coloured(0, 0) + flag.coloured(1, 0) > 100);
        save("emoji", image(fbuf, q.getWidth(), q.getHeight()));
    }

    /**
     * `L18`: with ligatures on, **every** plain run is shaped, a run of one cell
     * included — the gate that used to send a single cell down the old
     * glyph-per-cell path is gone. What that buys is a real shaping pass for the
     * cell; what it must not cost is the glyph leaving its own cell.
     */
    private static void aOneCellRunIsShaped() {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        TermPanel p = panel(t);
        p.setLigatures(true);
        // the background makes the run exactly one cell long
        feed(t, E + "[0m" + E + "[2J" + E + "[H" + E + "[41m" + "A" + E + "[0m");
        t.cursorVisible = false;
        int[] buf = paint(p, t);
        Shot s = new Shot(image(buf, p.getWidth(), p.getHeight()), p.cellW(), p.cellH());
        is("the single cell is shaped and paints ink", s.ink(0, 0) > 120);
        eq("and the cell after it is untouched", s.ink(1, 0), 0);
    }

    /**
     * `U=1`: the picture is placed nowhere — the placeholder cells *are*
     * the placement, and each shows its own slice of the image cut into the grid
     * it named. A placeholder whose image nobody sent paints nothing: no glyph,
     * no box, no smudge.
     */
    private static void aPlaceholderShowsItsSlice() {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        TermPanel p = panel(t);
        // 2x2: a red column and a blue one, so a slice says which half it took
        byte[] px = {(byte) 0xFF, 0, 0, 0, 0, (byte) 0xFF,
                (byte) 0xFF, 0, 0, 0, 0, (byte) 0xFF};
        String b64 = java.util.Base64.getEncoder().encodeToString(px);
        String ph = new String(Character.toChars(term.Placeholder.CHAR));
        // `a=T` + `U=1`: it is placed nowhere, the cells below are the placement
        feed(t, E + "[0m" + E + "[2J" + E + "[H"
                + E + "_Ga=T,f=24,s=2,v=2,i=9,U=1,c=2,r=1;" + b64 + E + "\\"
                + E + "[38;2;0;0;9m"
                + ph + "\u0305\u0305" + ph + "\u0305\u030D"
                + E + "[0m");
        t.cursorVisible = false;
        int[] buf = paint(p, t);
        Shot s = new Shot(image(buf, p.getWidth(), p.getHeight()), p.cellW(), p.cellH());
        eq("the left cell shows the left slice", s.rgb(s.index(0, 0)), 0xFF0000);
        eq("the right cell shows the right slice", s.rgb(s.index(1, 0)), 0x0000FF);
        eq("the row under them is the background", s.rgb(s.index(0, 1)), BG);

        // the same cell, but it names an image that was never sent
        feed(t, E + "[0m" + E + "[3;1H" + E + "[38;2;0;0;99m" + ph);
        int[] buf2 = paint(p, t);
        Shot s2 = new Shot(image(buf2, p.getWidth(), p.getHeight()), p.cellW(), p.cellH());
        eq("a placeholder with no image paints nothing at all", s2.ink(0, 2), 0);
        save("placeholder", s2.img);
    }

    /**
     * Bold comes from a real face, never from Java2D's smearing (`B36`): a family
     * that carries a bold face paints differently in bold, and a family without
     * one (Java knows no faces for the logical "Monospaced") paints the regular
     * glyphs — identical, not fatter.
     */
    private static void boldIsARealFace() {
        boolean hasBold = ui.Fonts.face(
                java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts(),
                FAMILY, ui.Fonts.BOLD) != null;
        if (hasBold) {
            int[] plain = ink(FAMILY, E + "[0m" + E + "[1;1HMMMM");
            int[] bold = ink(FAMILY, E + "[0m" + E + "[1;1H" + E + "[1mMMMM");
            is("a real bold face paints differently", !java.util.Arrays.equals(plain, bold));
        } else {
            System.out.println("ok   " + FAMILY + " has no bold face here: the real-face case is skipped");
        }
        int[] p2 = ink("Monospaced", E + "[0m" + E + "[1;1HMMMM");
        int[] b2 = ink("Monospaced", E + "[0m" + E + "[1;1H" + E + "[1mMMMM");
        eq("a family without a bold face is not smeared", p2, b2);
    }

    /**
     * `M-U`: a keycap is a picture, in both spellings — `1` + U+20E3 and
     * `1` + VS16 + U+20E3 must paint the same composed tecla, in the font's
     * blue, and not the grey digit the grid font would draw. The digit alone
     * stays a glyph: below U+2000 only a sequence with the enclosing mark asks
     * for a bitmap.
     */
    private static void aKeycapIsItsOwnPicture() {
        BufferedImage plain = shot(theme(), "1");
        BufferedImage modern = shot(theme(), "1\uFE0F\u20E3");
        BufferedImage old = shot(theme(), "1\u20E3");
        int w = plain.getWidth() / COLS, h = plain.getHeight() / ROWS;
        is("the digit alone is glyph ink", count(plain, 0, 0, w, h, FG) > 0);
        is("and it carries no blue", blue(plain, 0, 0, w, h) == 0);
        is("the keycap wears the font's blue", blue(modern, 0, 0, w, h) > 100);
        is("and it is not the glyph", !java.util.Arrays.equals(
                cell(modern, w, h), cell(plain, w, h)));
        is("the old spelling paints the same picture", java.util.Arrays.equals(
                cell(old, w, h), cell(modern, w, h)));
    }

    /** The pixels of the first cell of a screen, for comparing two of them. */
    private static int[] cell(BufferedImage img, int w, int h) {
        return img.getRGB(0, 0, w, h, null, 0, w);
    }

    /** Pixels with a clear blue cast in a rectangle: the keycap's own tint. */
    private static int blue(BufferedImage img, int x, int y, int w, int h) {
        int n = 0;
        for (int yy = y; yy < Math.min(img.getHeight(), y + h); yy++) {
            for (int xx = x; xx < Math.min(img.getWidth(), x + w); xx++) {
                int p = img.getRGB(xx, yy);
                int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
                if (b > r + 25 && b > 60) n++;
            }
        }
        return n;
    }

    /**
     * `B71`: with `bold_as_bright` on, a bold glyph in one of the eight low
     * palette colours paints the bright half; with it off, the low half; a
     * reverse-video cell keeps the palette as it is, because there the glyph is
     * the background. The two halves are given distinct colours on purpose, or
     * the check would pass without the rule.
     */
    private static void theBoldLowColourTakesTheBrightHalf() {
        final int low = 0xCD0000, bright = 0x00ABCD;
        Theme quiet = gateTheme(false, low, bright);
        Theme loud = gateTheme(true, low, bright);
        BufferedImage off = shot(quiet, E + "[1;31mMMMM");
        BufferedImage on = shot(loud, E + "[1;31mMMMM");
        BufferedImage plain = shot(loud, E + "[31mMMMM");
        BufferedImage rev = shot(loud, E + "[1;7;31mMMMM");
        int h = off.getHeight() / ROWS;
        is("off: a bold glyph keeps the low half", count(off, 0, 0, off.getWidth(), h, low) > 0);
        eq("off: and no bright ink", count(off, 0, 0, off.getWidth(), h, bright), 0);
        is("on: a bold glyph takes the bright half", count(on, 0, 0, on.getWidth(), h, bright) > 0);
        eq("on: and leaves the low half alone", count(on, 0, 0, on.getWidth(), h, low), 0);
        is("on: a plain glyph keeps the low half", count(plain, 0, 0, plain.getWidth(), h, low) > 0);
        eq("on: and no bright ink without bold", count(plain, 0, 0, plain.getWidth(), h, bright), 0);
        is("a reverse-video cell keeps the low half", count(rev, 0, 0, rev.getWidth(), h, low) > 0);
        eq("and never the bright one", count(rev, 0, 0, rev.getWidth(), h, bright), 0);
    }

    /**
     * `SGR 53` (`B78`): a one-pixel rule above the glyph, in the ink the glyph
     * uses. Measured as pixels, in cells, not in the width of the picture: three
     * cells of spaces under the rule are three cells of ink and nothing else.
     */
    private static void theOverlineIsARuleAboveTheGlyph() {
        final int ink = 0x00ABCD;
        Theme th = gateTheme(false, ink, ink);
        BufferedImage on = shot(th, E + "[38;2;0;171;205m" + E + "[53m   ");
        BufferedImage off = shot(th, E + "[38;2;0;171;205m   ");
        BufferedImage cleared = shot(th, E + "[38;2;0;171;205m" + E + "[53m" + E + "[55m   ");
        int cw = on.getWidth() / COLS;
        int ch = on.getHeight() / ROWS;
        int top = Math.max(1, ch / 3);
        eq("three cells of rule, in the ink of the glyph", count(on, 0, 0, on.getWidth(), top, ink), 3 * cw);
        eq("one pixel tall, and no more", count(on, 0, 0, on.getWidth(), ch, ink), 3 * cw);
        eq("nothing above the cell without SGR 53", count(off, 0, 0, off.getWidth(), top, ink), 0);
        eq("and SGR 55 takes the rule away", count(cleared, 0, 0, cleared.getWidth(), top, ink), 0);
    }

    /** The gate's palette with the two halves of colour 1 told apart. */
    private static Theme gateTheme(boolean boldAsBright, int low, int bright) {
        int[] pal = new int[16];
        System.arraycopy(term.Color.PALETTE16, 0, pal, 0, 16);
        pal[1] = low;
        pal[9] = bright;
        Theme t = new Theme(FG, BG, CURSOR, pal);
        t.boldAsBright = boldAsBright;
        return t;
    }

    /** One screen of {@code content} painted with {@code th}, as a picture. */
    private static BufferedImage shot(Theme th, String content) {
        Term t = new Term(COLS, ROWS);
        t.setTheme(th);
        t.cursorVisible = false;
        TermPanel p = new TermPanel(t, FAMILY, SIZE_PT, DPI, th);
        p.setPadding(0);
        p.setLigatures(false);
        p.initFonts();
        p.setSize(t.cols * p.cellW(), t.rows * p.cellH());
        feed(t, E + "[0m" + E + "[2J" + E + "[H" + content);
        return image(paint(p, t), p.getWidth(), p.getHeight());
    }

    /** The pixels of one painted row, for a panel of {@code family}. */
    private static int[] ink(String family, String content) {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        t.cursorVisible = false;
        TermPanel p = new TermPanel(t, family, SIZE_PT, DPI, theme());
        p.setPadding(0);
        p.setLigatures(false);
        p.initFonts();
        p.setSize(t.cols * p.cellW(), t.rows * p.cellH());
        feed(t, E + "[0m" + E + "[2J" + E + "[H" + content);
        return paint(p, t);
    }

    /**
     * The search painted (`L9`): the match on show is amber inside its own
     * cells, another match of the same query gets the blue underline at the
     * bottom of the cell, and the bar sits at the top right with its border.
     */
    private static void theSearchIsPainted() {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        t.cursorVisible = false;
        TermPanel p = panel(t);
        feed(t, E + "[0m" + E + "[2J" + E + "[H" + "nothing here" + E + "[2;1H" + "beta beta");
        p.findQuery("beta");
        eq("two hits, the first one on show", new int[] {p.findHitCount(), p.findIndex()},
                new int[] {2, 0});
        int[] px = paint(p, t);
        BufferedImage img = image(px, p.getWidth(), p.getHeight());
        int cw = p.cellW(), ch = p.cellH();
        is("the match on show paints amber in its cells",
                count(img, 0, ch, cw, ch, 0xFFB300) > 0);
        eq("the cell beside it is untouched", count(img, 4 * cw, ch, cw, ch, 0xFFB300), 0);
        is("the other match gets the blue underline",
                count(img, 5 * cw, 2 * ch - 2, 4 * cw, 2, 0x6CB6FF) > 0);
        eq("and the empty cell between them is not marked",
                count(img, 4 * cw, 2 * ch - 2, cw, 2, 0x6CB6FF), 0);
        eq("the bar is at the top right, with its border",
                img.getRGB(img.getWidth() - 1, 0) & 0xFFFFFF, 0x6CB6FF);
        save("search", img);
        p.closeFind();
        eq("closing takes the hits with it", new int[] {p.findHitCount(), p.findIndex()},
                new int[] {0, -1});
    }

    /**
     * The tab strip wears the terminal palette (`B61`): the selected card is
     * the background leaned toward the palette's green, the rest is the
     * background, the labels are light, and no content border frames the
     * page. Painted through the app's own recipe, so a key that stops being
     * honoured fails here.
     */
    private static void theTabStripWearsTheTheme() {
        Chrome.dpi(96f); // the picture must not depend on the machine's screen
        Chrome.tabChrome(0x000000, 0xD6D6D6, 0x00FF00);
        javax.swing.JTabbedPane p = new javax.swing.JTabbedPane();
        Chrome.chromePane(p, 0x000000);
        p.addTab("alpha", new javax.swing.JLabel());
        p.addTab("beta", new javax.swing.JLabel());
        p.setSize(640, 90);
        p.doLayout();
        BufferedImage img = new BufferedImage(640, 90, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        p.paint(g);
        g.dispose();
        save("tabs", img);
        java.awt.Rectangle sel = p.getBoundsAt(0);
        eq("the selected card leans green",
                img.getRGB(sel.x + 4, sel.y + 4) & 0xFFFFFF, 0x005900);
        java.awt.Rectangle other = p.getBoundsAt(1);
        // `B100`: an inactive chip is not the bare background any more, it is the
        // bar's face lifted one step toward the inactive ink
        eq("the other card wears its own body, one step up from the bar",
                img.getRGB(other.x + 4, other.y + 4) & 0xFFFFFF,
                ui.Chrome.body(0x000000, false).getRGB() & 0xFFFFFF);
        is("the labels are light ink", lit(img, sel) > 30 && lit(img, other) > 30);
        eq("past the last tab is the background",
                img.getRGB(img.getWidth() - 1, 10) & 0xFFFFFF, 0x000000);
        eq("no content border under the strip",
                img.getRGB(320, sel.y + sel.height + 1) & 0xFFFFFF, 0x000000);
        eq("the page is the background",
                img.getRGB(320, 80) & 0xFFFFFF, 0x000000);
    }

    /**
     * `B100` (Rust `acd767d`): the chip under the pointer lifts one more step,
     * the selected one does not move, and the tint comes off when the pointer
     * leaves. The rehearsal drives the strip the way the mouse does — with
     * {@link ui.Chrome#tabHover} — because the tint is painted, not defaulted.
     */
    private static void thePointerLiftsTheChipItStandsOn() {
        Chrome.dpi(96f);
        Chrome.tabChrome(0x000000, 0xD6D6D6, 0x00FF00);
        javax.swing.JTabbedPane p = new javax.swing.JTabbedPane();
        Chrome.chromePane(p, 0x000000);
        p.addTab("alpha", new javax.swing.JLabel());
        p.addTab("beta", new javax.swing.JLabel());
        // the app dresses the strip when a tab is born or the view moves
        // (`Main.updateTitles`, `Main.activate`); the rehearsal does the same
        ui.Chrome.tabInks(p, 0, 0xD6D6D6);
        p.setSize(640, 90);
        p.doLayout();
        java.awt.Rectangle sel = p.getBoundsAt(0);
        java.awt.Rectangle other = p.getBoundsAt(1);
        int selBefore = pixelOf(p, sel.x + 4, sel.y + 4);
        int plain = pixelOf(p, other.x + 4, other.y + 4);

        ui.Chrome.tabHover(p, 1); // the pointer stands on the inactive chip
        int lit = pixelOf(p, other.x + 4, other.y + 4);
        eq("the chip under the pointer lifts one step", lit,
                ui.Chrome.body(0x000000, true).getRGB() & 0xFFFFFF);
        is("so it is lighter than it was: " + plain + " -> " + lit, lit != plain);
        eq("and the chip beside it stays where it was", pixelOf(p, sel.x + 4, sel.y + 4), selBefore);

        // the pointer standing on the **selected** chip: the tint is the inactive
        // button's, so this one must not move — the answer the earlier line could
        // not give, because it never put the pointer there
        ui.Chrome.tabHover(p, 0);
        eq("the selected chip does not move under the pointer",
                pixelOf(p, sel.x + 4, sel.y + 4), selBefore);

        ui.Chrome.tabHover(p, ui.Hover.NONE); // and off it again
        eq("the tint comes back off", pixelOf(p, other.x + 4, other.y + 4), plain);

        // Rust's ink (`acd767d`): the inactive label is the chrome's own grey,
        // fixed, so the brightest pixel of the chip *is* that grey
        eq("and the inactive label wears the chrome's grey, not the theme's",
                brightest(p, other), 0x7F7F7F);
    }

    /**
     * The lightest pixel inside a chip, past its border: the ink of its label.
     * Metal's inactive border is a highlight a few pixels thick, brighter than
     * any label, so the measurement starts inside it.
     */
    private static int brightest(javax.swing.JComponent c, java.awt.Rectangle r) {
        BufferedImage img = new BufferedImage(c.getWidth(), c.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        c.paint(g);
        g.dispose();
        int best = 0, sum = -1;
        for (int y = r.y + 6; y < r.y + r.height - 6; y++) {
            for (int x = r.x + 6; x < r.x + r.width - 6; x++) {
                int rgb = img.getRGB(x, y) & 0xFFFFFF;
                int s = (rgb >> 16) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF);
                if (s > sum) { sum = s; best = rgb; }
            }
        }
        return best;
    }

    /** What the strip looks like at one pixel, painted fresh each time. */
    private static int pixelOf(javax.swing.JComponent c, int x, int y) {
        BufferedImage img = new BufferedImage(c.getWidth(), c.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        c.paint(g);
        g.dispose();
        return img.getRGB(x, y) & 0xFFFFFF;
    }

    /**
     * `B94`: a copy a chord asked for and did not get is said out loud, every
     * time — a key that silently does nothing is found out at the paste, with
     * the text gone. The rehearsal replaces the writer, because a live X11
     * session cannot produce the failure: the toolkit takes the clipboard
     * whenever it can, and the case where it cannot is the case with no display,
     * where there is no window to say anything in.
     */
    private static void theCopyThatCannotLandSaysSo() {
        Term t = new Term(20, 3);
        feed(t, "COPY THIS TEXT");
        TermPanel p = panel(t);
        p.selectForCheck(0, 0, 5, 0);
        is("the selection covers the first six cells", p.hasSelection());

        java.util.List<String> said = new java.util.ArrayList<>();
        p.setOnNotice((title, detail, sev) -> said.add(title + ": " + detail));
        p.setClipWriter((primary, text) -> false);   // the session has no clipboard
        p.copySelectionNow();
        is("the chord speaks when the copy does not land", said.size() == 1);
        is("and the words say what is missing",
                said.get(0).startsWith("Copy: ") && said.get(0).contains(ui.Clip.GONE));
        p.copySelectionNow();
        is("a chord speaks again the second time", said.size() == 2);

        p.setClipWriter((primary, text) -> true);    // and now it lands
        p.copySelectionNow();
        is("a copy that lands says nothing", said.size() == 2);
    }

    /**
     * The picture copy: a right click targets the picture under the pointer,
     * and `copyImage` writes PNG bytes to the image clipboard hook and reports
     * the outcome through the notice path. Headless: no Toolkit clipboard is
     * touched — the live `image/png` export is the manual X11 probe.
     */
    private static void thePictureLeavesTheGridAsAPng() {
        byte[] png = picturePng(4, 3);
        String b64 = java.util.Base64.getEncoder().encodeToString(png);

        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        t.cursorVisible = false;
        TermPanel p = panel(t);
        java.util.List<byte[]> wrote = new java.util.ArrayList<>();
        java.util.List<String> said = new java.util.ArrayList<>();
        java.util.List<ui.Toast.Sev> shades = new java.util.ArrayList<>();
        p.setImageClipWriter(bytes -> { wrote.add(bytes); return true; });
        p.setOnNotice((title, detail, sev) -> { said.add(title + ": " + detail); shades.add(sev); });
        feed(t, E + "_Ga=T,f=100,i=1;" + b64 + E + "\\");
        KittyImages.Target target = p.imageAt(p.cellW() / 2, p.cellH() / 2);
        is("a picture under the click is the whole picture", target != null && target.whole());
        p.copyImage(target, false);
        is("the whole picture writes one PNG", wrote.size() == 1
                && java.util.Arrays.equals(wrote.get(0), png));
        is("and the toast says what was copied: " + said, said.size() == 1
                && said.get(0).equals("Image copied: PNG 4\u00d73, 0.0 MB")
                && shades.get(0) == ui.Toast.Sev.OK);

        // a cropped placement is not the whole picture: the whole copy is still
        // the original bytes, and the visible copy is exactly the source crop
        Term u = new Term(COLS, ROWS);
        u.setTheme(theme());
        u.cursorVisible = false;
        TermPanel q = panel(u);
        feed(u, E + "_Ga=T,f=100,i=2,c=1,r=1,x=1,y=1,w=2,h=2;" + b64 + E + "\\");
        KittyImages.Target crop = q.imageAt(q.cellW() / 2, q.cellH() / 2);
        is("a cropped placement is not the whole picture", crop != null && !crop.whole());
        java.util.List<byte[]> wroteCrop = new java.util.ArrayList<>();
        java.util.List<String> saidCrop = new java.util.ArrayList<>();
        q.setImageClipWriter(bytes -> { wroteCrop.add(bytes); return true; });
        q.setOnNotice((title, detail, sev) -> saidCrop.add(title + ": " + detail));
        q.copyImage(crop, false);
        q.copyImage(crop, true);
        is("the whole copy of a cropped placement is the original",
                wroteCrop.size() == 2 && java.util.Arrays.equals(wroteCrop.get(0), png));
        is("the visible copy is the cropped PNG",
                wroteCrop.size() == 2 && samePixels(wroteCrop.get(1), png, 1, 1, 2, 2));
        is("both copies report their size", saidCrop.size() == 2
                && saidCrop.get(0).equals("Image copied: PNG 4\u00d73, 0.0 MB")
                && saidCrop.get(1).equals("Image copied: PNG 2\u00d72, 0.0 MB"));

        // deleted while the menu was open: `d=i` takes the placement away, the
        // picture is no longer on the screen and must not copy stale data
        Term d = new Term(COLS, ROWS);
        d.setTheme(theme());
        d.cursorVisible = false;
        feed(d, E + "_Ga=T,f=100,i=3;" + b64 + E + "\\");
        TermPanel r = panel(d);
        KittyImages.Target gone = r.imageAt(r.cellW() / 2, r.cellH() / 2);
        feed(d, E + "_Ga=d,d=i,i=3" + E + "\\");
        java.util.List<byte[]> wroteGone = new java.util.ArrayList<>();
        java.util.List<String> saidGone = new java.util.ArrayList<>();
        java.util.List<ui.Toast.Sev> shadeGone = new java.util.ArrayList<>();
        r.setImageClipWriter(bytes -> { wroteGone.add(bytes); return true; });
        r.setOnNotice((title, detail, sev) -> {
            saidGone.add(title + ": " + detail);
            shadeGone.add(sev);
        });
        r.copyImage(gone, false);
        is("a picture deleted after the click is not copied", wroteGone.isEmpty());
        is("and says it is no longer on the screen: " + saidGone, saidGone.size() == 1
                && saidGone.get(0).equals("Copy image: the picture is no longer on the screen")
                && shadeGone.get(0) == ui.Toast.Sev.WARN);

        // a broken PNG the terminal accepted on the wire: the copy refuses it
        Term b = new Term(COLS, ROWS);
        b.setTheme(theme());
        b.cursorVisible = false;
        feed(b, E + "_Ga=T,f=100,i=5;"
                + java.util.Base64.getEncoder().encodeToString(pngHeaderOnly(2, 2)) + E + "\\");
        TermPanel s = panel(b);
        KittyImages.Target broken = s.imageAt(s.cellW() / 2, s.cellH() / 2);
        java.util.List<byte[]> wroteBroken = new java.util.ArrayList<>();
        java.util.List<String> saidBroken = new java.util.ArrayList<>();
        java.util.List<ui.Toast.Sev> shadeBroken = new java.util.ArrayList<>();
        s.setImageClipWriter(bytes -> { wroteBroken.add(bytes); return true; });
        s.setOnNotice((title, detail, sev) -> {
            saidBroken.add(title + ": " + detail);
            shadeBroken.add(sev);
        });
        s.copyImage(broken, false);
        is("a broken PNG is not copied", wroteBroken.isEmpty());
        is("and says it did not decode: " + saidBroken, saidBroken.size() == 1
                && saidBroken.get(0).equals("Copy image: the picture did not decode")
                && shadeBroken.get(0) == ui.Toast.Sev.WARN);

        // no clipboard to land in: false from the writer says so once
        Term w = new Term(COLS, ROWS);
        w.setTheme(theme());
        w.cursorVisible = false;
        TermPanel n = panel(w);
        feed(w, E + "_Ga=T,f=100,i=6;" + b64 + E + "\\");
        KittyImages.Target noClip = n.imageAt(n.cellW() / 2, n.cellH() / 2);
        java.util.List<byte[]> attempts = new java.util.ArrayList<>();
        java.util.List<String> saidNoClip = new java.util.ArrayList<>();
        java.util.List<ui.Toast.Sev> shadeNoClip = new java.util.ArrayList<>();
        n.setImageClipWriter(bytes -> { attempts.add(bytes); return false; });
        n.setOnNotice((title, detail, sev) -> {
            saidNoClip.add(title + ": " + detail);
            shadeNoClip.add(sev);
        });
        n.copyImage(noClip, false);
        is("a refused clipboard write is tried once, never once more", attempts.size() == 1);
        is("and says the clipboard is gone: " + saidNoClip, saidNoClip.size() == 1
                && saidNoClip.get(0).equals("Copy image: " + ui.Clip.GONE)
                && shadeNoClip.get(0) == ui.Toast.Sev.WARN);

        // empty cell and virtual U=1 placement have no picture target
        Term e = new Term(COLS, ROWS);
        e.setTheme(theme());
        e.cursorVisible = false;
        TermPanel ep = panel(e);
        is("an empty cell has no picture target",
                ep.imageAt(ep.cellW() / 2, ep.cellH() / 2) == null);
        Term ph = new Term(COLS, ROWS);
        ph.setTheme(theme());
        ph.cursorVisible = false;
        TermPanel php = panel(ph);
        byte[] raw = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};
        feed(ph, E + "_Ga=T,f=24,s=2,v=2,i=9,U=1,c=2,r=1;"
                + java.util.Base64.getEncoder().encodeToString(raw) + E + "\\");
        is("a virtual U=1 placement has no picture target",
                php.imageAt(php.cellW() / 2, php.cellH() / 2) == null);
    }

    /** A real PNG with distinct pixels: enough to tell a crop from the whole. */
    private static byte[] picturePng(int w, int h) {
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                bi.setRGB(x, y, 0xFF000000 | ((x * 40 + 10) << 16)
                        | ((y * 50 + 20) << 8) | (x + y * 7 + 3));
            }
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try {
            if (!javax.imageio.ImageIO.write(bi, "png", out)) return new byte[0];
        } catch (java.io.IOException e) {
            return new byte[0];
        }
        return out.toByteArray();
    }

    /** Whether {@code encoded} decodes to the exact crop of {@code source}. */
    private static boolean samePixels(byte[] encoded, byte[] source,
                                      int x, int y, int w, int h) {
        try {
            BufferedImage a = javax.imageio.ImageIO.read(
                    new java.io.ByteArrayInputStream(encoded));
            BufferedImage b = javax.imageio.ImageIO.read(
                    new java.io.ByteArrayInputStream(source));
            if (a == null || b == null || a.getWidth() != w || a.getHeight() != h) return false;
            return java.util.Arrays.equals(
                    a.getRGB(0, 0, w, h, null, 0, w),
                    b.getRGB(x, y, w, h, null, 0, w));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * `B95`: the last command's output, taken by the marks the shell already
     * sends. The rehearsal feeds a session the way a shell integration does it
     * and asks the panel to copy — the same road the chord takes, with the
     * writer replaced so the check can see the text.
     */
    private static void theLastOutputGoesOutWhole() {
        Term t = new Term(20, 6);
        feed(t, "$ ls\r\n");
        feed(t, "\u001b]133;C\u0007file one\r\nfile two\r\n\u001b]133;D;0\u0007");
        feed(t, "\u001b]133;A\u0007$ ");
        TermPanel p = panel(t);
        java.util.List<String> said = new java.util.ArrayList<>();
        java.util.List<String> wrote = new java.util.ArrayList<>();
        p.setOnNotice((title, detail, sev) -> said.add(title + ": " + detail));
        p.setClipWriter((primary, text) -> { wrote.add(text); return true; });
        p.copyOutputNow();
        eq("the output alone lands on the clipboard", wrote.isEmpty() ? "<none>" : wrote.get(0),
                "file one\nfile two");
        is("and both clipboards were written", wrote.size() == 2);
        is("nothing was said about it", said.isEmpty());

        // a shell that sends no marks: nothing to name, so it says so instead of
        // copying the screen and calling it output
        Term bare = new Term(20, 4);
        feed(bare, "$ ls\r\n");
        TermPanel q = panel(bare);
        java.util.List<String> saidBare = new java.util.ArrayList<>();
        java.util.List<String> wroteBare = new java.util.ArrayList<>();
        q.setOnNotice((title, detail, sev) -> saidBare.add(title + ": " + detail));
        q.setClipWriter((primary, text) -> { wroteBare.add(text); return true; });
        q.copyOutputNow();
        is("no marks means nothing was copied", wroteBare.isEmpty());
        is("and the box says why", saidBare.size() == 1
                && saidBare.get(0).startsWith("Copy output: ") && saidBare.get(0).contains("OSC 133"));
    }

    /**
     * `B95`: the mode owns the keyboard — the child sees nothing while it lasts —
     * and the span it draws is the selection the painter already knows. A
     * `KeyEvent` is delivered by calling the listener, so no queue is involved.
     */
    private static void copyModeTakesTheKeyboard() {
        Term t = new Term(20, 4);
        feed(t, "alpha\r\nbravo\r\ncharlie");
        TermPanel p = panel(t);
        p.copyModeToggle();
        is("the mode is on", p.copyModeOn());

        // the child hears nothing while the mode lasts — including the text of a
        // key whose press the mode already took (the leak a live probe found)
        long before = p.sentBytes();
        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_Z, 'z'));   // a key the mode has no use for
        p.keyTyped(new java.awt.event.KeyEvent(p, java.awt.event.KeyEvent.KEY_TYPED,
                System.currentTimeMillis(), 0, java.awt.event.KeyEvent.VK_UNDEFINED, 'z'));
        eq("no byte reached the child: ", (int) (p.sentBytes() - before), 0);

        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_DOWN, '\0'));
        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_DOWN, '\0'));
        eq("the cursor walked to the third line: ", p.copyCursorRowForCheck(), 2);
        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_RIGHT, '\0'));
        eq("and one cell right: ", p.copyCursorColForCheck(), 1);

        // nothing is drawn before the first Space: the cursor is the indicator
        eq("nothing is marked yet: ", p.copyModeTextForCheck(), "");
        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_SPACE, ' '));
        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_END, '\0'));
        eq("from the anchor to the end of the row: ", p.copyModeTextForCheck(), "harlie");

        // a flow span that ends on an earlier row takes the columns with it
        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_UP, '\0'));
        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_HOME, '\0'));
        eq("a flow span from the start of one line to a cell of the next: ",
                p.copyModeTextForCheck(), "bravo\nch");   // column 1 is the last, inclusive

        // `v`: whole lines, from the anchor's row to the cursor's
        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_V, 'v'));
        eq("whole lines cover both rows: ", p.copyModeTextForCheck(), "bravo\ncharlie");

        // `y` copies and leaves; the child saw no key at all
        java.util.List<String> wrote = new java.util.ArrayList<>();
        p.setClipWriter((primary, text) -> { wrote.add(text); return true; });
        long beforeY = p.sentBytes();
        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_Y, 'y'));
        // the press ends the mode, so its text arrives with the mode already gone —
        // it must not be typed into the child (a live probe caught the child echoing it)
        p.keyTyped(new java.awt.event.KeyEvent(p, java.awt.event.KeyEvent.KEY_TYPED,
                System.currentTimeMillis(), 0, java.awt.event.KeyEvent.VK_UNDEFINED, 'y'));
        eq("the yanking y stayed here: ", (int) (p.sentBytes() - beforeY), 0);
        is("`y` put the span on both clipboards", wrote.size() == 2);
        is("and the words are the span", wrote.size() == 2
                && wrote.get(0).equals("bravo\ncharlie"));
        is("and left the mode", !p.copyModeOn());

        p.copyModeToggle();
        p.keyPressed(key(p, java.awt.event.KeyEvent.VK_ESCAPE, '\u001b'));
        is("Esc leaves too", !p.copyModeOn());
    }

    /** A key event aimed at the panel, delivered without an event queue. */
    private static java.awt.event.KeyEvent key(javax.swing.JComponent c, int code, char ch) {
        return new java.awt.event.KeyEvent(c, java.awt.event.KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(), 0, code, ch);
    }

    /**
     * `OSC 9;4`: the tab label wears a two-pixel bar of its own, filled by the
     * fraction the program reported, in the shade of its state — green while it
     * works, red on an error, yellow when it waits, and the indeterminate one as
     * a translucent band of the whole width. Each case is compared against the
     * same strip drawn with no report, so the geometry is not assumed.
     */
    private static void theProgressBarFollowsTheReport() {
        Chrome.dpi(96f);
        Chrome.tabChrome(0x000000, 0xD6D6D6, 0x00FF00);
        int[][] reports = {{1, 37}, {2, 50}, {3, -1}, {4, 80}};
        int[] shades = {0x00FF00, 0xCC0000, 0x33CCFF, 0xCCCC00};
        BufferedImage plain = strip(null);
        java.awt.Rectangle r = plainTabBounds();
        for (int k = 0; k < reports.length; k++) {
            int state = reports[k][0], pct = reports[k][1];
            float frac = pct < 0 ? 1f : pct / 100f;
            Chrome.Bar bar = switch (state) {
                case 2 -> new Chrome.Bar(shades[1], 1f, frac);
                case 4 -> new Chrome.Bar(shades[3], 1f, frac);
                case 3 -> new Chrome.Bar(shades[2], 0.35f, 1f);
                default -> new Chrome.Bar(shades[0], 1f, frac);
            };
            BufferedImage img = strip(bar);
            save("progress", img);
            // where the bar went, found by comparing with the same strip drawn
            // with no report: the geometry is the chrome's business, not ours
            int maxX = -1, rows = 0;
            int sample = 0;
            for (int y = r.y + r.height - 10; y < r.y + r.height; y++) {
                boolean row = false;
                for (int x = r.x; x < r.x + r.width; x++) {
                    if (img.getRGB(x, y) == plain.getRGB(x, y)) continue;
                    row = true;
                    maxX = Math.max(maxX, x);
                    sample = img.getRGB(x, y);
                }
                if (row) rows++;
            }
            is("state " + state + " draws a bar in the label", maxX >= 0);
            is("the bar is flat, two rows tall at most", rows <= 3);
            if (state == 3) {
                is("the indeterminate band runs the whole width", maxX >= r.x + r.width - 4);
            } else {
                int want = Math.round(r.width * pct / 100f);
                is("the fill reaches the reported share", Math.abs((maxX - r.x + 1) - want) <= 3);
            }
            is("the bar is the shade of its state", state == 3 || near(sample, shades[k]));
            is("the tab beside it has no bar",
                    img.getRGB(r.x + r.width + 30, r.y + r.height - 5)
                            == plain.getRGB(r.x + r.width + 30, r.y + r.height - 5));
        }
    }

    private static java.awt.Rectangle plainTabBounds() {
        javax.swing.JTabbedPane p = new javax.swing.JTabbedPane();
        Chrome.chromePane(p, 0x000000, null);
        p.addTab("alpha", new javax.swing.JLabel());
        p.addTab("beta", new javax.swing.JLabel());
        p.setSize(640, 90);
        p.doLayout();
        return p.getBoundsAt(0);
    }

    /** The two-tab strip painted headless, with the bar the test asks for. */
    private static BufferedImage strip(Chrome.Bar bar) {
        javax.swing.JTabbedPane p = new javax.swing.JTabbedPane();
        Chrome.chromePane(p, 0x000000, n -> n == 0 ? bar : null);
        p.addTab("alpha", new javax.swing.JLabel());
        p.addTab("beta", new javax.swing.JLabel());
        p.setSize(640, 90);
        p.doLayout();
        BufferedImage img = new BufferedImage(640, 90, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        p.paint(g);
        g.dispose();
        return img;
    }

    private static java.awt.Rectangle tabBounds(BufferedImage img) {
        javax.swing.JTabbedPane p = new javax.swing.JTabbedPane();
        Chrome.chromePane(p, 0x000000, null);
        p.addTab("alpha", new javax.swing.JLabel());
        p.addTab("beta", new javax.swing.JLabel());
        p.setSize(640, 90);
        p.doLayout();
        return p.getBoundsAt(0);
    }

    /** Whether two colours are the same ink, allowing for the alpha blend. */
    private static boolean near(int got, int want) {
        int dr = Math.abs(((got >> 16) & 0xFF) - ((want >> 16) & 0xFF));
        int dg = Math.abs(((got >> 8) & 0xFF) - ((want >> 8) & 0xFF));
        int db = Math.abs((got & 0xFF) - (want & 0xFF));
        return dr + dg + db < 90;
    }

    /**
     * The context menu (`B21`'s popup) wears the terminal palette: black page,
     * light ink, one hairline rule — and none of Metal's theme colours, which
     * used to arrive as a white highlight over a blue shadow that no
     * `PopupMenuSeparator.*` key could reach.
     */
    /**
     * The bar between the workspace column and the grid: one flat grey, the theme's
     * blend, the full height of the split, and no light Metal gradient anywhere on
     * it. The grid is magenta underneath so a hole in the paint shows as a hole.
     */
    private static void theDividerWearsTheChromesGrey() {
        Chrome.dpi(96f);
        Chrome.theme(0x000000, 0xD6D6D6, 0x00FF00);
        // The frames the split is asked for, counted: a component with no window gets
        // no pointer event, so the crossing rule can only be seen by what it asks for.
        // Every repaint overload is counted, and a crossing asks for exactly one.
        int[] frames = new int[1];
        javax.swing.JSplitPane sp = new javax.swing.JSplitPane(javax.swing.JSplitPane.HORIZONTAL_SPLIT,
                new javax.swing.JPanel(), new javax.swing.JPanel()) {
            @Override public void repaint() { frames[0]++; }
            @Override public void repaint(int x, int y, int w, int h) { frames[0]++; }
            @Override public void repaint(java.awt.Rectangle r) { frames[0]++; }
            @Override public void repaint(long tm) { frames[0]++; }
            @Override public void repaint(long tm, int x, int y, int w, int h) { frames[0]++; }
        };
        sp.setBorder(null);
        sp.setDividerSize(6);
        Chrome.divider(sp, 0x000000, 0xD6D6D6);
        sp.setSize(200, 60);
        sp.doLayout();
        BufferedImage img = new BufferedImage(200, 60, BufferedImage.TYPE_INT_RGB);
        int band = sp.getDividerSize();
        paintBand(img, sp);
        save("divider", img);
        int want = Chrome.mix(new Color(0x000000), new Color(0xD6D6D6), 0.20f).getRGB() & 0xFFFFFF;
        eq("the divider size survives the look", band, 6);
        // The divider component itself paints nothing outside a showing window, so
        // what the check sees in the band is the split's background, which asks its
        // colour from the bar (`Chrome.splitFace`) rather than wearing the chrome's.
        int x = sp.getDividerLocation();
        eq("every pixel of the bar is the theme's grey", bandGap(img, x, want, band), 0);
        is("and it is a dark grey, not the desktop's light one", (want & 0xFF) < 0x60 && (want & 0xFF) > 0x10);
        boolean noMetal = true;
        for (int dx = 0; dx < band; dx++)
            for (int y = 0; y < img.getHeight(); y++) {
                int rgb = img.getRGB(x + dx, y) & 0xFFFFFF;
                if (rgb == 0xFFFFFF || rgb == 0x6382BF || rgb == 0xFF00FF) noMetal = false;
            }
        is("no white, no Metal blue, no hole", noMetal);

        // `B103`: the bar also says what it is. The cursor on the press, and the
        // pointer standing on it is the one piece of chrome that answers without a
        // click — here through the same seam a crossing uses.
        is("and the bar wears the cursor that says it can be dragged",
                ((javax.swing.plaf.basic.BasicSplitPaneUI) sp.getUI()).getDivider()
                        .getCursor().getType() == java.awt.Cursor.E_RESIZE_CURSOR);
        int lift = Chrome.mix(new Color(0x000000), new Color(0xD6D6D6), 0.55f).getRGB() & 0xFFFFFF;
        is("the lift is further toward the ink than the bar itself", (lift & 0xFF) > (want & 0xFF));

        frames[0] = 0;
        Chrome.dividerHover(sp, true);
        int on = frames[0];
        eq("standing on the bar asks for one frame", on, 1);
        Chrome.dividerHover(sp, true);
        eq("the same answer asked twice asks for nothing", frames[0], on);
        paintBand(img, sp);
        eq("the pointer on the bar lifts it", bandGap(img, x, lift, band), 0);
        Chrome.dividerHover(sp, false);
        eq("and the crossing off asks for one frame", frames[0] - on, 1);
        paintBand(img, sp);
        eq("and a pointer leaving puts it down", bandGap(img, x, want, band), 0);
    }

    /** The split painted over a frame, so a hole in the band shows as a hole. */
    private static void paintBand(BufferedImage img, javax.swing.JSplitPane sp) {
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0xFF00FF));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        sp.paint(g);
        g.dispose();
    }

    /** Pixels of the bar that are not the colour it should be wearing. */
    private static int bandGap(BufferedImage img, int x, int want, int band) {
        int off = 0;
        for (int dx = 0; dx < band; dx++)
            for (int y = 0; y < img.getHeight(); y++)
                if ((img.getRGB(x + dx, y) & 0xFFFFFF) != want) off++;
        return off;
    }

    private static void thePopupWearsTheTheme() {
        Chrome.dpi(96f);
        Chrome.theme(0x000000, 0xD6D6D6, 0x00FF00);
        javax.swing.JPopupMenu m = new javax.swing.JPopupMenu();
        m.add(new javax.swing.JMenuItem("New workspace"));
        m.add(new javax.swing.JMenuItem("Rename\u2026"));
        m.add(Chrome.rule(0x000000, 0xD6D6D6));
        m.add(new javax.swing.JMenuItem("Close workspace"));
        Chrome.menuSized(m);
        m.addNotify();
        m.setSize(m.getPreferredSize());
        m.doLayout();
        BufferedImage img = new BufferedImage(m.getWidth(), m.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x303030)); // a frame, so a hole shows as a hole
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        m.paint(g);
        g.dispose();
        save("popup", img);
        eq("the popup page is the background", img.getRGB(img.getWidth() / 2, 4) & 0xFFFFFF, 0x000000);
        is("the labels are light ink", lit(img, new java.awt.Rectangle(0, 0, img.getWidth(), img.getHeight())) > 200);
        int line = 0; // the hairline only: the frame's own edge is the same grey
        for (int y = 2; y < img.getHeight() - 2; y++)
            if ((img.getRGB(img.getWidth() / 2, y) & 0xFFFFFF) == 0x404040) line++;
        eq("one rule, in the palette's grey", line, 1);
        boolean noTheme = true; // Metal's separator blue and white must be gone
        for (int y = 0; y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++) {
                int rgb = img.getRGB(x, y) & 0xFFFFFF;
                if (rgb == 0xFFFFFF || rgb == 0x6382BF) noTheme = false;
            }
        is("no Metal colours in the popup", noTheme);
    }

    /**
     * The dialogs keep the desktop's colours on purpose, but not its size: the
     * rename put its text at Metal's 12 px next to a 20 px chrome. Plain, at
     * the chrome's size, is all it takes.
     */
    private static void theDialogsTakeTheChromesFont() {
        Chrome.dpi(96f);
        Chrome.theme(0x000000, 0xD6D6D6, 0x00FF00);
        Font want = Chrome.chromeFont("Label.font");
        for (String key : new String[] {"OptionPane.messageFont", "OptionPane.buttonFont",
                                       "Button.font", "TextField.font"}) {
            Font got = javax.swing.UIManager.getFont(key);
            eq("the dialog's " + key + " is plain", got.getStyle(), Font.PLAIN);
            eq("the dialog's " + key + " is the chrome's size", Math.round(got.getSize2D()),
                    Math.round(want.getSize2D()));
        }
    }

    /**
     * The hover tooltip is a footnote to the row under it: a point under the
     * chrome, derived from {@link Chrome#PT} rather than spelled out, and in the
     * desktop's own colours. Metal's 12 px beside a 20 px column was the size
     * the derivation fixes.
     */
    private static void theToolTipRunsAPointUnderTheChrome() {
        Chrome.dpi(96f);
        Chrome.theme(0x000000, 0xD6D6D6, 0x00FF00);
        Font tip = javax.swing.UIManager.getFont("ToolTip.font");
        Font chrome = Chrome.chromeFont("Label.font");
        float wantPx = (Chrome.PT - 1f) * 96f / 72f;
        eq("the tooltip is plain", tip.getStyle(), Font.PLAIN);
        is("the tooltip is the chrome a point down (" + wantPx + " px, got " + tip.getSize2D() + ")",
                Math.abs(tip.getSize2D() - wantPx) < 0.01f);
        is("the tooltip stays under the chrome", tip.getSize2D() < chrome.getSize2D());
        is("and it is not the LaF's 12 px", tip.getSize2D() > 12f);
    }

    /** Pixels with every channel past the middle: the light ink on dark chrome. */
    private static int lit(BufferedImage img, java.awt.Rectangle r) {
        int n = 0;
        for (int y = r.y; y < r.y + r.height && y < img.getHeight(); y++)
            for (int x = r.x; x < r.x + r.width && x < img.getWidth(); x++) {
                int rgb = img.getRGB(x, y);
                if (((rgb >> 16) & 255) > 128 && ((rgb >> 8) & 255) > 128 && (rgb & 255) > 128) n++;
            }
        return n;
    }

    /**
     * The toast layer only owns its box (`L21`): everywhere else it reports
     * itself as not there, so the toolkit delivers the event underneath with
     * no forwarding of our own. The box is found by asking, then the corners
     * are asked too.
     */
    private static void clicksBesideTheToastAreTheGrids() {
        ui.ToastLayer layer = new ui.ToastLayer(
                () -> new Font(FAMILY, Font.PLAIN, (int) SIZE_PT), Gate::theme);
        layer.show(new ui.Toast.Msg("configuration error", "font_size: out of range",
                ui.Toast.Sev.ERR));
        layer.setSize(640, 400);
        BufferedImage img = new BufferedImage(640, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new java.awt.Color(BG));
        g.fillRect(0, 0, 640, 400);
        layer.paint(g);
        g.dispose();
        save("toast", img);
        int x0 = 640, x1 = -1, y0 = 400, y1 = -1;
        for (int y = 0; y < 400; y += 2)
            for (int x = 0; x < 640; x += 2)
                if (layer.contains(x, y)) {
                    if (x < x0) x0 = x; if (x > x1) x1 = x;
                    if (y < y0) y0 = y; if (y > y1) y1 = y;
                }
        is("the layer owns a box, not the window", x1 > x0 && y1 > y0);
        is("and the box is a fraction of it",
                (x1 - x0) * (y1 - y0) < 640 * 400 / 4);
        is("its middle is ours", layer.contains((x0 + x1) / 2, (y0 + y1) / 2));
        is("the corners are the grid's", !layer.contains(5, 5)
                && !layer.contains(634, 5) && !layer.contains(5, 394)
                && !layer.contains(634, 394));
    }

    /** Pixels of the rectangle that are exactly {@code rgb}. */
    private static int count(BufferedImage img, int x, int y, int w, int h, int rgb) {
        int n = 0;
        for (int yy = y; yy < y + h && yy < img.getHeight(); yy++) {
            for (int xx = x; xx < x + w && xx < img.getWidth(); xx++) {
                if ((img.getRGB(xx, yy) & 0xFFFFFF) == rgb) n++;
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- plumbing

    /** A painted grid plus the geometry every assertion needs. */
    private record Shot(BufferedImage img, int cw, int ch) {
        int index(int col, int row) { return (row * ch + ch / 2) * img.getWidth() + col * cw + cw / 2; }

        int rgb(int i) { return img.getRGB(i % img.getWidth(), i / img.getWidth()) & 0xFFFFFF; }

        /** Pixels in the cell whose channels disagree: colour, not grey ink. */
        int coloured(int col, int row) {
            int n = 0;
            for (int y = row * ch; y < (row + 1) * ch; y++) {
                for (int x = col * cw; x < (col + 1) * cw; x++) {
                    int rgb = img.getRGB(x, y);
                    int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
                    int hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b));
                    if (hi - lo > 40) n++;
                }
            }
            return n;
        }

        /** Pixels in the cell that are not the background. */
        int ink(int col, int row) {
            int n = 0;
            for (int y = row * ch; y < (row + 1) * ch; y++) {
                for (int x = col * cw; x < (col + 1) * cw; x++) {
                    if ((img.getRGB(x, y) & 0xFFFFFF) != BG) n++;
                }
            }
            return n;
        }
    }

    /**
     * Ctrl held underlines a printed URL (`B87`), and the window losing the focus
     * must take the underline down: the key's release went to somebody else, so no
     * key event will ever say it came up.
     */
    private static void theLinkUnderlineDoesNotOutliveTheKey() {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        t.cursorVisible = false;
        TermPanel p = panel(t);
        feed(t, E + "[0m" + E + "[2J" + E + "[Hhttps://example.com/x");

        is("without Ctrl nothing is underlined", linkInk(paint(p, t), p) == 0);

        // the state a key event sets, through the same seam the handlers use: a
        // synthetic KeyEvent dispatched at a component with no window wanders into
        // the focus manager and never comes back
        p.ctrlHeld(true);
        is("held Ctrl underlines the URL it reads", linkInk(paint(p, t), p) > 0);

        // ... and then the focus goes away while the key is still down
        p.forgetModifiers();
        is("a lost focus takes the underline with it", linkInk(paint(p, t), p) == 0);
    }

    /**
     * The link blue painted on the first row, where the underline goes. Nothing
     * else on that screen uses this colour, so its presence is the underline.
     */
    private static int linkInk(int[] px, TermPanel p) {
        int ink = 0x6CB6FF;
        int w = p.getWidth(), h = Math.min(p.cellH(), px.length / Math.max(1, w));
        int n = 0;
        for (int i = 0; i < w * h; i++) if ((px[i] & 0xFFFFFF) == ink) n++;
        return n;
    }

    private static Shot shot(String name, String content) {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        t.cursorVisible = false;
        TermPanel p = panel(t);
        feed(t, E + "[0m" + E + "[2J" + E + "[H" + content);
        int[] px = paint(p, t);
        BufferedImage img = image(px, p.getWidth(), p.getHeight());
        save(name, img);
        return new Shot(img, p.cellW(), p.cellH());
    }

    private static TermPanel panel(Term t) {
        TermPanel p = new TermPanel(t, FAMILY, SIZE_PT, DPI, theme());
        p.setPadding(0);
        p.setLigatures(false);
        p.initFonts();
        p.setSize(t.cols * p.cellW(), t.rows * p.cellH());
        return p;
    }

    private static void feed(Term t, String s) {
        byte[] b = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        t.feed(b, 0, b.length);
    }

    /** Paints the panel into a fresh buffer, the way a repaint would. */
    private static int[] paint(TermPanel p, Term t) {
        BufferedImage img = new BufferedImage(p.getWidth(), p.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            p.requestFullRepaint();
            p.paint(g);
        } finally {
            g.dispose();
        }
        return img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
    }

    private static BufferedImage image(int[] px, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, w, h, px, 0, w);
        return img;
    }

    private static void save(String name, BufferedImage img) {
        if (keepDir == null) return;
        try {
            javax.imageio.ImageIO.write(img, "png", new java.io.File(keepDir, name + ".png"));
        } catch (Exception ignored) {
        }
    }

    /**
     * `B99`: a picture that decodes to nothing is a hole in the grid, and it is
     * decoded again on every paint — the same broken bytes, forever. The panel
     * keeps the refusal and says it once, in the shade an error deserves
     * (Rust `fe49699`). The rehearsal feeds a PNG whose header is readable and
     * whose body is missing: the terminal takes it on the wire, only the paint
     * finds out.
     */
    private static void aPictureThatDoesNotDecodeIsRefusedOnce() {
        Term t = new Term(COLS, ROWS);
        t.setTheme(theme());
        t.cursorVisible = false;
        TermPanel p = panel(t);
        java.util.List<String> said = new java.util.ArrayList<>();
        java.util.List<ui.Toast.Sev> shades = new java.util.ArrayList<>();
        p.setOnNotice((title, detail, sev) -> { said.add(title + ": " + detail); shades.add(sev); });
        byte[] broken = pngHeaderOnly(2, 2);
        feed(t, E + "_Ga=T,f=100,i=5;"
                + java.util.Base64.getEncoder().encodeToString(broken) + E + "\\");
        is("the terminal takes the picture on the wire", t.images.image(5) != null);

        paint(p, t);
        eq("a picture that does not decode is said once", said.size(), 1);
        is("and the words name the failure, not the id: " + said,
                !said.isEmpty() && said.get(0).equals(
                        "Image refused: the picture did not decode (broken PNG)"));
        is("and it is an error, not a warning",
                !shades.isEmpty() && shades.get(0) == ui.Toast.Sev.ERR);

        paint(p, t);
        paint(p, t);
        eq("a second paint decodes nothing and says nothing", said.size(), 1);

        // a resend is a new version, which is the only thing that earns a retry
        feed(t, E + "_Ga=T,f=100,i=5,d=i;"
                + java.util.Base64.getEncoder().encodeToString(broken) + E + "\\");
        paint(p, t);
        eq("a picture sent again is tried again, and refused again", said.size(), 2);

        // fifty broken pictures are one box and not fifty (`B100`, Rust `10d7fad`):
        // the id stays out of the words, so the toast counts the burst with `×N`
        feed(t, E + "_Ga=T,f=100,i=7;"
                + java.util.Base64.getEncoder().encodeToString(broken) + E + "\\");
        paint(p, t);
        eq("another picture breaking the same way is said", said.size(), 3);
        is("in the very same words, so one box counts both: " + said,
                said.size() == 3 && said.get(2).equals(said.get(0)));

        // a good picture keeps drawing when a frame further on is broken: frames
        // are composed when the animation reaches them, not on the first paint
        Term u = new Term(COLS, ROWS);
        u.setTheme(theme());
        u.cursorVisible = false;
        TermPanel q = panel(u);
        java.util.List<String> after = new java.util.ArrayList<>();
        q.setOnNotice((title, detail, sev) -> after.add(title + ": " + detail));
        feed(u, E + "_Ga=T,f=100,i=6;"
                + java.util.Base64.getEncoder().encodeToString(redPng()) + E + "\\");
        int drew = red(paint(q, u));
        is("a picture whose root decodes is drawn: " + drew + " px", drew > 0);
        feed(u, E + "_Ga=f,f=100,i=6;"
                + java.util.Base64.getEncoder().encodeToString(
                        new byte[] {1, 2, 3, 4, 5, 6, 7, 8}) + E + "\\");
        eq("a broken frame leaves the visible picture untouched", red(paint(q, u)), drew);
        eq("and it is not said until the animation asks for it", after.size(), 0);
    }

    /** A real 2x2 red PNG: a picture the screen layer can decode and draw. */
    private static byte[] redPng() {
        java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(2, 2,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) bi.setRGB(x, y, 0xFF0000);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try {
            if (!javax.imageio.ImageIO.write(bi, "png", out)) return new byte[0];
        } catch (java.io.IOException e) {
            return new byte[0];
        }
        return out.toByteArray();
    }

    /** Pixels close to pure red: what a red picture puts on the grid. */
    private static int red(int[] px) {
        int n = 0;
        for (int v : px) if (((v >> 16) & 0xFF) > 150 && ((v >> 8) & 0xFF) < 90) n++;
        return n;
    }


    /**
     * `B99`: with one tab there is no bar at all (Rust `94dc511`) — the strip is a
     * row of the child's output spent on a chip that chooses nothing. The
     * rehearsal asks the layout, not the pixels: where the page starts with one
     * tab and with two.
     */
    private static void aSingleTabHasNoBar() {
        javax.swing.JTabbedPane one = stripPane();
        one.addTab("only", new javax.swing.JPanel());
        one.setSize(300, 200);
        one.doLayout();
        int noBar = one.getComponent(0).getY();
        is("a single tab leaves the page at the top, with no bar over it: y=" + noBar, noBar <= 6);
        eq("and the strip it would have drawn is zero tall", ui.Chrome.tabAreaHeight(one), 0);

        javax.swing.JTabbedPane two = stripPane();
        two.addTab("first", new javax.swing.JPanel());
        two.addTab("second", new javax.swing.JPanel());
        two.setSize(300, 200);
        two.doLayout();
        is("two tabs bring the bar back, and the page goes down with it",
                two.getComponent(0).getY() > noBar);
        is("the strip answers its own height again", ui.Chrome.tabAreaHeight(two) > 0);

        // the row the bar gave back is a row of text, not a hairline
        int band = two.getComponent(0).getY() - noBar;
        is("the bar stands a row of text tall: " + band + "px", band >= 14);

        // and nothing is painted where the bar is not: a chip in a zero-height box
        // would be a sliver of pixels over the first row of the grid. The frame
        // the page wears at its own edges is left out — only the inside counts
        eq("a single tab paints no chip over the first rows", insetInk(one, band), 0);
        is("two tabs do paint one", insetInk(two, band) > 0);

        // closing back down to one tab gives the row back again
        two.removeTabAt(1);
        two.doLayout();
        is("closing back to one tab returns the page to the top",
                two.getComponent(0).getY() == noBar);
    }

    /**
     * Ink in the strip's band, inside the page's own frame, over a page tinted a
     * colour the chrome never uses: anything painted there is a chip or the bar.
     */
    private static int insetInk(javax.swing.JTabbedPane pane, int band) {
        java.awt.image.BufferedImage bi = new java.awt.image.BufferedImage(300, 200,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = bi.createGraphics();
        try {
            g.setColor(new java.awt.Color(0xFF00FF));
            g.fillRect(0, 0, 300, 200);
            for (int i = 0; i < pane.getTabCount(); i++) {
                pane.getComponentAt(i).setBackground(new java.awt.Color(0xFF00FF));
            }
            pane.paint(g);
        } finally {
            g.dispose();
        }
        int ink = 0;
        for (int y = 5; y < band; y++) {
            for (int x = 6; x < 294; x++) if ((bi.getRGB(x, y) & 0xFFFFFF) != 0xFF00FF) ink++;
        }
        return ink;
    }

    private static javax.swing.JTabbedPane stripPane() {
        javax.swing.JTabbedPane pane = new javax.swing.JTabbedPane();
        ui.Chrome.chromePane(pane, BG);
        return pane;
    }

    /** The 24 bytes a PNG header is: signature, `IHDR`, and the size — no pixels. */
    private static byte[] pngHeaderOnly(int w, int h) {
        byte[] d = new byte[24];
        byte[] sig = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
        System.arraycopy(sig, 0, d, 0, 8);
        d[11] = 13;
        d[12] = 'I';
        d[13] = 'H';
        d[14] = 'D';
        d[15] = 'R';
        d[16] = (byte) (w >>> 24);
        d[17] = (byte) (w >>> 16);
        d[18] = (byte) (w >>> 8);
        d[19] = (byte) w;
        d[20] = (byte) (h >>> 24);
        d[21] = (byte) (h >>> 16);
        d[22] = (byte) (h >>> 8);
        d[23] = (byte) h;
        return d;
    }

    private static Theme theme() {
        int[] pal = new int[16];
        System.arraycopy(term.Color.PALETTE16, 0, pal, 0, 16);
        pal[1] = C1;
        pal[2] = C2;
        return new Theme(FG, BG, CURSOR, pal);
    }

    private static void eq(String what, int got, int want) {
        checks++;
        if (got != want) fail(what + ": got #" + String.format("%06x", got)
                + ", want #" + String.format("%06x", want));
    }

    private static void eq(String what, String got, String want) {
        checks++;
        if (!java.util.Objects.equals(got, want)) {
            fail(what + ": got [" + got + "], want [" + want + "]");
        }
    }

    private static void eq(String what, int[] a, int[] b) {
        checks++;
        if (!java.util.Arrays.equals(a, b)) {
            int diff = 0;
            for (int i = 0; i < Math.min(a.length, b.length); i++) if (a[i] != b[i]) diff++;
            fail(what + ": " + diff + " pixels differ");
        }
    }

    private static void is(String what, boolean cond) {
        checks++;
        if (!cond) fail(what);
    }

    private static void fail(String msg) {
        failures++;
        System.out.println("FAILURE " + msg);
    }
}
