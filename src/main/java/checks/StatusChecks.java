package checks;

import term.Status;

/**
 * `B96`: the state table. A {@link Status.State} is a **row**, not a kind — two
 * bits answer the only two questions anyone asks — and the record table is what
 * the progress display follows. The rules are checked here so no protocol has to
 * re-derive them.
 */
public final class StatusChecks {

    private StatusChecks() {
    }

    public static void run(Check c) {
        // the table: in flight, and does it call the user?
        c.is("working is in flight and silent", Status.State.WORKING.inFlight()
                && !Status.State.WORKING.notifies());
        c.is("blocked is in flight and calls", Status.State.BLOCKED.inFlight()
                && Status.State.BLOCKED.notifies());
        c.is("paused is the same row as blocked", Status.State.PAUSED.inFlight()
                && Status.State.PAUSED.notifies());
        c.is("error is not in flight and calls", !Status.State.ERROR.inFlight()
                && Status.State.ERROR.notifies());
        c.is("done is not in flight and calls", !Status.State.DONE.inFlight()
                && Status.State.DONE.notifies());
        c.is("idle is the same row as done", !Status.State.IDLE.inFlight()
                && Status.State.IDLE.notifies());
        c.is("a state we do not know is nothing, not idle", Status.State.parse("flyng") == null);

        // the `OSC 9;4` form feeds the root record
        Status s = new Status();
        c.is("nothing is on show at first", s.bar() == null);
        c.eq("a normal report is applied", s.fromProgress(1, 37), Status.Outcome.APPLIED);
        c.eq("with the state it names", s.bar().state(), Status.State.WORKING);
        c.eq("and the fraction", s.bar().progress(), 37);
        c.eq("drawn as a measured bar", Status.code(s.bar()), 1);
        long seq = s.seq();
        c.eq("the same numbers again is the same fact", s.fromProgress(1, 37), Status.Outcome.REPEAT);
        c.eq("so nothing moves", s.seq(), seq);
        c.eq("a new fraction does", s.fromProgress(1, 38), Status.Outcome.APPLIED);
        c.is("and the chrome is told", s.seq() > seq);

        // indeterminate carries no measure, and is a bar of its own
        s.fromProgress(3, -1);
        c.eq("indeterminate is working with no measure", s.bar().state(), Status.State.WORKING);
        c.eq("so it is its own face", Status.code(s.bar()), 3);

        // a final state is news and leaves no bar
        c.eq("an error is applied", s.fromProgress(2, 50), Status.Outcome.APPLIED);
        c.eq("and the record says so", s.root().state(), Status.State.ERROR);
        c.is("an error is not in flight, so nothing draws it", s.bar() == null);
        c.eq("and it asks the user", s.root().state().notifies(), true);
        c.eq("an error keeps the percentage the program gave", s.root().progress(), 50);

        // paused is in flight and asks: the wait's face
        s.fromProgress(4, 80);
        c.eq("a wait is in flight", s.bar().state(), Status.State.PAUSED);
        c.eq("and wears the wait's face", Status.code(s.bar()), 4);

        // `0` removes the record, and a second zero is a repeat
        c.eq("zero removes the record", s.fromProgress(0, -1), Status.Outcome.APPLIED);
        c.is("and the table is empty", s.isEmpty());
        c.eq("a second zero is a repeat", s.fromProgress(0, -1), Status.Outcome.REPEAT);

        // a digit the form does not know is not this form at all
        c.eq("an unknown digit is dropped whole", s.fromProgress(7, 50), Status.Outcome.UNKNOWN);
        c.is("and writes nothing", s.isEmpty());

        // a new prompt owns no record
        s.fromProgress(1, 10);
        s.dismiss();
        c.is("a new prompt dismisses the record", s.isEmpty());
        c.is("and the bar with it", s.bar() == null);

        // several lanes: the bar follows the newest still in flight, and the
        // older one comes back when the newer finishes
        Status lanes = new Status();
        lanes.fromProgress(1, 10);
        Status.Record first = lanes.root();
        c.eq("the first lane is the bar", lanes.bar().id(), "");
        c.is("a record knows its root", first.root());

        // a rich report owns the records: the progress form steps back for good
        Status rich = new Status();
        rich.fromProgress(1, 10);
        rich.put("", Status.State.WORKING, null, 50, "terraform", null, "applying");
        rich.lockProgress();
        c.eq("the progress form is refused once a rich report owns the table",
                rich.fromProgress(1, 90), Status.Outcome.LOCKED);
        c.eq("and the record is untouched", rich.root().progress(), 50);
        c.is("clear() takes the lock back", rich.seenReport());
        rich.clear();
        c.is("with everything else", !rich.seenReport());

        // the table is bounded, and the least recently updated leaves
        Status many = new Status();
        for (int i = 0; i < Status.RECORDS_MAX + 5; i++) {
            many.put("id" + i, Status.State.WORKING, null, -1, null, null, null);
            // touch the table's clock so the oldest is the one that stays oldest
            many.put("id" + i, Status.State.WORKING, null, i, null, null, null);
        }
        c.eq("the table is bounded", many.size(), Status.RECORDS_MAX);
        c.is("the newest id is in it", many.get("id" + (Status.RECORDS_MAX + 4)) != null);
        c.is("and the first ones left", many.get("id0") == null);

        // `RIS` takes everything, lock and all
        lanes.clear();
        c.is("clear() empties the table", lanes.isEmpty());
        c.is("and forgets the rich report", !lanes.seenReport());

        // the vocabulary the label and the bar read
        c.eq("a working record with a measure is 1", code(Status.State.WORKING, 5), 1);
        c.eq("without one it is 3", code(Status.State.WORKING, -1), 3);
        c.eq("a wait is 4", code(Status.State.PAUSED, 5), 4);
        c.eq("a block wears the wait's face", code(Status.State.BLOCKED, -1), 4);
        c.eq("a final state draws nothing", code(Status.State.ERROR, 5), 0);
        c.eq("and nothing at all is 0", Status.code(null), 0);
    }

    /** A record of the given state, for the display vocabulary check. */
    private static int code(Status.State state, int pct) {
        Status s = new Status();
        s.put("", state, null, pct, null, null, null);
        return Status.code(s.root());
    }
}
