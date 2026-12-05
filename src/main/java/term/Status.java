package term;

/**
 * What the program says it is doing (`B96`): one table of records per terminal,
 * and the state table every consumer reads.
 *
 * <p>Progress is **state**, not a call: it shows the same wherever it is drawn,
 * it goes away by itself, and it never asks the user. That is why it lives here
 * and not with the notifications — the same event may write to both (`OSC 9;4;2`
 * ends a record *and* raises a notice, which is the app's business).
 *
 * <p>A {@link State} is a **row of the table**, not a kind: nothing here looks at
 * where the state came from, and the two bits it carries ({@link State#inFlight()}
 * and {@link State#notifies()}) answer the only two questions anyone asks. The
 * repetition of a report is silent by construction — a record that already says
 * this is not a change — which spares every reader from comparing with the
 * previous state.
 *
 * <p>The records are keyed by the protocol's `id`: the empty key is the root
 * record, which is what `OSC 9;4` feeds while no rich report owns it. The
 * `OSC 7501` parser (the spec's limits, `msg`, the `app`/`id` hierarchy) is
 * backlog item `B97`; the table it fills is here.
 */
public final class Status {

    /** Records per terminal: the least recently updated leaves to make room. */
    public static final int RECORDS_MAX = 256;

    /** The states a program may report (`clear` is not a state: it removes). */
    public enum State {
        IDLE, WORKING, DONE, BLOCKED, PAUSED, ERROR;

        /** Is the work still going? The progress indicator's only question. */
        public boolean inFlight() {
            return this == WORKING || this == BLOCKED || this == PAUSED;
        }

        /**
         * Does reaching this state call the user? `done` is "the result is ready
         * and you have not seen it", so it does; `idle` says the same, one step
         * later.
         */
        public boolean notifies() {
            return this != WORKING;
        }

        /** The state as the protocol spells it. */
        public String stateName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** What a report's `state=` says; null for a value we do not know. */
        public static State parse(String v) {
            if (v == null) return null;
            return switch (v) {
                case "idle" -> IDLE;
                case "working" -> WORKING;
                case "done" -> DONE;
                case "blocked" -> BLOCKED;
                case "paused" -> PAUSED;
                case "error" -> ERROR;
                // a state added later must not read as `idle` on an older
                // terminal: the whole report is ignored instead
                default -> null;
            };
        }
    }

    /** Why a `blocked` record is blocked. */
    public enum Kind {
        PERMISSION, QUESTION, AUTH;

        public String kindName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Kind parse(String v) {
            if (v == null) return null;
            return switch (v) {
                case "permission" -> PERMISSION;
                case "question" -> QUESTION;
                case "auth" -> AUTH;
                default -> null;
            };
        }
    }

    /** What a report wrote: the keys of the last report that used that id. */
    public record Record(String id, State state, Kind kind, int progress,
                         String app, String title, String msg, long seq) {

        /** One line: the `msg`, else the `title`, else the app's name. */
        public String text() {
            if (msg != null && !msg.isEmpty()) return msg;
            if (title != null && !title.isEmpty()) return title;
            return app == null ? "" : app;
        }

        public boolean root() {
            return id == null || id.isEmpty();
        }
    }

    /** What one report did: it changed the table, or it was a repeat, or refused. */
    public enum Outcome {
        /** The record changed (or one was removed). */
        APPLIED,
        /** The same fact told twice: nothing moved, and nothing is announced. */
        REPEAT,
        /** A rich `7501` report owns the root: the progress form stays out. */
        LOCKED,
        /** Not this form at all (a digit we give no meaning to). */
        UNKNOWN
    }

    private final java.util.LinkedHashMap<String, Record> map = new java.util.LinkedHashMap<>();
    private long seq;
    private boolean seenReport;

    /** Bumped whenever the table changes: the chrome repaints when it moves. */
    public long seq() {
        return seq;
    }

    /** Whether a rich report was ever seen — the lock that keeps `OSC 9;4` out. */
    public boolean seenReport() {
        return seenReport;
    }

    /**
     * The `OSC 9;4` form feeding the root record: `0` removes it, `1` working, `2`
     * error (with the percentage the program gave, because a bar jumping to 100%
     * would say the command got further than it did), `3` busy with no measure,
     * `4` paused. Any other digit is not this form and is dropped whole — a state
     * added later must not read as "busy by guess".
     */
    public Outcome fromProgress(int state, int pct) {
        if (seenReport) return Outcome.LOCKED;
        State st;
        int progress;
        switch (state) {
            case 0 -> {
                if (map.remove("") != null) {
                    seq++;
                    return Outcome.APPLIED;
                }
                return Outcome.REPEAT;
            }
            case 1 -> {
                st = State.WORKING;
                progress = pct;
            }
            case 2 -> {
                st = State.ERROR;
                progress = pct;
            }
            case 3 -> {
                st = State.WORKING;
                progress = -1;
            }
            case 4 -> {
                st = State.PAUSED;
                progress = pct;
            }
            default -> {
                return Outcome.UNKNOWN;
            }
        }
        // a repeater (`9;4` at 1 Hz) must not churn the record: the same state and
        // the same percentage is the same fact told twice, which `put` decides
        return put("", st, null, progress, null, null, null);
    }

    /**
     * Writes one record, or says the table already says that.
     *
     * <p>This is the table's only writer, so every source gets the same three
     * rules: a record that repeats what is there moves nothing, the least recently
     * updated one leaves to make room beyond {@link #RECORDS_MAX}, and a change
     * bumps {@link #seq()} — the only edge the chrome paints on. The `OSC 7501`
     * parser (`B97`) is what will call it with a real id.
     */
    public Outcome put(String id, State state, Kind kind, int progress,
                       String app, String title, String msg) {
        String key = id == null ? "" : id;
        Record old = map.get(key);
        if (old != null && old.state() == state && old.kind() == kind
                && old.progress() == progress && java.util.Objects.equals(old.app(), app)
                && java.util.Objects.equals(old.title(), title)
                && java.util.Objects.equals(old.msg(), msg)) {
            return Outcome.REPEAT;
        }
        seq++;
        map.put(key, new Record(key, state, kind, progress, app, title, msg, seq));
        if (map.size() > RECORDS_MAX) {
            String oldest = null;
            long oldestSeq = Long.MAX_VALUE;
            for (Record r : map.values()) {
                if (r.seq() < oldestSeq) {
                    oldestSeq = r.seq();
                    oldest = r.id();
                }
            }
            if (oldest != null) map.remove(oldest);
        }
        return Outcome.APPLIED;
    }

    /**
     * The progress form steps back for good: a rich report (`OSC 7501`) owns the
     * records from now on, and `9;4` is refused until a `RIS`.
     */
    public void lockProgress() {
        seenReport = true;
    }

    /**
     * Records the table holds, root first — the root is the key `""` and the
     * `LinkedHashMap` keeps insertion order, so the root is looked up by name.
     */
    public java.util.List<Record> records() {
        java.util.List<Record> out = new java.util.ArrayList<>(map.size());
        Record root = map.get("");
        if (root != null) out.add(root);
        for (Record r : map.values()) if (!r.root()) out.add(r);
        return out;
    }

    public Record get(String id) {
        return map.get(id == null ? "" : id);
    }

    /** The root record: what `OSC 9;4` writes, and what a lone report becomes. */
    public Record root() {
        return map.get("");
    }

    /**
     * The record the progress display follows: the newest one **still in flight**,
     * not a stack of them. "Which of three lanes wins" answered the cheap way —
     * the last that reported — with the older lanes coming back when the newer
     * finishes (a finished record is not in flight).
     */
    public Record bar() {
        Record best = null;
        for (Record r : map.values()) {
            if (!r.state().inFlight()) continue;
            if (best == null || r.seq() >= best.seq()) best = r;
        }
        return best;
    }

    public int size() {
        return map.size();
    }

    public boolean isEmpty() {
        return map.isEmpty();
    }

    /**
     * A new shell prompt (`OSC 133;A`): every record goes.
     *
     * <p>Not just the ones in flight: `done`/`error`/`idle` draw nothing any more,
     * so nothing is lost, and keeping them would make the *next* command's final
     * report read as a repeat. The record's only jobs are the progress and being
     * the memory that makes a repeat silent, and both are per command. The notice
     * itself does not live here: it is the terminal's notification list.
     */
    public void dismiss() {
        if (map.isEmpty()) return;
        map.clear();
        seq++;
    }

    /** `RIS`, and a new terminal: every record goes, lock and all. */
    public void clear() {
        map.clear();
        seq++;
        seenReport = false;
    }

    /**
     * The display's vocabulary, which is `OSC 9;4`'s: `1` working, `3` working with
     * no measure, `4` a wait, `0` nothing to draw.
     *
     * <p>There is no code for `error` or `done` on purpose: neither is in flight,
     * so neither is ever a {@link #bar()}, and a finished command leaves no bar
     * behind — what remains is the notice, which is where the verdict belongs. A
     * `blocked` record is a pause that asks the user, so it wears the wait's face,
     * exactly as the Rust version derives it.
     */
    public static int code(Record r) {
        if (r == null || !r.state().inFlight()) return 0;
        return switch (r.state()) {
            case WORKING -> r.progress() < 0 ? 3 : 1;
            default -> 4;
        };
    }
}
