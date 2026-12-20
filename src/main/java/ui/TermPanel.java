package ui;

import term.Links;
import term.Term;
import term.Color;
import term.Theme;
import term.WcWidth;
import term.KittyImages;
import term.Placeholder;
import term.Selection;
import render.FrameGate;
import prof.Prof;
import pty.ChildPty;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.font.LineMetrics;
import java.nio.charset.StandardCharsets;

public final class TermPanel extends JPanel implements KeyListener {

    private static final boolean LATENCY = Boolean.getBoolean("tortty.debug.latency");

    private final Term term;
    private String familyName;
    private float fontSizePt;
    private final float dpi;
    private Theme theme;
    private int padding;
    private boolean copyOnSelect = true;

    /**
     * Who takes a right-click on the grid (`B85`). The panel only says where and
     * when; the app decides whether the rows are the child's (it asked for the
     * mouse) or ours, and what they can do. It answers whether a menu actually
     * opened (`B99`): a press that shows nothing is the child's, as in Rust's
     * `open_menu`, so the panel can tell a menu it owns from a button it merely
     * swallowed. {@code null} turns it off.
     */
    private java.util.function.Predicate<java.awt.event.MouseEvent> popup;

    private float cw, ch;
    private float ascent;
    private Font plain, bold, italic, boldItalic;

    private ChildPty pty;
    private int pressedButton = -1;
    // keys held down, so AWT's repeated keyPressed becomes EV_REPEAT under flag 2
    private final java.util.HashSet<Integer> downKeys = new java.util.HashSet<>();
    private char kittyTypedChar; // text already sent as `CSI u`, dropped from keyTyped
    private long kittyTypedNanos;
    private char modeTypedChar;  // the press the mode took; its text follows the mode's death
    private long modeTypedNanos;
    private double wheelFrac, scrollFrac;
    private long lastWheelNanos;
    private int lastWheelDir;
    private boolean ctrlDown;
    private int selAX = -1, selBX = -1;
    private long selAbsAY = -1, selAbsBY = -1;
    private boolean selecting;
    /** The current drag is a rectangle (**Alt**+drag), not a flow to the text. */
    private boolean selBlock;
    // scrollback search (`L9`): one bar over the top right of the grid
    private JPanel findBar;
    private javax.swing.JTextField findField;
    private javax.swing.JLabel findCount;
    private java.util.List<Term.Hit> findHits = java.util.List.of();
    private int findAt = -1;
    /** The generation the hits were taken on; a resize or dropped history moves the lines. */
    private long findGen = -1, findEvicted = -1;
    private boolean[] hitMarks = new boolean[0];
    private long lastLayoutGen = -1;
    private boolean draggingScrollbar;
    private int scrollbarGrab;
    private static final int SCROLLBAR_W = 8;
    private java.util.function.BiConsumer<Integer, Integer> onGridChange;
    private Tell onNotice;
    /** Which clipboard failures already spoke (`B94`). */
    private final Clip clip = new Clip();
    /** Pictures that failed to decode, and the stamp that keeps them from being tried again (`B99`). */
    private final Pictures pictures = new Pictures();
    /** Where a copy goes; the toolkit unless a check says otherwise (`B94`). */
    private java.util.function.BiPredicate<Boolean, String> clipWriter = this::awtClipboard;
    /** Where an image copy goes; CLIPBOARD as image/png unless a check says otherwise. */
    private java.util.function.Predicate<byte[]> imageClipWriter = this::awtClipboardImage;
    /** The `image/png` flavor the clipboard advertises (an InputStream of PNG bytes). */
    private static final java.awt.datatransfer.DataFlavor PNG_FLAVOR = pngFlavor();

    private static java.awt.datatransfer.DataFlavor pngFlavor() {
        try {
            return new java.awt.datatransfer.DataFlavor("image/png;class=java.io.InputStream");
        } catch (ClassNotFoundException e) {
            return null;
        }
    }
    /**
     * The button whose press we consumed for ourselves — the menu, a link, the
     * middle paste (`B99`, Rust `B88`): it takes its own release with it, or a
     * child that holds the mouse reads a button coming up that it never saw go
     * down. Per button, since one press must not vouch for another's release.
     */
    private int pressOurs;

    private final java.util.HashMap<Integer, java.awt.Color> colorCache = new java.util.HashMap<>();
    private int lastPaintedCursorX = -1;    private int lastPaintedCursorY = -1;
    private boolean lastPaintedCursorVisible = false;
    private boolean blinkOn = true;
    /**
     * `B95`: copy-mode — a cursor over the grid and the scrollback that the child
     * never sees, its optional anchor, and the whole-lines shape. The mode owns
     * the keyboard while it lasts; the app's chords were already served, so
     * `Ctrl+Shift+F` still opens the search from inside it.
     */
    private boolean copyMode;
    private long copyLine;
    private int copyCol;
    private boolean copyHasAnchor;
    private long copyAnchorLine;
    private int copyAnchorCol;
    private boolean copyLines;
    private boolean damagePaintPending;
    private boolean fullPaintPending = true;
    /** Paintings the grid made, reported by the debug socket (`B90`). */
    public long paints;
    /** The draw gate (`L4`): on unless `--no-vsync` asked for painting flat out. */
    private boolean vsync = true;
    private final FrameGate frameGate = new FrameGate();
    private javax.swing.Timer frameTimer;
    private boolean[] paintRows = new boolean[0];
    private char[] runBuf = new char[0];
    private Font[] fallbackFonts = new Font[0];
    private final java.util.HashMap<Long, Font> glyphFontCache = new java.util.HashMap<>();
    /** Ligatures on (`B27`): a run of same-style cells is shaped as one text run. */
    private boolean ligatures;

    // kitty images: the root frame and every frame composed onto it, once per
    // (id, version), dropped when the image is sent again or the cap is passed
    private final java.util.HashMap<Integer, Pic> pics = new java.util.HashMap<>();

    /** One image's canvases: {@code canvas[0]} is the root, {@code canvas[i]} is frame {@code i+1}. */
    private static final class Pic {
        long version;
        int built;
        /** How many {@code a=c} compositions were already applied to the canvases. */
        int composed;
        java.awt.image.BufferedImage[] canvas;
    }

    private long lastClipSeq;
    private javax.swing.Timer blinkTimer, animTimer;

    public TermPanel(Term term, String familyName, float fontSizePt, float dpi, Theme theme) {
        this.term = term;
        this.familyName = familyName;
        this.fontSizePt = fontSizePt;
        this.dpi = dpi;
        this.theme = theme;
        setTheme(theme);
        setOpaque(true);
        setBackground(new java.awt.Color(theme.bg));
        // the find bar is a child at a fixed place, not a flow layout's next item
        setLayout(null);
        setFocusable(true);
        // Without this Swing eats Tab for focus traversal and the terminal never
        // sees 0x09 (the shell's completion, mc's panel switch).
        setFocusTraversalKeysEnabled(false);
        addKeyListener(this);
        addFocusListener(new java.awt.event.FocusAdapter() {
            // A key that goes down and never comes up (focus went away) must not
            // turn the next press into a repeat under kitty flag 2.
            // only the key bookkeeping: a workspace switch moves the focus between
            // panels and must not forget that Super is still down. The
            // window-level listener in `Main` handles a real deactivation.
            @Override public void focusLost(java.awt.event.FocusEvent e) {
                downKeys.clear();
                // the mode rides the tab in front; another tab, the find bar or
                // another window is out of its world (`B95`)
                exitCopyMode();
            }
        });
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { requestFocusInWindow(); }
            @Override public void mousePressed(MouseEvent e) {
                // the platform decides which button and which edge opens a menu,
                // and only a menu that actually opened is ours: a right press that
                // shows nothing is the child's, as in Rust's `open_menu`
                if (e.isPopupTrigger() && popup != null && popup.test(e)) {
                    pressOurs = e.getButton();
                    return;
                }
                requestFocusInWindow();
                syncSelectionGeneration();
                if (e.getButton() == MouseEvent.BUTTON1) {
                    Rectangle bar = scrollbarRect();
                    if (bar != null && e.getX() >= bar.x) {
                        if (e.getY() >= bar.y && e.getY() < bar.y + bar.height) {
                            scrollbarGrab = e.getY() - bar.y;
                        } else {
                            scrollbarGrab = bar.height / 2;
                            scrollbarToView(e.getY(), scrollbarGrab);
                        }
                        draggingScrollbar = true;
                        requestFullRepaint();
                        return;
                    }
                }
                if (e.getButton() == MouseEvent.BUTTON1 && e.isControlDown()) {
                    // the cell may state its link (`OSC 8`) or simply print it
                    // (`B87`), and Ctrl+click takes either
                    String uri = linkAtCell(term.plainLinkCells(), cellX(e), cellY(e));
                    if (uri != null) {
                        pressOurs = MouseEvent.BUTTON1;
                        openLink(uri);
                        return;
                    }
                }
                // Alt takes a **block**: the same columns on every row, dragged
                // from any corner (Rust `B5`). It is ours even when the child
                // tracks the mouse — an app that wants the pointer still leaves
                // the rectangle selection to the hand that asks for it. Shift is
                // the wider escape (`B99`, Rust `B88`), and with no child holding
                // the mouse there is nothing to escape from.
                boolean ours = Click.ours(e.getButton(), e.isShiftDown(), e.isAltDown(),
                        term.mouseMode != 0);
                boolean block = e.getButton() == MouseEvent.BUTTON1 && e.isAltDown();
                if (e.getButton() == MouseEvent.BUTTON1 && ours) {
                    int x = cellX(e), y = cellY(e);
                    selBlock = block;
                    if (e.getClickCount() >= 2) {
                        selectWordOrLine(x, y, e.getClickCount() >= 3);
                        return;
                    }
                    selAX = x; selBX = x;
                    selAbsAY = selAbsBY = term.absoluteLine(y);
                    selecting = true;
                    pressedButton = -1;
                    requestFullRepaint();
                    return;
                }
                // Button 2 pastes PRIMARY, as xterm does, unless the child tracks
                // the mouse and Shift is not asking for the local behaviour.
                if (e.getButton() == MouseEvent.BUTTON2 && ours) {
                    pressOurs = MouseEvent.BUTTON2;
                    pastePrimary();
                    return;
                }
                sendMouse(e, true);
            }
            @Override public void mouseReleased(MouseEvent e) {
                // a press we consumed takes its own release with it
                if (pressOurs == e.getButton()) {
                    pressOurs = 0;
                    return;
                }
                // a platform that triggers on the release still reaches the menu
                if (e.isPopupTrigger() && popup != null && popup.test(e)) return;
                if (draggingScrollbar) {
                    draggingScrollbar = false;
                    return;
                }
                if (selecting) {
                    selecting = false;
                    if (!hasSelection()) clearSelection();
                    else copyOnSelection();
                    requestFullRepaint();
                    return;
                }
                sendMouse(e, false);
            }
        });
        addMouseMotionListener(new MouseMotionAdapter() {
            @Override public void mouseDragged(MouseEvent e) {
                if (draggingScrollbar) {
                    scrollbarToView(e.getY(), scrollbarGrab);
                    requestFullRepaint();
                    return;
                }
                if (selecting) {
                    selBX = cellX(e);
                    selAbsBY = term.absoluteLine(cellY(e));
                    requestFullRepaint();
                    return;
                }
                sendMouseDrag(e);
            }
            @Override public void mouseMoved(MouseEvent e) { sendMouseMove(e); }
        });
        addMouseWheelListener(e -> sendMouseWheel(e));
        initFonts();

        blinkTimer = new javax.swing.Timer(530, e -> {
            if (copyMode) {
                blinkOn = !blinkOn;
                requestFullRepaint();
                return;
            }
            if (!term.cursorBlink || !term.cursorVisible) {
                if (!blinkOn) { blinkOn = true; repaintCursorRow(); }
                return;
            }
            blinkOn = !blinkOn;
            repaintCursorRow();
        });
        blinkTimer.setRepeats(true);
        blinkTimer.start();

    }

    /** The plain grid face, in pixels: the toast is drawn with it (`B38`). */
    public Font font() { return plain; }

    public void initFonts() {
        float fontPx = fontSizePt * dpi / 72f;
        Font base;
        String[] avail = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        // `font_family` is a list (`B80`): the first name that exists is the face,
        // and the rest of the list goes ahead of the built-in chain for the glyphs
        // it cannot draw — `Cascadia Mono, Consolas` means "this, else that"
        java.util.List<String> wanted = Fonts.list(familyName);
        String fam = Fonts.first(wanted, avail, "Monospaced");
        base = new Font(fam, Font.PLAIN, 12).deriveFont(fontPx);
        plain = base;
        // the real faces of the family, when it has them (`B36`): deriveFont(BOLD)
        // on a family without a bold face gets Java2D to smear the regular one
        Font[] all = GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts();
        Font[] quad = Fonts.faces(all, fam, base);
        bold = quad[1].deriveFont(fontPx);
        italic = quad[2].deriveFont(fontPx);
        boldItalic = quad[3].deriveFont(fontPx);
        FontMetrics fm = getFontMetrics(plain);
        LineMetrics lm = plain.getLineMetrics("M", fm.getFontRenderContext());
        cw = (float) plain.getStringBounds("M", fm.getFontRenderContext()).getWidth();
        if (cw < 1) cw = 1;
        ch = lm.getAscent() + lm.getDescent() + lm.getLeading();
        if (ch < 1) ch = 1;
        ascent = lm.getAscent();
        initFallbacks(fontPx, avail, Fonts.present(wanted, avail), fam);
        term.setCellSize(cellW(), cellH());
        // the child measures the window in pixels through TIOCGWINSZ, and a
        // font change is the only thing that moves a cell (`kitten icat`)
        if (pty != null) pty.setCellSize(cellW(), cellH());
        setPreferredSize(new Dimension(term.cols * Math.max(1, Math.round(cw)) + 2 * padding,
                                      term.rows * Math.max(1, Math.round(ch)) + 2 * padding));
    }

    private void initFallbacks(float fontPx, String[] avail, java.util.List<String> wanted, String base) {
        glyphFontCache.clear();
        String[] preferred = {
                "Noto Sans CJK SC", "Noto Sans CJK JP", "Noto Sans CJK KR", "Noto Sans CJK HK",
                "Droid Sans Fallback", "WenQuanYi Zen Hei", "WenQuanYi Micro Hei",
                "Source Han Sans SC", "IPAGothic", "Symbola",
                "Noto Sans Symbols2", "Noto Sans Symbols", "Noto Sans", "DejaVu Sans",
                "Liberation Sans", "FreeSerif", "Unifont"
        };
        java.util.HashSet<String> have = new java.util.HashSet<>(java.util.Arrays.asList(avail));
        java.util.ArrayList<Font> out = new java.util.ArrayList<>();
        // the reader's own list first, in the order written, and never the family
        // already in use — it is asked before the chain anyway
        for (String name : wanted) {
            if (!name.equals(base)) out.add(new Font(name, Font.PLAIN, 12).deriveFont(fontPx));
        }
        for (String name : preferred) {
            if (have.contains(name)) {
                out.add(new Font(name, Font.PLAIN, 12).deriveFont(fontPx));
            }
        }
        fallbackFonts = out.toArray(new Font[0]);
    }

    private Font glyphFont(Font base, int cp, int attr) {
        if (base.canDisplay(cp)) return base;
        int style = ((attr & Term.BOLD) != 0 ? 1 : 0) | ((attr & Term.ITALIC) != 0 ? 2 : 0);
        long key = ((long) cp << 2) | style;
        Font cached = glyphFontCache.get(key);
        if (cached != null) return cached;
        Font found = base;
        for (Font f : fallbackFonts) {
            if (f.canDisplay(cp)) {
                found = f.deriveFont(style == 0 ? Font.PLAIN
                        : style == 1 ? Font.BOLD
                        : style == 2 ? Font.ITALIC : Font.BOLD | Font.ITALIC);
                break;
            }
        }
        glyphFontCache.put(key, found);
        return found;
    }

    public int cellW() { return Math.max(1, Math.round(cw)); }
    public int cellH() { return Math.max(1, Math.round(ch)); }
    public int gridCols() { return Math.max(1, (getWidth() - 2 * padding) / cellW()); }
    public int gridRows() { return Math.max(1, (getHeight() - 2 * padding) / cellH()); }
    public float cwF() { return cw; }
    public float chF() { return ch; }
    public float ascentF() { return ascent; }

    public void setPty(ChildPty p) {
        this.pty = p;
        // the grid may have been born before the child: tell it the cell now
        if (p != null && cw >= 1 && ch >= 1) p.setCellSize(cellW(), cellH());
    }
    public void setOnGridChange(java.util.function.BiConsumer<Integer, Integer> c) { this.onGridChange = c; }

    /** Where a notice the panel cannot draw itself goes: the window's toast (`B94`). */
    public void setOnNotice(Tell c) { this.onNotice = c; }

    /**
     * What the panel tells the window: a title, a detail and the shade it
     * deserves — a copy that did not land is a warning, a picture the terminal
     * could not draw is an error (`B99`).
     */
    @FunctionalInterface
    public interface Tell {
        void say(String title, String detail, Toast.Sev sev);
    }

    /**
     * Rehearsal (`B94`): puts a selection on the grid, so a check can ask what a
     * copy does when it cannot land. The app never calls this — the mouse does,
     * and a synthetic `MouseEvent` cannot be dispatched in the headless gate (it
     * waits on an event queue nobody is pumping).
     */
    public void selectForCheck(int ax, int ay, int bx, int by) {
        selAX = ax; selBX = bx;
        selAbsAY = term.absoluteLine(ay); selAbsBY = term.absoluteLine(by);
        selBlock = false;
        selecting = false;
        requestFullRepaint();
    }

    /**
     * Where a copy goes (`B94`). The app always uses the toolkit's clipboard; a
     * check replaces this so the failure — a session with no clipboard to write
     * to — can be rehearsed, which a live X11 session cannot produce: the toolkit
     * takes the clipboard whenever it can, so the copy only fails where there is
     * no display to keep one, and there is no window there either.
     */
    public void setClipWriter(java.util.function.BiPredicate<Boolean, String> w) {
        this.clipWriter = w == null ? this::awtClipboard : w;
    }

    /**
     * Rehearsal for an image copy: the app always uses the toolkit's CLIPBOARD;
     * a check replaces this so the bytes and the failure can be seen without a
     * display, as with {@link #setClipWriter}.
     */
    public void setImageClipWriter(java.util.function.Predicate<byte[]> w) {
        this.imageClipWriter = w == null ? this::awtClipboardImage : w;
    }

    public void setTheme(Theme t) {
        this.theme = t;
        colorCache.clear();
        // a sixel is decoded against this background (`P2=0`), so it is stale now
        pics.clear();
        setBackground(new java.awt.Color(t.bg));
        styleFindBar();
        requestFullRepaint();
    }

    /** The theme in effect here (live under `OSC 4`); the toast colours read it (`B40`). */
    public Theme theme() { return theme; }

    public void setPadding(int px) {
        padding = Math.max(0, Math.min(200, px));
        revalidate();
        requestFullRepaint();
    }

    public void setFontConfig(String family, float size) {
        this.familyName = family;
        this.fontSizePt = size;
        initFonts();
        if (findField != null) {
            findField.setFont(plain);
            findCount.setFont(plain);
        }
        revalidate();
        requestFullRepaint();
    }


    /** Installs the grid's context-menu hook (`B85`); {@code null} turns it off. */
    public void setPopup(java.util.function.Predicate<java.awt.event.MouseEvent> hook) { popup = hook; }

    /**
     * Forgets the modifier keys. The window lost the focus, so their releases went
     * to somebody else and no key event will ever say they came up — the Ctrl-held
     * underline would outlive the key until the next press (`B87`).
     *
     * Only the modifiers: the key bookkeeping of kitty flag 2 is the panel's own
     * and a workspace switch must not forget that Super is still down.
     */
    /**
     * Notes whether Ctrl is down, from a key event. The single entry point so the
     * state a paint depends on can be set the same way a test sets it: a synthetic
     * `KeyEvent` dispatched at a component with no window wanders into the focus
     * manager and never comes back.
     */
    public void ctrlHeld(boolean held) {
        if (ctrlDown != held) {
            ctrlDown = held;
            requestFullRepaint();
        }
    }

    public void forgetModifiers() {
        // the release that would have cleared it went to the other window
        pressOurs = 0;
        if (ctrlDown) {
            ctrlDown = false;
            requestFullRepaint();
        }
    }

    /** The link at a cell: the one it states (`OSC 8`), else one its text writes (`B87`). */
    private String linkAtCell(String[] plain, int x, int y) {
        String stated = term.linkAtView(x, y);
        if (stated != null) return stated;
        return plain == null ? null : plain[y * term.cols + x];
    }

    /** Whether a selection exists right now — what "Copy" acts on. */
    public boolean hasSelection() { return selAX >= 0 && (selAX != selBX || selAbsAY != selAbsBY); }

    /** The `OSC 8` link at a pixel, or {@code null} — what "Open link" acts on. */
    public String linkAt(int px, int py) {
        return linkAtCell(term.plainLinkCells(), cellCol(px), cellRow(py));
    }

    /** The picture under panel pixel (px, py), as the click sees it. */
    public KittyImages.Target imageAt(int px, int py) {
        return term.imageTarget(cellCol(px), cellRow(py));
    }

    /** Opens a link the way a Ctrl+click does, so the menu and the mouse agree. */
    public void open(String uri) { openLink(uri); }
    public void setCopyOnSelect(boolean on) { this.copyOnSelect = on; }

    /**
     * `--no-vsync`: paint every request, with no 16 ms pacing — the benchmark's
     * mode, and the flag the protocol passes to both implementations. The
     * default is the paced one, which is what "painting follows the compositor's
     * clock" means in Swing.
     */
    public void setVsync(boolean on) { this.vsync = on; }

    public boolean vsync() { return vsync; }

    /** `ligatures off|standard|all` (`B27`); off is one glyph per cell. */
    public void setLigatures(boolean on) {
        if (ligatures == on) return;
        ligatures = on;
        requestFullRepaint();
    }


    /**
     * {@code OSC 52} (`Term.oscClipboard`): the child put text on the system
     * clipboard. A read never reaches here — the model refuses it, so a program
     * in the terminal cannot read what the user copied elsewhere.
     */
    public void checkClipboard() {
        if (term.clipSeq == lastClipSeq) return;
        lastClipSeq = term.clipSeq;
        if (!setClipboard(false, term.clipText)) {
            // the program asked, the owner did not: one line the first time
            clipTell(Clip.OSC52, "OSC 52", "the program put text on the clipboard");
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(term.cols * cellW() + 2 * padding,
                             term.rows * cellH() + 2 * padding);
    }

    /** Schedule a paint for damaged rows plus the cursor row(s). */
    public void repaintDamage() {
        syncAnimTimer();
        // a resize, a reflow or dropped history moved the lines the hits point at
        if (!findHits.isEmpty() && findOutdated()) recomputeFind(false);
        if (term.dirtyAll || term.viewOff() > 0) {
            fullPaintPending = true;
            pace();
            return;
        }
        boolean any = term.cursorVisible != lastPaintedCursorVisible;
        if (term.dirty != null) {
            for (int y = 0; y < term.dirty.length; y++) {
                if (term.dirty[y]) { any = true; break; }
            }
        }
        // A child that only moves the cursor (CSI C/D/G, CR) damages no row, so
        // the block would stay painted at its old cell. Compare both axes.
        if (!any && (term.cx != lastPaintedCursorX || term.cy != lastPaintedCursorY)) any = true;
        if (!any) return;
        damagePaintPending = true;
        pace();
    }

    /**
     * The pty path asks for a drawing; the gate decides *when* — at most one per
     * {@link FrameGate#FRAME_MS}, and whoever is already scheduled does not
     * reschedule (`L4`, the Rust `frame.rs` gate). The flags above are already
     * set, so a paint that comes later paints everything that arrived meanwhile.
     */
    private void pace() {
        if (!vsync) {
            repaint();
            return;
        }
        long now = System.nanoTime() / 1_000_000L;
        frameGate.request(now);
        if (frameGate.won(now)) {
            repaint();
            return;
        }
        long delay = Math.max(1, frameGate.when() - now);
        if (frameTimer == null) {
            frameTimer = new javax.swing.Timer((int) delay, e -> frameDue());
            frameTimer.setRepeats(false);
        }
        if (!frameTimer.isRunning()) {
            frameTimer.setInitialDelay((int) delay);
            frameTimer.start();
        }
    }

    /** The frame's time came: draw, or wake again for what is left of it. */
    private void frameDue() {
        long now = System.nanoTime() / 1_000_000L;
        if (frameGate.won(now)) {
            repaint();
            return;
        }
        long when = frameGate.when();
        if (when < 0) return; // nothing is pending: the gate was released elsewhere
        frameTimer.setInitialDelay((int) Math.max(1, when - now));
        frameTimer.start(); // the timer fired early: re-arm for the rest
    }

    /** Force a full repaint (expose, focus, resize, debug resize). */
    public void requestFullRepaint() {
        syncAnimTimer();
        fullPaintPending = true;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        long paintT0 = System.nanoTime();
        if (LATENCY) {
            int nd = 0;
            if (term.dirty != null) for (boolean b : term.dirty) if (b) nd++;
            java.awt.Rectangle cb = g.getClipBounds();
            System.err.printf("LAT paint-start t=%d dirtyAll=%s dirty=%d clip=%s%n", paintT0, term.dirtyAll, nd, cb);
        }
        long t0 = prof.Prof.on() ? paintT0 : 0;
        syncSelectionGeneration();
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();

        final boolean full = fullPaintPending || !damagePaintPending || term.viewOff() > 0;
        fullPaintPending = false;
        damagePaintPending = false;
        paints++;

        final int cols = term.cols, rows = term.rows;
        final int cellW = cellW(), cellH = cellH();
        // the plain-text links of the screen (`B87`): scanned once per paint and
        // only while the pointer is asking for them, so a frame without Ctrl pays
        // nothing at all
        final String[] plain = ctrlDown ? term.plainLinkCells() : null;
        final int baselineOffset = Math.round(ascent);

        if (full) {
            g2.setColor(color(theme.bg));
            g2.fillRect(0, 0, w, h);
        } else {
            if (paintRows.length < rows) paintRows = new boolean[rows];
            java.util.Arrays.fill(paintRows, 0, rows, false);
            if (term.dirty != null) {
                for (int y = 0; y < rows && y < term.dirty.length; y++) {
                    if (term.dirty[y]) paintRows[y] = true;
                }
            }
            if (lastPaintedCursorVisible && lastPaintedCursorY >= 0 && lastPaintedCursorY < rows) {
                paintRows[lastPaintedCursorY] = true;
            }
            if (term.cursorVisible && term.cy >= 0 && term.cy < rows) {
                paintRows[term.cy] = true;
            }
            // Swing may hand us a region that is not ours: a layer above
            // repainting its own strip (the toast, `B38`), an expose, a resize.
            // Painting only the rows we recorded would leave the rest showing
            // whatever sits behind the grid, so every row the clip reaches is
            // painted too — and only those, so the layer stays cheap.
            java.awt.Rectangle cb = g.getClipBounds();
            if (cb != null) {
                int first = Math.max(0, (cb.y - padding) / cellH);
                int last = Math.min(rows - 1, (cb.y + cb.height - 1 - padding) / cellH);
                for (int y = first; y <= last; y++) paintRows[y] = true;
            }
        }

        // the images once per paint: the under band is drawn row by row, and
        // sorting the placements per row would be a per-frame tax
        java.util.List<KittyImages.Placement> imgs = term.images.paintOrder();
        boolean anyUnder = false;
        for (KittyImages.Placement p : imgs) if (p.z < 0) { anyUnder = true; break; }

        for (int y = 0; y < rows; y++) {
            if (!full && !paintRows[y]) continue;
            int yPx = padding + y * cellH;
            if (!full) {
                g2.setColor(color(theme.bg));
                g2.fillRect(padding, yPx, cols * cellW, cellH);
            }
            // `z<0` sits under the text, so it goes down per row — after the row's
            // background and before its glyphs. Painting it only on a full repaint
            // made a dirty row wipe the picture and never put it back.
            if (anyUnder) paintUnder(g2, imgs, padding, cols, rows, cellW, cellH, yPx);
            int[] cps = term.lineCp(y);
            String[] cls = term.lineCluster(y);
            int off = term.lineOffset(y);
            int[] fg = term.lineFg(y);
            int[] bg = term.lineBg(y);
            byte[] attr = term.lineAttr(y);
            byte[] ul = term.lineUl(y);
            int[] ulColor = term.lineUlColor(y);
            int baseline = yPx + baselineOffset;
            // the search: this row's hits, and the cells of the match on show (`L9`)
            long hitAbs = term.absoluteLine(y);
            boolean anyFind = !findHits.isEmpty() && !findOutdated();
            Term.Hit selHit = anyFind ? selectedOn(hitAbs) : null;
            int findSelFrom = -1, findSelTo = -1;
            if (selHit != null) {
                findSelFrom = selHit.abs() == hitAbs ? selHit.from() : 0;
                findSelTo = selHit.endAbs() == hitAbs ? selHit.to() : cols;
            }
            if (anyFind) {
                if (hitMarks.length < cols) hitMarks = new boolean[cols];
                java.util.Arrays.fill(hitMarks, 0, cols, false);
                for (int k = firstCovering(hitAbs); k < findHits.size(); k++) {
                    Term.Hit hit = findHits.get(k);
                    if (hit.abs() > hitAbs) break;
                    if (!hit.covers(hitAbs) || hit == selHit) continue;
                    int a0 = hit.abs() == hitAbs ? hit.from() : 0;
                    int b0 = hit.endAbs() == hitAbs ? hit.to() : cols;
                    for (int xx = a0; xx < b0 && xx < cols; xx++) hitMarks[xx] = true;
                }
            }
            int x = 0;
            // the placeholder to the left, when it had the same two colours: the
            // only neighbour a placeholder cell may inherit from
            Placeholder.Where phPrev = null;
            int phPrevId = 0, phPrevPid = 0;
            while (x < cols) {
                int i = off + x;
                boolean ph = cps[i] == Placeholder.CHAR;
                boolean sel = isSelected(x, y);
                boolean hitSel = x >= findSelFrom && x < findSelTo;
                int f = fg[i], b = bg[i], a = attr[i];
                int uStyle = ul[i], uColor = ulColor[i];
                // `bold_as_bright`: before the swap, so a reverse-video cell
                // keeps the palette as it is — there the glyph is the background
                if (theme.boldAsBright && (a & Term.BOLD) != 0 && (a & Term.INVERSE) == 0) {
                    f = Theme.bright(f);
                }
                int rf = theme.resolve(f, theme.fg);
                int rb = theme.resolve(b, theme.bg);
                if ((a & Term.INVERSE) != 0) { int t = rf; rf = rb; rb = t; }
                if (sel) { int t = rf; rf = rb; rb = t; }
                // the match on show wins over all of it: amber and black read on
                // any theme, light or dark
                if (hitSel) { rf = 0x000000; rb = 0xFFB300; }
                Font font = fontFor(a);
                int run = x + 1;
                // the cursor is its own run with ligatures on: a `->` under the
                // block cursor would otherwise be shaped and then painted over
                if (ph || (ligatures && term.viewOff() == 0 && y == term.cy && x == term.cx)) {
                    run = x + 1;
                } else while (run < cols) {
                    int j = off + run;
                    if (cps[j] == Placeholder.CHAR) break; // a tile is not a glyph
                    boolean jsel = isSelected(run, y);
                    boolean jhit = run >= findSelFrom && run < findSelTo;
                    if (fg[j] != f || bg[j] != b || attr[j] != a
                            || ul[j] != uStyle || ulColor[j] != uColor || jsel != sel
                            || jhit != hitSel) break;
                    if (ligatures && term.viewOff() == 0 && y == term.cy && run == term.cx) break;
                    run++;
                }
                int xPx = padding + x * cellW;
                int runW = (run - x) * cellW;
                if (rb != theme.bg) {
                    g2.setColor(color(rb));
                    g2.fillRect(xPx, yPx, runW, cellH);
                }
                if (ph) {
                    // a placeholder cell shows its slice of a virtual placement;
                    // no glyph is drawn, and a cell whose image is gone is blank
                    int id = Placeholder.ink(f), pid = Placeholder.ink(uColor);
                    Placeholder.Where prev =
                            phPrev != null && phPrevId == id && phPrevPid == pid ? phPrev : null;
                    Placeholder.Where where =
                            Placeholder.decode(marksOf(cls[i]), prev);
                    phPrev = where;
                    phPrevId = id;
                    phPrevPid = pid;
                    paintPlaceholder(g2, where, id, pid, xPx, yPx, cellW, cellH);
                } else {
                    phPrev = null;
                    g2.setColor(color(rf));
                    g2.setFont(font);
                    drawCells(g2, cps, cls, off + x, run - x, xPx, yPx, baseline, font, a);
                }
                if (uStyle != 0) {
                    drawUnderline(g2, xPx, yPx, runW, cellH, uStyle,
                            color(theme.resolve(uColor, rf)));
                }
                if ((a & Term.STRIKE) != 0) {
                    g2.fillRect(xPx, yPx + cellH / 2, runW, 1);
                }
                // `SGR 53`: a rule above the glyph, in the ink the glyph itself
                // uses — one pixel inside the cell so a frame of them does not
                // merge with the row above (`B78`)
                if ((a & Term.OVERLINE) != 0) {
                    g2.setColor(color(rf));
                    g2.fillRect(xPx, yPx + 1, runW, 1);
                }
                if (ctrlDown) {
                    // one scan for the whole paint (`B87`): asking the grid per
                    // cell would rescan the screen text for every character drawn
                    g2.setColor(color(0x6CB6FF));
                    for (int xx = x; xx < run; xx++) {
                        if (linkAtCell(plain, xx, y) != null) {
                            g2.fillRect(padding + xx * cellW, yPx + cellH - 2, cellW, 1);
                        }
                    }
                }
                // the other matches of the query: the same blue, two pixels
                if (anyFind && anyMarked(x, run)) {
                    g2.setColor(color(0x6CB6FF));
                    for (int xx = x; xx < run; xx++) {
                        if (hitMarks[xx]) g2.fillRect(padding + xx * cellW, yPx + cellH - 2, cellW, 2);
                    }
                }
                x = run;
            }
        }

        if (!imgs.isEmpty()) paintImages(g2, imgs, padding, cols, rows, cellW, cellH);

        // the mode's cursor takes the caret over while it lasts (`B95`)
        boolean cursorOn = !copyMode && term.cursorVisible && term.viewOff() == 0
                && (!term.cursorBlink || blinkOn);
        if (cursorOn) {
            int cx = term.cx, cy = term.cy;
            boolean rowPainted = full || (cy >= 0 && cy < rows && paintRows[cy]);
            if (cx >= 0 && cx < cols && rowPainted) {
                int i = cy * cols + cx;
                if (term.cp[i] == Term.WIDE_CONT && cx > 0) {
                    i--;
                    cx--;
                }
                int wcells = Math.max(1, Math.min(cols - cx, WcWidth.width(term.cp[i])));
                int xPx = padding + cx * cellW;
                int yPx = padding + cy * cellH;
                g2.setColor(color(theme.cursor));
                if (term.cursorShape == 1) {
                    int bw = Math.max(2, Math.round(cellW / 8f));
                    g2.fillRect(xPx, yPx, bw, cellH);
                } else if (term.cursorShape == 2) {
                    int bh = Math.max(2, Math.round(cellH / 8f));
                    g2.fillRect(xPx, yPx + cellH - bh, wcells * cellW, bh);
                } else {
                    g2.fillRect(xPx, yPx, wcells * cellW, cellH);
                    String s = Term.cellString(term.cp, term.cluster, i);
                    if (!s.equals(" ")) {
                        g2.setColor(color(theme.bg));
                        g2.setFont(glyphFont(fontFor(term.attr[i]), term.cp[i], term.attr[i]));
                        g2.drawString(s, xPx, yPx + baselineOffset);
                    }
                }
            }
        }

        if (copyMode) paintCopyCaret(g2, cols, rows, cellW, cellH, padding, baselineOffset);
        paintScrollbar(g2);

        if (full) {
            term.clearDamage();
        } else {
            if (term.dirty != null) {
                for (int y = 0; y < rows && y < term.dirty.length; y++) {
                    if (paintRows[y]) term.dirty[y] = false;
                }
            }
        }
        lastPaintedCursorX = term.cx;
        lastPaintedCursorY = term.cy;
        lastPaintedCursorVisible = term.cursorVisible;
        long paintEnd = System.nanoTime();
        if (LATENCY) System.err.printf("LAT paint-end t=%d dur=%.3fms%n", paintEnd, (paintEnd - paintT0) / 1e6);
        if (prof.Prof.on()) prof.Prof.addDraw(paintEnd - t0);
    }

    private java.awt.Color color(int rgb) {
        java.awt.Color c = colorCache.get(rgb);
        if (c == null) {
            c = new java.awt.Color(rgb);
            colorCache.put(rgb, c);
        }
        return c;
    }

    private Rectangle scrollbarRect() {
        // a child on the alternate screen owns the grid: the history behind it
        // is not what the user is looking at, so there is nothing to point at —
        // and a thumb that cannot move is worse than none (`B94`, Rust `B85`)
        if (term.inAltScreen()) return null;
        int hist = term.historySize();
        int h = term.rows * cellH();
        if (hist <= 0 || h <= 0) return null;
        int total = hist + term.rows;
        int thumb = Math.max(12, (int) Math.round(h * (double) term.rows / total));
        thumb = Math.min(thumb, h);
        double frac = (double) term.viewOff() / hist;
        int y = padding + (int) Math.round((h - thumb) * (1.0 - frac));
        int x = padding + term.cols * cellW() - SCROLLBAR_W;
        return new Rectangle(x, y, SCROLLBAR_W, thumb);
    }

    private void scrollbarToView(int mouseY, int grab) {
        Rectangle r = scrollbarRect();
        if (r == null) return;
        int track = Math.max(1, term.rows * cellH());
        int travel = Math.max(1, track - r.height);
        int y = Math.max(0, Math.min(travel, mouseY - padding - grab));
        double frac = 1.0 - (double) y / travel;
        int target = (int) Math.round(frac * term.historySize());
        term.scrollView(target - term.viewOff());
    }

    private void paintScrollbar(Graphics2D g2) {
        Rectangle r = scrollbarRect();
        if (r == null) return;
        int c = theme.fg;
        g2.setColor(new java.awt.Color((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, 150));
        g2.fillRect(r.x, r.y, r.width, r.height);
    }

    private void syncSelectionGeneration() {
        long gen = term.layoutGen();
        if (lastLayoutGen == -1) {
            lastLayoutGen = gen;
            return;
        }
        if (gen != lastLayoutGen) {
            lastLayoutGen = gen;
            clearSelection();
        }
    }

    private void drawUnderline(Graphics2D g2, int x, int y, int w, int h,
                               int style, java.awt.Color c) {
        int wy = y + h - 2;
        Stroke old = g2.getStroke();
        g2.setColor(c);
        switch (style) {
            case 2 -> {
                g2.fillRect(x, wy - 2, w, 1);
                g2.fillRect(x, wy, w, 1);
            }
            case 3 -> {
                java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
                p.moveTo(x, wy);
                for (int i = 2; i <= w; i += 2) {
                    p.lineTo(x + i, wy + (((i / 2) & 1) == 0 ? 1 : -1));
                }
                g2.setStroke(new BasicStroke(1f));
                g2.draw(p);
            }
            case 4 -> {
                g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT,
                        BasicStroke.JOIN_MITER, 1f, new float[] {1f, 2f}, 0f));
                g2.drawLine(x, wy, x + w, wy);
            }
            case 5 -> {
                g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT,
                        BasicStroke.JOIN_MITER, 1f, new float[] {4f, 2f}, 0f));
                g2.drawLine(x, wy, x + w, wy);
            }
            default -> g2.fillRect(x, wy, w, 1);
        }
        g2.setStroke(old);
    }

    private void drawCells(Graphics2D g2, int[] cps, String[] cls, int off, int n,
                           int xPx, int yPx, int baseline, Font font, int attr) {
        if (runBuf.length < n) runBuf = new char[n];
        int i = 0, buf = 0, start = 0;
        while (i < n) {
            int c = cps[off + i];
            int w = WcWidth.width(c);
            boolean special = c == Term.WIDE_CONT || w == 2 || c > 0xFFFF
                    || cls[off + i] != null || (c >= 0x80 && !font.canDisplay(c));
            if (!special) {
                runBuf[buf++] = (char) c;
                i++;
                continue;
            }
            if (buf > 0) {
                drawTextRun(g2, runBuf, buf, xPx + start * cellW(), baseline, font);
                buf = 0;
            }
            if (c == Term.WIDE_CONT) {
                i++;
                start = i;
                continue;
            }
            String s = (cls[off + i] != null)
                    ? cls[off + i] : new String(Character.toChars(c));
            int step = Math.max(1, w);
            // a colour emoji has a bitmap in its font and Java2D draws nothing for
            // it: the picture goes in the cell instead of the glyph (`L13`)
            java.awt.image.BufferedImage em = emojiFor(s, c, font);
            if (em != null) {
                // a flag's two regional indicators are one narrow cell on the grid
                // but one square picture everywhere else: the blank cell beside it
                // is lent to it, which is what the picture needs to look right
                int span = step;
                if (step == 1 && i + 1 < n && cps[off + i + 1] == ' '
                        && cls[off + i + 1] == null) span = 2;
                drawBitmap(g2, em, xPx + i * cellW(), yPx, span * cellW(), cellH());
            } else {
                Font gf = glyphFont(font, c, attr);
                g2.setFont(gf);
                g2.drawString(visible(s, gf), xPx + i * cellW(), baseline);
                g2.setFont(font);
            }
            int j = i + 1;
            while (j < n && j < i + step && cps[off + j] == Term.WIDE_CONT) j++;
            i = j;
            start = i;
        }
        if (buf > 0) drawTextRun(g2, runBuf, buf, xPx + start * cellW(), baseline, font);
    }

    /**
     * The bitmap of a colour emoji, when the font it comes from is one the grid
     * cannot draw (`L13`). A text-presentation symbol the grid font already has
     * is left to the glyph — only a variation selector (U+FE0F), a symbol above
     * the BMP or a code point the font has no glyph for asks for the picture.
     */
    private static java.awt.image.BufferedImage emojiFor(String s, int cp, Font font) {
        // `M-U`: below U+2000 only a keycap sequence is a picture — `1` with
        // U+20E3. A digit, a `#` or a `*` with a variation selector alone asks
        // for a glyph: the font's bitmaps for those are the pieces a keycap is
        // built from, not pictures of their own.
        if (cp < 0x2000) {
            return s.indexOf('\u20E3') >= 0 ? Emoji.get().image(s) : null;
        }
        boolean asked = s.indexOf('\uFE0F') >= 0;
        if (!asked && cp < 0x1F000 && font.canDisplay(cp)) return null;
        return Emoji.get().image(s);
    }

    /** A bitmap centred in the cells it covers, its aspect kept. */
    private static void drawBitmap(Graphics2D g2, java.awt.image.BufferedImage im,
                                   int x, int y, int w, int h) {
        if (w <= 0 || h <= 0 || im == null) return;
        double s = Math.min((double) w / im.getWidth(), (double) h / im.getHeight());
        int dw = Math.max(1, (int) Math.round(im.getWidth() * s));
        int dh = Math.max(1, (int) Math.round(im.getHeight() * s));
        Object hint = g2.getRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION);
        g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.drawImage(im, x + (w - dw) / 2, y + (h - dh) / 2, dw, dh, null);
        if (hint != null) {
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, hint);
        }
    }

    /**
     * One run of plain cells. With ligatures on the run is shaped by Java2D (the
     * font's own `liga`/kern features), which is what turns `->` into a single
     * glyph in a font that has one; off, it is the historical glyph-per-cell
     * draw. Runs are already broken by style and by the selection, and the caller
     * breaks them at the cursor, so a ligature never spans the cursor or the
     * selection (`B27`).
     */
    private void drawTextRun(Graphics2D g2, char[] b, int n, int x, int baseline, Font font) {
        String s = visible(b, n, font);
        if (!ligatures) {
            // off: one glyph per cell, the historical draw (`L18`)
            g2.drawString(s, x, baseline);
            return;
        }
        java.awt.font.TextLayout tl = new java.awt.font.TextLayout(s, font,
                g2.getFontRenderContext());
        tl.draw(g2, x, baseline);
    }

    /**
     * The run as the font can show it: a sequence the font does not compose keeps
     * its joiners and its variation selector for the shaping engine, but a face
     * that has no glyph for them would paint a box, so they are dropped — a keycap
     * shows its digit instead of a digit and a tofu (`L13`).
     */
    private static String visible(char[] b, int n, Font font) {
        return visible(new String(b, 0, n), font);
    }

    private static String visible(CharSequence cs, Font font) {
        StringBuilder out = new StringBuilder(cs.length());
        for (int i = 0; i < cs.length(); i++) {
            char c = cs.charAt(i);
            boolean hidden = c == '\u200D' || c == '\uFE0E' || c == '\uFE0F' || c == '\u20E3';
            if (hidden && !font.canDisplay(c)) continue;
            out.append(c);
        }
        return out.toString();
    }

    private Font fontFor(int a) {
        boolean isBold = (a & Term.BOLD) != 0;
        boolean isIt = (a & Term.ITALIC) != 0;
        if (isBold && isIt) return boldItalic;
        if (isBold) return this.bold;
        if (isIt) return this.italic;
        return plain;
    }

    @Override public void keyTyped(KeyEvent e) {
        // the mode owns the keyboard twice over: `keyPressed` consumes the press
        // and this consumes the text it would otherwise type into the child (`B95`).
        // The press that *ends* the mode is the awkward one — `y` and `q` leave it
        // on the press, and the text arrives after, so the character remembers it
        // (the `y` that yanked was being typed into the child).
        if (copyMode) {
            e.consume();
            return;
        }
        char c = e.getKeyChar();
        if (c == KeyEvent.CHAR_UNDEFINED) return;
        if (modeTypedChar != 0 && c == modeTypedChar
                && System.nanoTime() - modeTypedNanos < 500_000_000L) {
            modeTypedChar = 0;
            e.consume();
            return;
        }
        // The key already left as a kitty `CSI ... u` with its text (flag 8/16).
        if (c == kittyTypedChar && System.nanoTime() - kittyTypedNanos < 20_000_000L) {
            kittyTypedChar = 0;
            return;
        }
        if (e.isControlDown() || e.isMetaDown() || input.SuperKey.held()) return;
        if (c < 0x20 || c == 0x7f) return;
        term.scrollToBottom();
        byte[] bytes;
        if (e.isAltDown()) {
            byte[] b = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
            bytes = new byte[b.length + 1];
            bytes[0] = 0x1b;
            System.arraycopy(b, 0, bytes, 1, b.length);
        } else {
            bytes = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
        }
        send(bytes);
    }

    @Override public void keyPressed(KeyEvent e) {
        if (LATENCY) System.err.printf("LAT key %d t=%d%n", e.getKeyCode(), System.nanoTime());
        ctrlHeld(e.isControlDown());
        // the mode owns the keyboard: the child sees nothing while it lasts (the
        // app's chords were served before the panel was asked)
        if (copyMode) {
            // remember the text this press will also produce: the mode takes the
            // press, and `keyTyped` must not hand the character to the child — not
            // even when this press is the one that ends the mode (`B95`)
            char tc = e.getKeyChar();
            if (tc != KeyEvent.CHAR_UNDEFINED && tc >= 0x20 && tc != 0x7f) {
                modeTypedChar = tc;
                modeTypedNanos = System.nanoTime();
            }
        }
        if (copyMode && copyModeKey(e)) {
            e.consume();
            return;
        }
        if (localKey(e.getKeyCode(), e.getModifiersEx())) {
            e.consume();
            return;
        }
        int keyCode = e.getKeyCode();
        // Super is never in the AWT modifiers here: the hand-kept state is the
        // modifier, so a child that asked for it gets `CSI 97;9u`
        int mods = e.getModifiersEx();
        if (input.SuperKey.held()) mods |= java.awt.event.InputEvent.META_DOWN_MASK;
        // AWT repeats keyPressed while the key is held and never says so; the
        // set of held keys is what tells a repeat from the first press.
        int event = downKeys.add(keyCode) ? input.Keys.EV_PRESS : input.Keys.EV_REPEAT;
        byte[] bytes = input.Keys.encodeEvent(keyCode, e.getKeyChar(),
                mods, term.decckm, term.kbdFlags, event);
        if (bytes != null) {
            char c = e.getKeyChar();
            boolean printable = c != KeyEvent.CHAR_UNDEFINED && c >= 0x20 && c != 0x7f;
            if (printable && input.Keys.kitty(keyCode, c, mods, term.kbdFlags, event)) {
                // The text already travelled inside the `CSI u` sequence; keep
                // keyTyped from sending it a second time.
                kittyTypedChar = c;
                kittyTypedNanos = System.nanoTime();
            }
            term.scrollToBottom();
            send(bytes);
            e.consume();
        }
    }

    /**
     * The panel's own keys: `Ctrl+Shift+C/V` (clipboard) and `Shift+PgUp/PgDn/`
     * `Home/End` over the history. Returns true when the key was taken and the
     * child must not see it. The debug socket's `keys` verb calls this too
     * (`B23`), so an automated key is the keyboard's key.
     */
    /**
     * The actions a chord can name (`M-H`): what the panel owns and the shortcut
     * table may ask for. The chords themselves are the `map` lines in the config,
     * so nothing here knows a key.
     */
    public void copySelectionNow() {
        copySelection();
    }

    /**
     * The last command's output on the clipboard (`B95`): the range the `OSC
     * 133` marks already name, taken by the road the selection takes. No marks,
     * nothing to name — the box says so instead of copying the screen and
     * calling it output. An output that is genuinely empty copies nothing and
     * stays quiet: `true` wrote no news.
     */
    public void copyOutputNow() {
        Selection.Span span = term.outputSpan();
        if (span == null) {
            tell("Copy output", "no command output to take: the shell sends no "
                    + "`OSC 133` marks, or the output fell out of the history", Toast.Sev.WARN);
            return;
        }
        String text = Selection.text(term, span);
        if (text.isEmpty()) return;
        boolean landed = setClipboard(false, text);
        setClipboard(true, text);
        if (!landed) {
            clipTell(Clip.ASKED, "Copy output", "the output did not reach the CLIPBOARD");
        }
    }

    public void pasteClipboardNow() {
        pasteClipboard();
    }

    public void openFindNow() {
        openFind();
    }

    public void scrollPage(int dir) {
        term.scrollView(dir * Math.max(1, term.rows - 1));
        requestFullRepaint();
    }

    public void scrollTop() {
        term.scrollView(term.historySize());
        requestFullRepaint();
    }

    public void scrollBottom() {
        term.scrollToBottom();
        requestFullRepaint();
    }

    /**
     * Whether the panel wants nothing more of this key. Everything that used to
     * be here (`Ctrl+Shift+C/V/F`, the `Shift` scroll keys) is a `map` line now,
     * so an `unmap` really does give the key back to the program.
     */
    public boolean localKey(int keyCode, int modifiers) {
        return false;
    }

    // ------------------------------------------------- find bar (`L9`)

    /** The bar, built the first time it is asked for. */
    private JPanel findBar() {
        if (findBar != null) return findBar;
        findBar = new JPanel(new java.awt.BorderLayout(6, 0));
        findBar.setOpaque(true);
        findField = new javax.swing.JTextField(16);
        findField.setFont(plain);
        findField.setBorder(null);
        findCount = new javax.swing.JLabel("");
        findCount.setFont(plain);
        findBar.add(findField, java.awt.BorderLayout.CENTER);
        findBar.add(findCount, java.awt.BorderLayout.EAST);
        styleFindBar();
        findBar.setVisible(false);
        add(findBar);
        bindFindKeys();
        findField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { recomputeFind(true); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { recomputeFind(true); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { recomputeFind(true); }
        });
        return findBar;
    }

    /** The bar takes the terminal's own colours and font, so a theme or a font change follows. */
    private void styleFindBar() {
        if (findBar == null) return;
        findBar.setBackground(color(theme.bg));
        findBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new java.awt.Color(0x6CB6FF)),
                BorderFactory.createEmptyBorder(3, 6, 3, 6)));
        findField.setFont(plain);
        findField.setOpaque(false);
        findField.setForeground(color(theme.fg));
        findField.setBackground(color(theme.bg));
        findField.setCaretColor(color(theme.fg));
        findCount.setFont(plain);
        findCount.setForeground(color(theme.fg));
    }

    private void bindFindKeys() {
        javax.swing.InputMap im = findField.getInputMap(JComponent.WHEN_FOCUSED);
        javax.swing.ActionMap am = findField.getActionMap();
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "find.next");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, java.awt.event.InputEvent.SHIFT_DOWN_MASK),
                "find.prev");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "find.close");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK),
                "find.open");
        am.put("find.next", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { stepFind(1); }
        });
        am.put("find.prev", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { stepFind(-1); }
        });
        am.put("find.close", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { closeFind(); }
        });
        am.put("find.open", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                findField.selectAll();
            }
        });
    }

    /** `Ctrl+Shift+F`: the bar opens over the top right of the grid, its text selected. */
    private void openFind() {
        findBar();
        if (!findBar.isVisible()) {
            findBar.setVisible(true);
            revalidate();
        }
        findField.selectAll();
        findField.requestFocusInWindow();
        recomputeFind(true);
        requestFullRepaint();
    }

    /**
     * Opens the bar with {@code q} typed in — what the socket's {@code find} verb
     * and the visual gate drive. {@code null} searches nothing and only reports
     * (the caller reads the getters), so the report never opens the bar by itself.
     */
    public void findQuery(String q) {
        if (q == null) return;
        findBar();
        if (!findBar.isVisible()) {
            findBar.setVisible(true);
            revalidate();
        }
        findField.setText(q);
        findField.selectAll();
        doLayout(); // headless: no validate pass is coming to place the bar
        recomputeFind(true);
        requestFullRepaint();
    }

    public boolean findOpen() { return findBar != null && findBar.isVisible(); }
    public int findHitCount() { return findHits.size(); }
    /** The match on show, 0-based; -1 when there is none. */
    public int findIndex() { return findAt; }

    public void closeFind() {
        if (findBar == null || !findBar.isVisible()) return;
        findBar.setVisible(false);
        findHits = java.util.List.of();
        findAt = -1;
        revalidate();
        requestFocusInWindow();
        requestFullRepaint();
    }

    /** The bar sits at the top right, inside the padding, wherever the window is. */
    @Override
    public void doLayout() {
        if (findBar != null && findBar.isVisible()) {
            java.awt.Dimension d = findBar.getPreferredSize();
            findBar.setBounds(Math.max(padding, getWidth() - padding - d.width),
                    padding, d.width, d.height);
        }
    }

    /**
     * Rebuild the hit list, keeping the match the user is on when it still
     * exists. The list is taken against the layout generation and the rows the
     * scrollback cap dropped: those are the two things that move an absolute line.
     */
    private void recomputeFind(boolean scroll) {
        if (findField == null) return;
        Term.Hit prev = (findAt >= 0 && findAt < findHits.size()) ? findHits.get(findAt) : null;
        String q = findField.getText();
        findHits = (q == null || q.isEmpty()) ? java.util.List.of() : term.findAll(q);
        findGen = term.layoutGen();
        findEvicted = term.evictedRows();
        findAt = -1;
        if (prev != null) {
            for (int i = 0; i < findHits.size(); i++) {
                Term.Hit h = findHits.get(i);
                if (h.abs() == prev.abs() && h.from() == prev.from()) {
                    findAt = i;
                    break;
                }
            }
        }
        if (findAt < 0 && !findHits.isEmpty()) {
            // the nearest match at or above the top of the view, else the first below
            long top = term.absoluteLine(0);
            int idx = 0;
            for (int i = 0; i < findHits.size(); i++) if (findHits.get(i).abs() <= top) idx = i;
            findAt = idx;
        }
        if (scroll) showHit();
        updateFindLabel();
        repaint();
    }

    /** Enter and Shift+Enter: the next and the previous match, wrapping at the ends. */
    private void stepFind(int delta) {
        if (findHits.isEmpty() || findOutdated()) recomputeFind(false);
        if (findHits.isEmpty()) {
            updateFindLabel();
            repaint();
            return;
        }
        if (findAt < 0) findAt = delta > 0 ? 0 : findHits.size() - 1;
        else findAt = Math.floorMod(findAt + delta, findHits.size());
        showHit();
        updateFindLabel();
        repaint();
    }

    /** The match on screen a third down the view, unless it already is there. */
    private void showHit() {
        if (findAt < 0 || findAt >= findHits.size()) return;
        long abs = findHits.get(findAt).abs();
        long top = term.absoluteLine(0);
        long bottom = term.absoluteLine(term.rows - 1);
        if (abs >= top && abs <= bottom) return;
        int y = Math.max(0, Math.min(term.rows / 3, term.rows - 1));
        long total = term.absoluteLine(0) + term.viewOff();
        int want = (int) (total + y - abs);
        term.scrollView(want - term.viewOff());
        requestFullRepaint();
    }

    private void updateFindLabel() {
        if (findCount == null) return;
        if (findField.getText().isEmpty()) {
            findCount.setText("");
            return;
        }
        if (findHits.isEmpty()) {
            findCount.setText("not found");
            findCount.setForeground(new java.awt.Color(0xFF5555));
        } else {
            findCount.setText((findAt + 1) + "/" + findHits.size());
            findCount.setForeground(color(theme.fg));
        }
    }

    /** A resize, a reflow or dropped history moved the lines the hits point at. */
    private boolean findOutdated() {
        return findGen != term.layoutGen() || findEvicted != term.evictedRows();
    }

    /** The match the user is on, when this row is inside it. */
    private Term.Hit selectedOn(long abs) {
        if (findAt < 0 || findAt >= findHits.size()) return null;
        Term.Hit h = findHits.get(findAt);
        return h.covers(abs) ? h : null;
    }

    /** The first hit that may reach this row: the hits are ordered and never overlap. */
    private int firstCovering(long abs) {
        int lo = 0, hi = findHits.size() - 1, ans = findHits.size();
        while (lo <= hi) {
            int m = (lo + hi) >>> 1;
            if (findHits.get(m).endAbs() >= abs) {
                ans = m;
                hi = m - 1;
            } else {
                lo = m + 1;
            }
        }
        return ans;
    }

    /** Whether any cell of the run carries a match other than the one on show. */
    private boolean anyMarked(int from, int to) {
        if (hitMarks.length < to) return false;
        for (int x = from; x < to; x++) if (hitMarks[x]) return true;
        return false;
    }

    @Override public void keyReleased(KeyEvent e) {
        if (LATENCY) System.err.printf("LAT key-up %d mods=%x ch=%x t=%d%n",
                e.getKeyCode(), e.getModifiersEx(), (int) e.getKeyChar(), System.nanoTime());
        ctrlHeld(e.isControlDown());
        downKeys.remove(e.getKeyCode());
        if (term.kbdFlags != 0) {
            byte[] bytes = input.Keys.encodeEvent(e.getKeyCode(), e.getKeyChar(),
                    e.getModifiersEx(), term.decckm, term.kbdFlags, input.Keys.EV_RELEASE);
            if (bytes != null) send(bytes);
        }
    }

    /** The {@code z>=0} band: painted after the grid, so it covers the text. */
    private void paintImages(Graphics2D g2, java.util.List<KittyImages.Placement> imgs,
                             int pad, int cols, int rows, int cw, int chh) {
        java.awt.Shape old = clipTo(g2, pad, pad, cols * cw, rows * chh);
        Object oldInterp = bilinear(g2);
        for (KittyImages.Placement p : imgs) {
            // `U=1` has no cell of its own: the placeholder cells draw it
            if (p.z >= 0 && !p.placeholder) paintOne(g2, p, pad, cols, rows, cw, chh);
        }
        if (oldInterp != null) {
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, oldInterp);
        }
        g2.setClip(old);
    }

    /**
     * The {@code z<0} slice of one row: that row's text lands on top of it. A
     * cell whose background is not the theme's covers the picture, which is
     * stricter than the protocol — it only puts the picture under those cells
     * past half of {@code INT32_MIN} — and keeps the paint one pass per row
     * instead of splitting every row into background, picture and glyphs.
     */
    private void paintUnder(Graphics2D g2, java.util.List<KittyImages.Placement> imgs,
                            int pad, int cols, int rows, int cw, int chh, int yPx) {
        java.awt.Shape old = clipTo(g2, pad, yPx, cols * cw, chh);
        Object oldInterp = bilinear(g2);
        for (KittyImages.Placement p : imgs) {
            if (p.z < 0 && !p.placeholder) paintOne(g2, p, pad, cols, rows, cw, chh);
        }
        if (oldInterp != null) {
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, oldInterp);
        }
        g2.setClip(old);
    }

    /** Draws one placement, cropped by its source rectangle. */
    private void paintOne(Graphics2D g2, KittyImages.Placement p, int pad, int cols, int rows,
                          int cw, int chh) {
        int y = p.line + term.viewOff();
        if (y + p.rows <= 0 || y >= rows) return; // fully outside the view
        KittyImages.Image img = term.images.image(p.imageId);
        if (img == null) return;
        java.awt.image.BufferedImage bi = frameOf(img);
        if (bi == null) return;
        // `x`,`y`,`w`,`h`: the part of the source that is shown, clipped to it
        int sw = Math.min(p.sw, bi.getWidth() - p.sx), sh = Math.min(p.sh, bi.getHeight() - p.sy);
        if (p.sx < 0 || p.sy < 0 || sw <= 0 || sh <= 0) return;
        int x0 = pad + p.col * cw + p.dx, y0 = pad + y * chh + p.dy;
        g2.drawImage(bi, x0, y0, x0 + p.cols * cw, y0 + p.rows * chh,
                p.sx, p.sy, p.sx + sw, p.sy + sh, null);
    }

    /**
     * The combining marks of a cell's cluster: everything after the base
     * character, which for a placeholder is the row/column/top-byte encoding.
     */
    private static String marksOf(String cluster) {
        if (cluster == null) return null;
        int first = cluster.codePointAt(0);
        return cluster.substring(Character.charCount(first));
    }

    /**
     * One cell of a virtual placement ({@code U=1}): the slice of the picture the
     * placeholder names, scaled into the cell. Neither `z` nor the cursor is
     * involved — the cell is the position, so the picture scrolls and reflows
     * with the text.
     */
    private void paintPlaceholder(Graphics2D g2, Placeholder.Where where, int id, int pid,
                                  int xPx, int yPx, int cw, int chh) {
        KittyImages.Placement vp = term.images.placeholder(id, pid);
        if (vp == null) return;
        KittyImages.Image img = term.images.image(vp.imageId);
        if (img == null) return;
        java.awt.image.BufferedImage bi = frameOf(img);
        if (bi == null) return;
        // the placement's crop, cut into the c×r grid the placeholders form
        int sw = Math.min(vp.sw, bi.getWidth() - vp.sx), sh = Math.min(vp.sh, bi.getHeight() - vp.sy);
        if (vp.sx < 0 || vp.sy < 0 || sw <= 0 || sh <= 0) return;
        double[] uv = Placeholder.uv(where, vp.cols, vp.rows);
        int sx0 = vp.sx + (int) Math.round(uv[0] * sw), sy0 = vp.sy + (int) Math.round(uv[1] * sh);
        int sx1 = vp.sx + (int) Math.round(uv[2] * sw), sy1 = vp.sy + (int) Math.round(uv[3] * sh);
        if (sx1 <= sx0 || sy1 <= sy0) return;
        Object oldInterp = bilinear(g2);
        g2.drawImage(bi, xPx, yPx, xPx + cw, yPx + chh, sx0, sy0, sx1, sy1, null);
        if (oldInterp != null) {
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, oldInterp);
        }
    }

    /** Sets bilinear scaling for the images and hands back what was there. */
    private static Object bilinear(Graphics2D g2) {
        Object old = g2.getRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION);
        g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        return old;
    }

    /** Narrows the clip and hands back what it was, to put it back afterwards. */
    private static java.awt.Shape clipTo(Graphics2D g2, int x, int y, int w, int h) {
        java.awt.Shape old = g2.getClip();
        g2.clipRect(x, y, w, h);
        return old;
    }

    /**
     * The frame to draw for an image: the root and the frames composed onto it,
     * kept per image and dropped when the image is sent again. A frame that
     * arrives later is composed here, so a plain still image costs one decode.
     */
    private java.awt.image.BufferedImage frameOf(KittyImages.Image img) {
        // what the picture is showing is the only frame that has to exist: a frame
        // further on is built when the animation reaches it, so broken bytes in a
        // frame nobody is looking at cannot cost the visible picture (`B99`)
        int need = img.frames.size() + 1;
        int want = Math.min(Math.max(1, img.current), need);
        // a picture that already failed at this version is not decoded again: the
        // paint would pay for it every time and the animation timer sixty times a
        // second (`B99`)
        if (pictures.lost(img.id, img.version, want)) return null;
        Pic p = pics.get(img.id);
        if (p != null && p.version == img.version && p.canvas != null) {
            // fall through to compose what is missing
        } else {
            if (pics.size() > 64) {
                pics.clear();
                pictures.forget(); // the pixels went with it, and so did the record
            }
            p = new Pic();
            p.version = img.version;
            pics.put(img.id, p);
        }
        if (p.canvas == null || p.canvas.length < need) {
            java.awt.image.BufferedImage[] grown = new java.awt.image.BufferedImage[need];
            if (p.canvas != null) System.arraycopy(p.canvas, 0, grown, 0, p.canvas.length);
            p.canvas = grown;
        }
        if (p.built == 0) {
            p.canvas[0] = decodeImage(img); // the root frame is the image itself
            if (p.canvas[0] == null) {
                refusePicture(img, 1, img.format);
                return null;
            }
            p.built = 1;
        }
        while (p.built < want) {
            java.awt.image.BufferedImage c = compose(img, p, p.built + 1);
            if (c == null) {
                // a frame whose bytes do not decode: the picture is refused once,
                // and `lost()` keeps the next paint from decoding it again. The
                // frame's own format is what the words name, since a PNG frame in
                // a raw picture fails for the PNG's reason
                refusePicture(img, p.built + 1, img.frames.get(p.built - 1).format);
                break;
            }
            p.canvas[p.built++] = c;
        }
        if (p.built == 0) return null;
        // `a=c` joins two finished canvases, so it runs once they are all built:
        // the model kept the requests, the pixels are ours
        applyComposes(img, p, need);
        return p.canvas[Math.min(want, p.built) - 1];
    }

    /**
     * Says a picture could not be drawn, once per version and frame (`B99`, Rust
     * `fe49699`): without the notice a hole where the picture should be reads as
     * a broken terminal, and without the record the same broken bytes are decoded
     * on every paint. The words name the failure and not the id (`B100`): the id
     * goes to the log, where the program's author looks for it.
     */
    private void refusePicture(KittyImages.Image img, int frame, int format) {
        if (!pictures.failed(img.id, img.version, frame)) return;
        String why = Pictures.undecoded(format);
        debug.Log.ln("image id=" + img.id + " refused: " + why);
        tell("Image refused", why, Toast.Sev.ERR);
    }

    /**
     * Frame {@code no} (1-based, 2 or more) on top of the frame it names:
     * {@code c=} is that frame, {@code c=0} is a black transparent canvas, and
     * {@code X=1} overwrites the pixels instead of blending them.
     */
    private java.awt.image.BufferedImage compose(KittyImages.Image img, Pic p, int no) {
        KittyImages.Frame fr = img.frames.get(no - 2);
        java.awt.image.BufferedImage src = decodeFrame(fr);
        if (src == null) return null;
        java.awt.image.BufferedImage base;
        int onto = fr.composeOnto;
        if (onto >= 1 && onto <= p.built && p.canvas[onto - 1] != null) {
            base = copyOf(p.canvas[onto - 1]);
        } else {
            base = new java.awt.image.BufferedImage(img.width, img.height,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            if (fr.background != 0) { // `Y=`: the canvas colour
                java.awt.Graphics2D bg = base.createGraphics();
                bg.setComposite(AlphaComposite.Src);
                bg.setColor(kittyRgba(fr.background));
                bg.fillRect(0, 0, img.width, img.height);
                bg.dispose();
            }
        }
        java.awt.Graphics2D g = base.createGraphics();
        try {
            g.setComposite(fr.replace ? AlphaComposite.Src : AlphaComposite.SrcOver);
            g.drawImage(src, fr.x, fr.y, null);
        } finally {
            g.dispose();
        }
        return base;
    }

    /**
     * A {@code Y=} colour: the protocol writes it as {@code 0xRRGGBBAA}, the
     * other way round from Java's {@code 0xAARRGGBB}.
     */
    private static java.awt.Color kittyRgba(int v) {
        return new java.awt.Color((v >> 24) & 0xFF, (v >> 16) & 0xFF, (v >> 8) & 0xFF, v & 0xFF);
    }

    /**
     * Runs the {@code a=c} compositions the model recorded, in the order they
     * arrived. Only canvases that exist take part: a composition naming a frame
     * still in flight waits for the next build, which the next version brings.
     */
    private static void applyComposes(KittyImages.Image img, Pic p, int need) {
        // the canvases live as long as the version: an alpha blend applied twice
        // would show, so only the compositions still unapplied are run
        while (p.composed < img.composes.size()) {
            KittyImages.Composed c = img.composes.get(p.composed);
            if (c.src < 1 || c.src > need || c.dst < 1 || c.dst > need) return;
            java.awt.image.BufferedImage from = p.canvas[c.src - 1];
            java.awt.image.BufferedImage to = p.canvas[c.dst - 1];
            if (from == null || to == null) return; // a frame still in flight
            p.composed++;
            java.awt.Graphics2D g = to.createGraphics();
            try {
                g.setComposite(c.replace ? AlphaComposite.Src : AlphaComposite.SrcOver);
                java.awt.image.BufferedImage part = from.getSubimage(c.sx, c.sy, c.w, c.h);
                g.drawImage(part, c.dx, c.dy, null);
            } finally {
                g.dispose();
            }
        }
    }

    private static java.awt.image.BufferedImage copyOf(java.awt.image.BufferedImage src) {
        java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(
                src.getWidth(), src.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = b.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return b;
    }

    /**
     * The animation ticks at 60 Hz, and only while an image is actually running
     * it — an image nobody placed, or a stopped one, costs nothing.
     */
    private void syncAnimTimer() {
        boolean run = term.images.animating();
        if (run) {
            if (animTimer == null) {
                animTimer = new javax.swing.Timer(16, e -> animTick());
                animTimer.setRepeats(true);
            }
            if (!animTimer.isRunning()) animTimer.start();
        } else if (animTimer != null && animTimer.isRunning()) {
            animTimer.stop();
        }
    }

    private void animTick() {
        if (!term.images.animating()) {
            animTimer.stop();
            return;
        }
        // the clock is the panel's, the same one every tick: the protocol only
        // says "when", never "at what time"
        if (term.images.advance(System.nanoTime() / 1_000_000L)) repaint();
    }

    private java.awt.image.BufferedImage decodeImage(KittyImages.Image img) {
        // `P2=0` puts the terminal's own background behind the picture;
        // `P2=1` leaves it transparent. The panel owns the theme's background,
        // which is why the codec asks for it.
        return ImageClip.imageOf(img, theme.bg);
    }

    private static java.awt.image.BufferedImage decodeFrame(KittyImages.Frame fr) {
        return ImageClip.decode(fr.data, fr.format, fr.width, fr.height);
    }

    private void repaintCursorRow() {        if (term.viewOff() == 0 && term.cy >= 0 && term.cy < term.rows) {
            term.dirty[term.cy] = true;
            repaint();
        }
    }

    private int cellCol(int px) {
        return Math.max(0, Math.min(term.cols - 1,
                (px - padding) / Math.max(1, cellW())));
    }

    private int cellRow(int py) {
        return Math.max(0, Math.min(term.rows - 1,
                (py - padding) / Math.max(1, cellH())));
    }

    private int cellX(MouseEvent e) { return cellCol(e.getX()); }

    private int cellY(MouseEvent e) { return cellRow(e.getY()); }

    private boolean insideGrid(MouseEvent e) {
        int x = e.getX() - padding, y = e.getY() - padding;
        return x >= 0 && y >= 0 && x < term.cols * cellW() && y < term.rows * cellH();
    }



    /** The drag's two anchors, as the shape they mean (`term.Selection`). */
    private Selection.Span selectionSpan() {
        return Selection.span(selAbsAY, selAX, selAbsBY, selBX, selBlock);
    }

    private boolean isSelected(int x, int y) {
        if (!hasSelection()) return false;
        return Selection.contains(selectionSpan(), term.absoluteLine(y), x);
    }

    /**
     * `B80`: a line the program wrote under the selection drops it **whole** —
     * a copy of text the screen no longer shows is the worst kind of wrong,
     * because it is only found out at the paste, somewhere else. The term keeps
     * the record of what the last feed wrote; this asks it and, when the answer
     * is yes, lets go of both anchors. Columns play no part: any rewritten row
     * the selection covers is enough, flow or block.
     *
     * @return whether the selection went
     */
    public boolean dropSelectionUnderWrites() {
        if (!hasSelection()) return false;
        Selection.Span span = selectionSpan();
        if (!term.writtenUnder(span.first(), span.last())) return false;
        clearSelection();
        requestFullRepaint();
        return true;
    }

    private void clearSelection() {
        selAX = selBX = -1;
        selAbsAY = selAbsBY = -1;
        selecting = false;
        selBlock = false;
    }

    private void selectWordOrLine(int x, int y, boolean wholeLine) {
        selecting = false;
        selBlock = false;
        long abs = term.absoluteLine(y);
        if (wholeLine) {
            // a soft-wrapped line is one line: the span walks the paragraph and
            // stops at the last cell with ink (Rust `line_span`)
            Term.LineSpan sp = term.lineSpan(abs);
            selAX = 0; selAbsAY = sp.first();
            selBX = sp.endCol(); selAbsBY = sp.last();
        } else {
            int[] cps = term.rowCpAt(abs);
            int off = term.rowOffsetAt(abs);
            if (cps == null || off < 0) return;
            int s = x, e = x;
            while (s > 0 && !Character.isWhitespace(cps[off + s - 1])) s--;
            while (e + 1 < term.cols && !Character.isWhitespace(cps[off + e + 1])) e++;
            selAX = s; selAbsAY = abs; selBX = e; selAbsBY = abs;
        }
        requestFullRepaint();
        copyOnSelection();
    }

    /** What the selection would copy — also what a search would take (`B104`). */
    public String selectionText() {
        if (!hasSelection()) return "";
        return Selection.text(term, selectionSpan());
    }

    // ------------------------------------------------------ copy-mode (`B95`)

    /** Whether the mode is on — the app asks before it toasts the state. */
    public boolean copyModeOn() { return copyMode; }

    /** Where the mode's cursor sits, as the row of the view (`B95` check seam). */
    public int copyCursorRowForCheck() { return (int) (copyLine - term.absoluteLine(0)); }

    /** The mode cursor's column (`B95` check seam). */
    public int copyCursorColForCheck() { return copyCol; }

    /** What the mode would draw, as text — empty until something is anchored. */
    public String copyModeTextForCheck() {
        Selection.Span s = copySpan();
        return s == null ? "" : Selection.text(term, s);
    }

    /**
     * The chord toggles: a second press leaves, as `q` does. Entering puts the
     * cursor on the first cell of the view (not of the scrollback: what the owner
     * is looking at is where they want to work), lets go of the mouse selection —
     * the two do not mix — and clears the mode's own.
     */
    public void copyModeToggle() {
        if (copyMode) {
            exitCopyMode();
            return;
        }
        copyMode = true;
        copyLine = term.absoluteLine(0);
        copyCol = 0;
        copyHasAnchor = false;
        copyLines = false;
        clearSelection();
        copySyncSelection();
        requestFocusInWindow();
    }

    /** Leaves the mode, and lets go of the span it was drawing. */
    public void exitCopyMode() {
        if (!copyMode) return;
        copyMode = false;
        clearSelection();
        requestFullRepaint();
    }

    /**
     * What the mode draws — and `y` copies: nothing before the first `Space`
     * (then the cursor alone is the indicator), the flow between anchor and
     * cursor after it, and whole lines under `v`: a full-width block, the
     * pager's `V`.
     */
    private Selection.Span copySpan() {
        if (!copyMode) return null;
        int cols = term.cols;
        if (copyHasAnchor) {
            if (copyLines) {
                long lo = Math.min(copyAnchorLine, copyLine);
                long hi = Math.max(copyAnchorLine, copyLine);
                return Selection.span(lo, 0, hi, cols - 1, true);
            }
            return Selection.span(copyAnchorLine, copyAnchorCol, copyLine, copyCol, false);
        }
        if (copyLines) return Selection.span(copyLine, 0, copyLine, cols - 1, true);
        return null;
    }

    /** Hands the mode's span to the painter: one rendering, one truth. */
    private void copySyncSelection() {
        Selection.Span s = copySpan();
        if (s == null) {
            selAX = -1;
            selBX = -1;
            selAbsAY = 0;
            selAbsBY = 0;
            selBlock = false;
        } else {
            selAbsAY = s.first();
            selAX = s.fromCol();
            selAbsBY = s.last();
            selBX = s.toCol();
            selBlock = s.block();
        }
        requestFullRepaint();
    }

    /**
     * Moves the cursor, clamped to what the buffer holds and to the columns of
     * the grid; the view follows at the edges, the way a pager does.
     */
    private void copyMove(int dl, int dc) {
        if (!copyMode) return;
        long first = term.absFirst();
        long last = term.totalLines() + term.rows - 1;
        copyLine = Math.max(first, Math.min(last, copyLine + dl));
        copyCol = Math.max(0, Math.min(term.cols - 1, copyCol + dc));
        int row = (int) (copyLine - term.absoluteLine(0));
        if (row < 0) term.scrollView(-row);
        else if (row >= term.rows) term.scrollView(term.rows - 1 - row);
        copySyncSelection();
    }

    /** `y`: the mode's span onto both clipboards, then out — the copy leaves. */
    private void copyYank() {
        Selection.Span s = copySpan();
        String text = s == null ? "" : Selection.text(term, s);
        exitCopyMode();
        if (text.isEmpty()) return;
        boolean landed = setClipboard(false, text);
        setClipboard(true, text);
        if (!landed) {
            clipTell(Clip.ASKED, "Copy", "the selection did not reach the CLIPBOARD");
        }
    }

    /**
     * The mode's keyboard, tmux's: arrows and `hjkl` move, `Home`/`End` cross the
     * row, `PgUp`/`PgDn` a screen, `Space` anchors and releases, `v` toggles whole
     * lines, `y` copies and leaves, `q`/`Esc` leave. Every other key is swallowed
     * — a mode that leaks the odd key to the child is worse than no mode.
     */
    private boolean copyModeKey(KeyEvent e) {
        switch (e.getKeyCode()) {
            case KeyEvent.VK_LEFT -> copyMove(0, -1);
            case KeyEvent.VK_RIGHT -> copyMove(0, 1);
            case KeyEvent.VK_UP -> copyMove(-1, 0);
            case KeyEvent.VK_DOWN -> copyMove(1, 0);
            case KeyEvent.VK_HOME -> copyMove(0, -term.cols);
            case KeyEvent.VK_END -> copyMove(0, term.cols);
            case KeyEvent.VK_PAGE_UP -> copyMove(-(term.rows - 1), 0);
            case KeyEvent.VK_PAGE_DOWN -> copyMove(term.rows - 1, 0);
            case KeyEvent.VK_ESCAPE -> exitCopyMode();
            case KeyEvent.VK_SPACE -> {
                copyHasAnchor = !copyHasAnchor;
                if (copyHasAnchor) {
                    copyAnchorLine = copyLine;
                    copyAnchorCol = copyCol;
                }
                copySyncSelection();
            }
            default -> {
                switch (Character.toLowerCase(e.getKeyChar())) {
                    case 'h' -> copyMove(0, -1);
                    case 'l' -> copyMove(0, 1);
                    case 'k' -> copyMove(-1, 0);
                    case 'j' -> copyMove(1, 0);
                    case 'v' -> {
                        copyLines = !copyLines;
                        copySyncSelection();
                    }
                    case 'y' -> copyYank();
                    case 'q' -> exitCopyMode();
                    default -> {
                        // nothing: the mode owns the key, and the child sees none
                    }
                }
            }
        }
        return true;
    }

    /** The mode's cursor: a block, as the terminal's own caret is drawn. */
    private void paintCopyCaret(Graphics2D g2, int cols, int rows,
                               int cellW, int cellH, int pad, int baseline) {
        if (!blinkOn) return;   // one cursor widget, two owners: it blinks here too
        int row = (int) (copyLine - term.absoluteLine(0));
        if (row < 0 || row >= rows || copyCol < 0 || copyCol >= cols) return;
        int i = row * cols + copyCol;
        if (i < 0 || i >= term.cp.length) return;
        int cx = copyCol;
        if (term.cp[i] == Term.WIDE_CONT && cx > 0) {
            i--;
            cx--;
        }
        int wcells = Math.max(1, Math.min(cols - cx, WcWidth.width(term.cp[i])));
        int xPx = pad + cx * cellW;
        int yPx = pad + row * cellH;
        g2.setColor(color(theme.cursor));
        g2.fillRect(xPx, yPx, wcells * cellW, cellH);
        String s = Term.cellString(term.cp, term.cluster, i);
        if (!s.equals(" ")) {
            g2.setColor(color(theme.bg));
            g2.setFont(glyphFont(fontFor(term.attr[i]), term.cp[i], term.attr[i]));
            g2.drawString(s, xPx, yPx + baseline);
        }
    }

    private void copySelection() {
        // the chord and the menu row are the same ask: both speak when they fail
        copyAsked();
    }

    /**
     * PRIMARY follows the selection, as in the Rust version: button 2 pastes it
     * and an app that only reads the selection still finds the text.
     */
    private void copyOnSelection() {
        // a drag's PRIMARY is unasked; a chord that asks is the one that speaks
        copy(true, Clip.PRIMARY);
        if (copyOnSelect) copy(false, Clip.ASKED);
    }

    /**
     * The Copy chord and its menu row (`B94`): this ask always speaks. Both
     * targets are written — PRIMARY so an app that reads the selection finds
     * the text, CLIPBOARD because that is what the chord is for — and the pair
     * gets one verdict, the clipboard's, as the Rust version's `copy_both`
     * returns the `set` and ignores the `set_primary`.
     */
    private void copyAsked() {
        String text = selectionText();
        if (text.isEmpty()) return;
        boolean landed = setClipboard(false, text);
        setClipboard(true, text);
        if (!landed) {
            clipTell(Clip.ASKED, "Copy", "the selection did not reach the CLIPBOARD");
        }
    }

    /**
     * Puts the selection on a clipboard and says so when it does not land
     * (`B94`). {@code kind} is whose ask it was, which decides how loud the
     * failure is — the chord every time, the rest once per kind.
     */
    private void copy(boolean primary, int kind) {
        String text = selectionText();
        if (text.isEmpty()) return;
        if (setClipboard(primary, text)) return;
        clipTell(kind, "Copy",
                "the selection did not reach the " + (primary ? "PRIMARY" : "CLIPBOARD"));
    }

    /**
     * Writes text to a clipboard. {@code false} means it did not land — no
     * display to keep one, or the toolkit refused — and the caller says so in
     * the voice its ask deserves.
     */
    private boolean setClipboard(boolean primary, String text) {
        return clipWriter.test(primary, text);
    }

    /** The toolkit's clipboard, which answers false when it has none to write to. */
    private boolean awtClipboard(boolean primary, String text) {
        try {
            java.awt.datatransfer.Clipboard cb = primary
                    ? java.awt.Toolkit.getDefaultToolkit().getSystemSelection()
                    : java.awt.Toolkit.getDefaultToolkit().getSystemClipboard();
            if (cb == null) return false; // PRIMARY is X11-only.
            cb.setContents(new java.awt.datatransfer.StringSelection(text), null);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Puts a PNG on the system CLIPBOARD as {@code image/png} only (never
     * PRIMARY); false when there is no display or the toolkit refuses. The
     * {@code imageFlavor} beside it lets another Java program read the picture
     * without going through the PNG bytes. No text fallback.
     */
    private boolean awtClipboardImage(byte[] png) {
        if (png == null || PNG_FLAVOR == null) return false;
        try {
            java.awt.datatransfer.Clipboard cb =
                    java.awt.Toolkit.getDefaultToolkit().getSystemClipboard();
            if (cb == null) return false;
            java.awt.datatransfer.Transferable tr = new java.awt.datatransfer.Transferable() {
                private final java.awt.datatransfer.DataFlavor[] flavors = {
                        PNG_FLAVOR, java.awt.datatransfer.DataFlavor.imageFlavor
                };

                @Override public java.awt.datatransfer.DataFlavor[] getTransferDataFlavors() {
                    return flavors.clone();
                }

                @Override public boolean isDataFlavorSupported(
                        java.awt.datatransfer.DataFlavor f) {
                    return PNG_FLAVOR.equals(f)
                            || java.awt.datatransfer.DataFlavor.imageFlavor.equals(f);
                }

                @Override public Object getTransferData(java.awt.datatransfer.DataFlavor f)
                        throws java.awt.datatransfer.UnsupportedFlavorException, java.io.IOException {
                    if (PNG_FLAVOR.equals(f)) {
                        return new java.io.ByteArrayInputStream(png);
                    }
                    if (java.awt.datatransfer.DataFlavor.imageFlavor.equals(f)) {
                        return ImageClip.decode(png, KittyImages.FMT_PNG, 0, 0);
                    }
                    throw new java.awt.datatransfer.UnsupportedFlavorException(f);
                }
            };
            cb.setContents(tr, null);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Copies the picture a click targeted: the whole picture, or the part the
     * view really shows ({@code visibleOnly}). Re-reads the image and its
     * placement at action time, so a picture deleted while the menu was open
     * says so instead of copying stale bytes, and reports every outcome through
     * the notice path. A failure here never marks the picture refused: it is a
     * copy failure, not a paint failure.
     */
    public void copyImage(KittyImages.Target target, boolean visibleOnly) {
        if (target == null) return;
        KittyImages.Image img = term.images.image(target.imageId());
        if (img == null || !term.images.shown(target.imageId())) {
            tell("Copy image", "the picture is no longer on the screen", Toast.Sev.WARN);
            return;
        }
        int[] rect = visibleOnly
                ? new int[] {target.sx(), target.sy(), target.sw(), target.sh()}
                : null;
        ImageClip.Encoded enc = ImageClip.pngBytes(img, rect, theme.bg);
        if (enc == null) {
            tell("Copy image", "the picture did not decode", Toast.Sev.WARN);
            return;
        }
        double mb = enc.png().length / (1024.0 * 1024.0);
        if (ImageClip.tooBig(enc.png().length)) {
            tell("Copy image", String.format(java.util.Locale.ROOT,
                    "%.1f MB is past the clipboard's limit of 16 MB", mb), Toast.Sev.ERR);
            return;
        }
        if (!imageClipWriter.test(enc.png())) {
            tell("Copy image", Clip.GONE, Toast.Sev.WARN);
            return;
        }
        tell("Image copied", String.format(java.util.Locale.ROOT,
                "PNG %d\u00d7%d, %.1f MB", enc.width(), enc.height(), mb), Toast.Sev.OK);
    }

    /**
     * Tells the owner something the panel knows and the window does not (`B94`,
     * `B95`, `B99`): the box when there is one, a line otherwise.
     */
    private void tell(String title, String detail, Toast.Sev sev) {
        if (onNotice != null) onNotice.say(title, detail, sev);
        else System.err.println("tortty-java: " + title + ": " + detail);
    }

    /**
     * Tells the owner a copy did not land, in the voice the ask deserves: a
     * chord gets the box every time, the unasked kinds one log line the first
     * time. The `kind` is what keeps a drag and a program's `OSC 52` from
     * talking over each other (`B94`).
     */
    private void clipTell(int kind, String title, String what) {
        if (!clip.tell(kind)) return;
        String detail = what + " — " + Clip.GONE;
        if (kind == Clip.ASKED) {
            tell(title, detail, Toast.Sev.WARN);
        } else {
            System.err.println("tortty-java: " + title + ": " + detail);
        }
    }

    private void pasteClipboard() {
        paste(false);
    }

    private void pastePrimary() {
        paste(true);
    }

    private void paste(boolean primary) {
        try {
            java.awt.datatransfer.Clipboard cb = primary
                    ? java.awt.Toolkit.getDefaultToolkit().getSystemSelection()
                    : java.awt.Toolkit.getDefaultToolkit().getSystemClipboard();
            if (cb == null) {
                clipTell(Clip.PASTE, "Paste", "there is nothing to paste from");
                return;
            }
            Object v = cb.getData(java.awt.datatransfer.DataFlavor.stringFlavor);
            if (v == null) return; // an empty clipboard is not an error
            pasteText(v.toString());
        } catch (Exception e) {
            // a missing clipboard is the case where the chord looks like it worked
            clipTell(Clip.PASTE, "Paste", "the clipboard could not be read");
        }
    }

    /**
     * Writes {@code text} to the child the way a paste does: the view goes back
     * to live and the text is bracketed when the app asked for it (`?2004`).
     * A dropped file arrives here, already quoted for the shell (`B33`).
     */
    public void pasteText(String text) {
        if (pty == null || text == null || text.isEmpty()) return;
        term.scrollToBottom();
        String s = text.replace("\r\n", "\r").replace('\n', '\r');
        if (term.bracketed) s = "\u001b[200~" + s + "\u001b[201~";
        send(s.getBytes(StandardCharsets.UTF_8));
        requestFullRepaint();
    }

    private void sendMouse(MouseEvent e, boolean press) {
        if (pty == null || term.mouseMode == 0 || !insideGrid(e)) return;
        int button = mouseButton(e.getButton());
        if (button < 0) return;
        // AWT delivers the horizontal wheel (X11 6/7) as press+release pairs,
        // but the wheel has no release in any protocol and never drags (`B41`)
        if (input.Mouse.isWheel(button)) {
            if (press) sendMouseEvent(e, button, true, false);
            return;
        }
        if (press) pressedButton = button; else pressedButton = -1;
        sendMouseEvent(e, button, press, false);
    }

    private void sendMouseDrag(MouseEvent e) {
        if (pty == null || term.mouseMode < 2 || pressedButton < 0 || !insideGrid(e)) return;
        sendMouseEvent(e, pressedButton, true, true);
    }

    private void sendMouseMove(MouseEvent e) {
        if (pty == null || term.mouseMode < 3 || !insideGrid(e)) return;
        sendMouseEvent(e, 3, true, true);
    }

    private void sendMouseWheel(java.awt.event.MouseWheelEvent e) {
        double raw = -e.getPreciseWheelRotation(); // up is positive
        if (raw == 0.0 || !Double.isFinite(raw)) return;
        switch (Wheel.owner(term.inAltScreen(), term.mouseMode, e.isShiftDown(),
                term.viewOff(), term.historySize())) {
            case Wheel.HISTORY -> {
                // the detent's press and release are one notch, never two
                if (Math.abs(raw) == 1.0 && twinOf(raw)) return;
                double lines = Wheel.lines(raw);
                scrollFrac += lines;
                int n = (int) scrollFrac;
                if (n != 0) {
                    scrollFrac -= n;
                    term.scrollView(n);
                    requestFullRepaint();
                }
            }
            case Wheel.CHILD_ARROWS -> {
                // a pager reads arrows natively; one arrow per notch is the same
                // count a mouse-reporting child would receive (`B94`)
                if (pty == null || !insideGrid(e)) return;
                int arrows = wheelNotches(raw);
                if (arrows == 0) return;
                byte[] bytes = input.Keys.encodeEvent(
                        arrows > 0 ? java.awt.event.KeyEvent.VK_UP : java.awt.event.KeyEvent.VK_DOWN,
                        '\0', 0, term.decckm, term.kbdFlags, input.Keys.EV_PRESS);
                if (bytes != null) for (int i = 0; i < Math.abs(arrows); i++) pty.write(bytes);
            }
            case Wheel.CHILD_MOUSE -> {
                if (pty == null || !insideGrid(e)) return;
                int n = wheelNotches(raw);
                if (n == 0) return;
                int button = n > 0 ? input.Mouse.WHEEL_UP : input.Mouse.WHEEL_DOWN;
                for (int i = 0; i < Math.abs(n); i++) sendMouseEvent(e, button, true, false);
            }
            default -> {
            }
        }
    }

    /**
     * Is this detent the twin of the one just before it? The wheel's press and
     * its release arrive ~1 ms apart and only one of them is a notch (`B100`).
     */
    private boolean twinOf(double raw) {
        long now = System.nanoTime();
        boolean repeated = Wheel.twin(raw > 0 ? 1 : -1, lastWheelDir, now - lastWheelNanos);
        lastWheelNanos = now;
        lastWheelDir = raw > 0 ? 1 : -1;
        return repeated;
    }

    /** One event is not one notch on a touchpad; a detent is, and X11 repeats it. */
    private int wheelNotches(double raw) {
        if (Math.abs(raw) == 1.0) {
            int dir = raw > 0 ? 1 : -1;
            return twinOf(raw) ? 0 : dir;
        }
        if (wheelFrac * raw < 0) wheelFrac = 0;
        wheelFrac += raw;
        int n = (int) wheelFrac;
        wheelFrac -= n;
        return n;
    }

    private void sendMouseEvent(MouseEvent e, int button, boolean press, boolean motion) {
        if (pty == null) return;
        int x, y;
        if (term.mousePixels) {
            x = Math.max(0, Math.min(term.cols * cellW() - 1, e.getX() - padding));
            y = Math.max(0, Math.min(term.rows * cellH() - 1, e.getY() - padding));
        } else {
            x = cellX(e);
            y = cellY(e);
        }
        send(input.Mouse.encode(
                new input.Mouse.Ev(button, x, y, press, motion, modifiers(e)),
                new input.Mouse.Proto(term.mouseSgr || term.mousePixels, term.mouseUtf8)));
    }

    private static int mouseButton(int awtButton) { return input.Mouse.fromAwt(awtButton); }

    private int modifiers(MouseEvent e) {
        int mod = 0;
        if (e.isShiftDown()) mod |= input.Mouse.MOD_SHIFT;
        if (e.isAltDown()) mod |= input.Mouse.MOD_ALT;
        if (e.isControlDown()) mod |= input.Mouse.MOD_CTRL;
        return mod;
    }

    private void openLink(String uri) {
        try {
            // one source for the schemes (`B87`): what the scanner offers is
            // exactly what this will hand to the desktop, so an underline never
            // promises a click that is refused
            if (!Links.opens(uri)) return;
            java.net.URI u = new java.net.URI(uri);
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop.getDesktop().browse(u);
            }
        } catch (Exception e) {
            System.err.println("tortty-java: cannot open link " + uri + ": " + e);
        }
    }

    private long sentBytes;

    private void send(byte[] b) {
        if (LATENCY) System.err.printf("LAT send n=%d t=%d%n", b.length, System.nanoTime());
        sentBytes += b.length;
        if (pty != null) pty.write(b);
    }

    /** How much has gone to the child — the mode's silence is measured here. */
    public long sentBytes() { return sentBytes; }

}
