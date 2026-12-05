package checks;

import term.Notif;
import term.Notifs;

/**
 * `B96`: the notification list — a call to come back, bounded, and keyed by
 * `(source, id)` so a program that updates one thing in a loop occupies one
 * entry. The rules here are the ones every source leans on, so they are checked
 * once, against the list itself.
 */
public final class NotifsChecks {

    private NotifsChecks() {
    }

    public static void run(Check c) {
        Notif.Source osc9 = Notif.Source.OSC9;

        Notifs list = new Notifs();
        list.push(osc9, null, null, "first", Notif.Shade.INFO);
        list.push(osc9, null, null, "second", Notif.Shade.INFO);
        c.eq("two messages are two entries, newest first",
                list.entries().get(0).body() + "|" + list.entries().get(1).body(), "second|first");
        c.eq("and the newest is the one a mark is about", list.newest().body(), "second");
        c.eq("the text is there for whoever asks", list.newestText(), "second");

        // the same `(source, id)` is the same notification being updated
        Notifs keyed = new Notifs();
        keyed.push(Notif.Source.OSC7501, "build", null, "working", Notif.Shade.INFO);
        keyed.push(Notif.Source.OSC7501, "build", null, "done", Notif.Shade.INFO);
        c.eq("an update replaces its own entry", keyed.size(), 1);
        c.eq("with the newest words", keyed.newest().body(), "done");
        keyed.push(Notif.Source.OSC99, "build", null, "99", Notif.Shade.INFO);
        c.eq("the same id under another source is another notification", keyed.size(), 2);
        c.eq("and it is the newest", keyed.newest().source(), Notif.Source.OSC99);

        // without an id there is no identity, so every push is a new entry
        Notifs anon = new Notifs();
        anon.push(osc9, null, null, "a", Notif.Shade.INFO);
        anon.push(osc9, null, null, "a", Notif.Shade.INFO);
        c.eq("no id, no identity", anon.size(), 2);

        // the BEL has no id and no words: one entry per tab, labelled by its source
        Notifs bell = new Notifs();
        bell.push(Notif.Source.BELL, null, null, null, Notif.Shade.INFO);
        bell.push(Notif.Source.BELL, null, null, null, Notif.Shade.INFO);
        c.eq("the bell replaces itself", bell.size(), 1);
        c.eq("and names itself, since it says nothing", bell.newest().label(), "BEL");
        c.is("an entry with no words and no bell is not an entry",
                !bell.push(osc9, null, null, null, Notif.Shade.INFO) && bell.size() == 1);

        // the cap keeps the last eight
        Notifs cap = new Notifs();
        for (int i = 0; i < 12; i++) cap.push(osc9, null, null, String.valueOf(i), Notif.Shade.INFO);
        c.eq("the list is bounded", cap.size(), Notifs.LIST_MAX);
        c.eq("the oldest paid for the newest", cap.newest().body(), "11");
        c.eq("and the list still ends with the eighth from the end",
                cap.entries().get(Notifs.LIST_MAX - 1).body(), "4");

        // a free field from the child is cleaned
        Notifs clean = new Notifs();
        StringBuilder longBody = new StringBuilder();
        for (int i = 0; i < Notifs.FIELD_MAX + 40; i++) longBody.append('a');
        clean.push(osc9, null, "ti\ntle", longBody.toString(), Notif.Shade.INFO);
        c.eq("a control character does not reach the list", clean.newest().title(), "title");
        c.eq("a long field is capped", clean.newest().body().length(), Notifs.FIELD_MAX);
        clean.push(osc9, null, null, "\u0001\u0002", Notif.Shade.INFO);
        c.eq("a message of control characters says nothing", clean.size(), 1);

        // title and body stay apart, and flatten for a surface with one line
        Notifs both = new Notifs();
        both.push(Notif.Source.OSC777, null, "make", "all done", Notif.Shade.INFO);
        c.eq("the title and the body are kept apart",
                both.newest().title() + "|" + both.newest().body(), "make|all done");
        c.eq("and flatten with a dash", both.newest().text(), "make \u2014 all done");
        both.push(Notif.Source.OSC777, null, null, "only a body", Notif.Shade.INFO);
        c.eq("one alone is itself", both.newest().text(), "only a body");

        // retiring one: latest wins, and a close of an absent id is not an event
        Notifs retire = new Notifs();
        retire.push(Notif.Source.OSC99, "1", null, "one", Notif.Shade.INFO);
        retire.push(Notif.Source.OSC99, "2", null, "two", Notif.Shade.INFO);
        c.is("an entry can be retired by its key", retire.remove(Notif.Source.OSC99, "1"));
        c.eq("and only that one", retire.size(), 1);
        c.is("closing an id twice is ignored", !retire.remove(Notif.Source.OSC99, "1"));
        c.is("the source is part of the key: another source still has its own",
                !retire.remove(Notif.Source.OSC7501, "2"));
        retire.clear();
        c.is("clear() empties the list", retire.isEmpty());
    }
}
