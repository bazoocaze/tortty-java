package pty;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import platform.Platform;
import platform.Platforms;
import platform.Pty;
import platform.PtySpec;
import prof.Prof;

/**
 * Child on a pty: spawn, read on its own thread, resize with the window.
 *
 * <p>The wire belongs to {@link Platform} ({@code platform.linux} today); what is
 * here is the part that is the same everywhere — the inbox the reader fills, the
 * thread that does it, the farewell, the pixel size the font implies, and the
 * directory the tab is really in, which the platform answers and this only asks.
 */
public final class ChildPty {

    private static final boolean LATENCY = Boolean.getBoolean("tortty.debug.latency");
    private final Platform platform;
    private final Pty pty;
    private final OutputStream out;
    private final InputStream in;
    private final Thread reader;
    private final java.util.concurrent.BlockingQueue<byte[]> queue =
            new java.util.concurrent.LinkedBlockingQueue<>();
    private volatile int cols, rows;
    /** Cell size in pixels, from the font; the pixel half of the window size. */
    private volatile int cellW, cellH;
    private volatile boolean closed;

    public ChildPty(String cmd, int cols, int rows) throws IOException {
        this(cmd, null, cols, rows, null, DEFAULT_TERM);
    }

    public ChildPty(String cmd, String shell, int cols, int rows) throws IOException {
        this(cmd, shell, cols, rows, null, DEFAULT_TERM);
    }

    public ChildPty(String cmd, String shell, int cols, int rows, String dir) throws IOException {
        this(cmd, shell, cols, rows, dir, DEFAULT_TERM);
    }

    /**
     * What `$TERM` says when the config says nothing: the safest name, because
     * its terminfo is everywhere. A caller that wants `chafa` and friends to pick
     * a picture format on their own sets `term` (`B67`) — that choice is a
     * property of the terminal, not of a tab.
     */
    public static final String DEFAULT_TERM = "xterm-256color";

    /**
     * @param dir  working directory for the child; {@code null} keeps the JVM's
     *             own, and a new tab passes the cwd the previous one reported.
     * @param term the `$TERM` the child sees; {@code null} or empty is
     *             {@link #DEFAULT_TERM}.
     */
    public ChildPty(String cmd, String shell, int cols, int rows, String dir, String term) throws IOException {
        this.cols = cols; this.rows = rows;
        this.platform = Platforms.current();
        // the shell, its command line and the wire are the platform's business;
        // this only says which of the two it wants
        String sh = platform.shell(shell);
        String[] command;
        if (cmd != null) {
            command = platform.command(cmd);
        } else {
            command = new String[] {sh == null ? "sh" : sh};
        }
        Map<String, String> env = new HashMap<>(System.getenv());
        env.put("TERM", term == null || term.isEmpty() ? DEFAULT_TERM : term);
        env.put("COLORTERM", "truecolor");
        env.put("TERM_PROGRAM", "tortty-java");
        env.putAll(platform.shellEnv(sh));
        // $COLUMNS/$LINES? vim/mc don't use them; the window size is the source.
        env.put("COLUMNS", Integer.toString(cols));
        env.put("LINES", Integer.toString(rows));

        String workDir = (dir != null && !dir.isEmpty()) ? dir : System.getProperty("user.dir");
        this.pty = platform.openPty(new PtySpec(command, env, workDir, cols, rows));
        this.in = pty.in();
        this.out = pty.out();

        byte[] buf = new byte[65536];
        this.reader = new Thread(() -> {
            while (!closed) {
                long t0 = System.nanoTime();
                int n;
                try {
                    n = in.read(buf);
                } catch (IOException e) {
                    break;
                }
                if (LATENCY) System.err.printf("LAT pty-read t=%d n=%d blocked=%.3fms%n",
                        System.nanoTime(), n, (System.nanoTime() - t0) / 1e6);
                if (n <= 0) {
                    if (n < 0) break;
                    continue;
                }
                Prof.addPty(System.nanoTime() - t0, n);
                byte[] chunk = new byte[n];
                System.arraycopy(buf, 0, chunk, 0, n);
                queue.offer(chunk);
                Runnable w = wake;
                if (w != null) w.run();
                java.util.function.Consumer<byte[]> c = chunkConsumer;
                if (c != null) c.accept(chunk);
            }
        }, "pty-read");
        reader.setDaemon(true);
    }

    public void start() { reader.start(); }

    private volatile Runnable wake;
    private volatile java.util.function.Consumer<byte[]> chunkConsumer;

    public void setWake(Runnable r) { this.wake = r; }
    public void setConsumer(java.util.function.Consumer<byte[]> c) { this.chunkConsumer = c; }

    public java.util.concurrent.BlockingQueue<byte[]> queue() { return queue; }

    public boolean write(byte[] data) {
        if (closed) return false;
        try {
            out.write(data);
            out.flush();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public boolean write(String s) {
        return write(s.getBytes(StandardCharsets.UTF_8));
    }

    public synchronized void resize(int cols, int rows) {
        if (cols <= 0 || rows <= 0) return;
        if (cols == this.cols && rows == this.rows) return;
        this.cols = cols; this.rows = rows;
        // the grid and the pixels travel together: the wire clears the pixel half
        // whenever it carries the grid, so a second call would undo the first
        pty.resize(cols, rows, cellW, cellH);
        System.out.flush();
    }

    /**
     * Tells the child how big a cell is, in pixels: with the grid it gives the
     * window size in pixels a client asks the terminal for (`kitten icat` refuses
     * to draw without it). A font change lands here.
     */
    public synchronized void setCellSize(int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (w == cellW && h == cellH) return;
        cellW = w; cellH = h;
        applyPixels();
    }

    /** The cell size the child was told about, {@code {w, h}} (zeros = never told). */
    public int[] cellSize() { return new int[] {cellW, cellH}; }

    /**
     * What the child reads back through the window size — {@code {rows, cols,
     * xpixels, ypixels}} — or {@code null} when it cannot be read.
     */
    public int[] winSize() { return pty.pixels(); }

    /** The grid and the pixels, in the one call the wire takes. */
    private void applyPixels() {
        if (cols <= 0 || rows <= 0) return;
        pty.resize(cols, rows, cellW, cellH);
    }

    public boolean isAlive() { return !closed && pty.alive(); }

    public boolean childExited() {
        try {
            return !pty.alive();
        } catch (Exception e) {
            return closed;
        }
    }

    /**
     * The directory the tab is really in: the platform's answer (on Linux, the cwd
     * of the shell's last descendant, which is what a full-screen program like
     * `mc` changes). {@code null} when the system cannot say.
     */
    public String cwd() { return platform.knownCwd(pid()); }

    /**
     * Asks the child to leave without cutting the wire (`B48`): the reader keeps
     * delivering, so whatever the child prints on its way out still lands in the
     * grid before the picture is taken. {@link #destroy()} is the hard version.
     *
     * <p>On Linux this is the hangup signal, what a terminal sends when it
     * closes — not the pty's `destroy()`, the terminate signal that every
     * interactive shell ignores (measured: `zsh` keeps the terminate signal in
     * its signal ignored set and never leaves, so the farewell waited its whole
     * cap on every quit, `B73`).
     */
    public void hangup() {
        boolean sent = platform.hangup(pid());
        // no hangup on this system: a terminate signal is all there is
        if (!sent) pty.destroy();
    }

    /** The child's pid, or 0 when the wire does not say. */
    public int pid() { return pty.pid(); }

    /**
     * Stops the reader delivering chunks, without killing the child: the caller
     * has taken the grid away from it (the picture is about to be taken) and a
     * chunk landing mid-photograph is a torn snapshot — measured, a
     * `ConcurrentModificationException` in `Term.snapshot()` with a `cat` still
     * running (`L23`). A read already blocked in the pty is abandoned by the
     * caller's own guard, which is why this only has to be best effort.
     */
    public void stopReading() {
        closed = true;
        try { reader.interrupt(); } catch (Exception ignored) { }
    }

    public void destroy() {
        closed = true;
        final Pty p = pty;
        p.destroy();
        try { reader.interrupt(); } catch (Exception ignored) { }
        // A shell that ignores the terminate signal (a `trap '' TERM` in the profile) would
        // outlive its tab: the grace is followed by a kill, the way a pty hangup
        // ends it in the Rust version.
        Thread t = new Thread(() -> {
            for (int i = 0; i < 10 && p.alive(); i++) {
                try { Thread.sleep(100); } catch (InterruptedException e) { return; }
            }
            if (p.alive()) {
                // the platform's group kill, which is what takes the programs the
                // child started with it (`L24`) — measured: a shell that ignores
                // `TERM`/`HUP` and the `sleep` it forked both went
                p.destroyForcibly();
            }
        }, "pty-kill");
        t.setDaemon(true);
        t.start();
    }
}
