package checks;

import ui.Clip;

/**
 * `B94`: a copy that does not land says so — the chord every time, because a key
 * that silently does nothing is found out at the paste with the text gone; the
 * unasked kinds (a drag's PRIMARY, a program's `OSC 52`) once each, because they
 * happen constantly and a box for each would cover the grid.
 */
public final class ClipChecks {

    private ClipChecks() {
    }

    public static void run(Check c) {
        Clip k = new Clip();
        c.is("a chord speaks the first time", k.tell(Clip.ASKED));
        c.is("and again the second", k.tell(Clip.ASKED));
        c.is("and the tenth", k.tell(Clip.ASKED));

        c.is("a drag's PRIMARY speaks once", k.tell(Clip.PRIMARY));
        c.is("and then stays quiet", !k.tell(Clip.PRIMARY));
        c.is("the memory says it already spoke", k.spoken(Clip.PRIMARY));

        c.is("a program's OSC 52 is its own kind", k.tell(Clip.OSC52));
        c.is("and is quiet afterwards", !k.tell(Clip.OSC52));
        c.is("the two unasked kinds do not share a voice",
                !k.tell(Clip.PRIMARY) && !k.tell(Clip.OSC52));

        c.is("a paste that found nothing speaks once", k.tell(Clip.PASTE));
        c.is("and not twice", !k.tell(Clip.PASTE));

        k.forget();
        c.is("forget() makes the kinds new again",
                k.tell(Clip.PRIMARY) && k.tell(Clip.OSC52) && k.tell(Clip.PASTE));

        c.is("the reason names the display, which is what is missing",
                Clip.GONE.contains("display"));
        c.is("a kind that is not one is never told", !k.tell(7) && !k.tell(-1));
        c.is("and does not claim to have spoken", !k.spoken(7));
    }
}
