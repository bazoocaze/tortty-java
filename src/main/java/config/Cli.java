package config;

/**
 * The command line (`B30`), parsed once before AWT opens anything. It lives in a
 * package — not in `Main` — so the headless checks can drive it: a class in the
 * default package is unreachable from `checks`, as it is from any named package.
 */
public final class Cli {

    private Cli() {}

    /** `tortty-java <version>`, from the manifest the shaded jar carries. */
    public static String version() {
        // an absolute resource path, so the default package is not needed
        try (java.io.InputStream in = Cli.class.getResourceAsStream("/META-INF/MANIFEST.MF")) {
            if (in != null) {
                String v = new java.util.jar.Manifest(in).getMainAttributes()
                        .getValue("Implementation-Version");
                if (v != null && !v.isBlank()) return v;
            }
        } catch (Exception ignored) {
        }
        return "dev";
    }


    /** The name the help and the version line start with. */
    public static final String NAME = "tortty-java";

    /**
     * The usage text (`B101`): what `-h`/`--help` prints, and what an unknown
     * option carries with it. The list is what this program actually takes, so
     * `--icon` and `--no-state` are here even though the reference has no such
     * flag, and `-c` is the short form of `--config`.
     */
    public static String usage() {
        return NAME + " — a terminal in Java 21\n\n"
                + "USAGE:\n"
                + "  " + NAME + " [options]\n\n"
                + "OPTIONS:\n"
                + "  --cmd CMD             initial command (empty = $SHELL)\n"
                + "  --cols N --rows N     initial grid (default 80x24)\n"
                + "  -c, --config FILE     configuration file (default "
                + platform.Platforms.current().configDir() + ")\n"
                + "  --font-family NAME    family, or a comma separated list of them\n"
                + "  --font-size POINTS    size in points (file default: 12)\n"
                + "  --dpi N               dpi to convert points into pixels (default 96)\n"
                + "  --scrollback N        cap on history lines\n"
                + "  --debug-socket FILE   JSON introspection socket (default: the runtime directory)\n"
                + "  --debug-log FILE      diagnostic log file (off = disabled)\n"
                + "  --no-vsync            disables vertical sync (measures throughput, not the monitor)\n"
                + "  --prof                enables the cost counters (parse/draw/pty)\n"
                + "  --selftest            runs the core checks without opening a window, then exits\n"
                + "  --quit-after SECS     closes by itself after SECS seconds (automation)\n"
                + "  --dump-to FILE        at the end (and on SIGUSR1), writes the text of every tab\n"
                + "  --icon DIR            writes the bundled icon set into DIR, then exits (installers)\n"
                + "  --no-state            does not read or write the saved session\n"
                + "  -h, --help            this help\n"
                + "  -V, --version         version\n\n"
                + "The configuration file holds font, colors, bell, padding and scrollback:\n"
                + "the defaults and the keys are in docs/CONFIG.md\n";
    }

    /**
     * `0` for information (help, version), `2` for a usage error, as in the
     * reference. The two are told apart by the first word: a message that starts
     * with the program name is an answer, the rest is a complaint.
     */
    public static int exitCode(String msg) {
        return msg.startsWith(NAME + " ") ? 0 : 2;
    }

    /** A word the program does not take, with the usage glued to it. */
    private static String unknown(String flag) {
        return "unknown option: " + flag + "\n\n" + usage();
    }

    /** The `--debug-socket auto` path: the runtime dir, the name and our pid. */
    public static String autoSocketPath() {
        java.nio.file.Path run = platform.Platforms.current().runtimeDir();
        String dir = run == null ? "/tmp" : run.toString();
        return dir + "/tortty-java-" + ProcessHandle.current().pid() + ".sock";
    }

    public static final class Opts {
        public String debugSocket;
        public boolean noVsync;
        public boolean prof;
        public Float fontSize;
        public float dpi = -1;
        public String family;
        public Integer scrollback;
        public String configPath;
        public String cmd;
        public boolean noState;
        /** Where `--dump-to`/SIGUSR1 write; {@code null} = /tmp/tortty-dump.txt. */
        public String dumpTo;
        /** `--debug-log` path; {@code null} = whatever the config says. */
        public String debugLog;
        /** `--cols`/`--rows` for automation (the benchmark uses it). */
        public int cols = 80, rows = 24;
        /** Whether the size above was asked for: a probe, not a session. */
        public boolean sizeGiven;
        /** Runs the headless checks and exits, without opening a window (`B24`). */
        public boolean selftest;
        /** `--version`/`-V`: print and leave, without a window. */
        public boolean version;
        /**
         * `--icon DIR`: write the bundled icon set into DIR and leave, without a
         * window. The installers use it so the app carries its own icon.
         */
        public String icon;
        /** `--quit-after SECS`: close by itself, for automation. */
        public Integer quitAfter;
        /**
         * The usage error, or the help asked for (`B101`); {@code null} when the
         * line is fine. Before this, an unknown word was printed as "ignoring arg"
         * and the app started anyway, and a value that was not a number threw.
         */
        public String error;

        public static Opts parse(String[] args) {
            Opts o = new Opts();
            int i = 0;
            while (i < args.length) {
                String a = args[i];
                switch (a) {
                    case "-h", "--help" -> { o.error = usage(); return o; }
                    case "-V", "--version" -> o.version = true;
                    case "--no-vsync" -> o.noVsync = true;
                    case "--prof" -> o.prof = true;
                    case "--selftest" -> o.selftest = true;
                    case "--no-state" -> o.noState = true;
                    case "--cmd", "-c", "--config", "--font-family", "--font-size", "--dpi",
                         "--scrollback", "--debug-socket", "--debug-log", "--dump-to", "--icon",
                         "--cols", "--rows", "--quit-after" -> {
                        if (i + 1 >= args.length) {
                            o.error = "missing the value of " + a;
                            return o;
                        }
                        String v = args[i + 1];
                        switch (a) {
                            case "--cmd" -> o.cmd = v;
                            case "-c", "--config" -> o.configPath = v;
                            case "--font-family" -> o.family = v;
                            case "--font-size" -> o.fontSize = asFloat(o, a, v);
                            case "--dpi" -> o.dpi = asFloat(o, a, v);
                            case "--scrollback" -> o.scrollback = asInt(o, a, v);
                            case "--debug-socket" -> o.debugSocket = v;
                            case "--debug-log" -> o.debugLog = v;
                            case "--dump-to" -> o.dumpTo = v;
                            case "--icon" -> o.icon = v;
                            case "--cols" -> { Integer n = asInt(o, a, v); if (n != null) { o.cols = Math.max(1, n); o.sizeGiven = true; } }
                            case "--rows" -> { Integer n = asInt(o, a, v); if (n != null) { o.rows = Math.max(1, n); o.sizeGiven = true; } }
                            case "--quit-after" -> o.quitAfter = asInt(o, a, v);
                            default -> {
                                o.error = unknown(a);
                                return o;
                            }
                        }
                        if (o.error != null) return o;
                        i++;
                    }
                    default -> {
                        o.error = unknown(a);
                        return o;
                    }
                }
                i++;
            }
            return o;
        }

        /**
         * A number as asked for. A cell of the grid is clamped to one afterwards:
         * a grid needs at least a row and a column, as in the reference.
         */
        private static Integer asInt(Opts o, String flag, String v) {
            try {
                return Integer.parseInt(v);
            } catch (NumberFormatException e) {
                o.error = flag + " expects an integer: " + v;
                return null;
            }
        }

        private static Float asFloat(Opts o, String flag, String v) {
            try {
                return Float.parseFloat(v);
            } catch (NumberFormatException e) {
                o.error = flag + " expects a number: " + v;
                return null;
            }
        }

        /** The CLI beats the file, as in the Rust `Overrides`. */
        public void applyTo(Config c) {
            if (family != null) c.fontFamily = family;
            if (fontSize != null) c.fontSize = fontSize;
            if (scrollback != null) c.scrollback = Math.max(0, Math.min(100000, scrollback));
        }
    }
}
