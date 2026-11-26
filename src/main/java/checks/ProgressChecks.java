package checks;

import ui.Progress;

/**
 * `B93`: where a program's progress shows ({@code progress_show}). The rule is
 * pure, so it is proved here rather than in a painted frame: the suffix the label
 * carries, the word a program that gave no measure gets, and the guarantee that a
 * long title loses characters before the percentage does.
 */
public final class ProgressChecks {

    private ProgressChecks() {
    }

    public static void run(Check c) {
        suffix(c);
        labels(c);
        words(c);
    }

    private static void suffix(Check c) {
        c.eq("nothing is working, nothing on the name", Progress.suffix(0, -1), "");
        c.eq("a measure rides on the name", Progress.suffix(1, 42), " 42%");
        c.eq("zero is a measure, not an absence", Progress.suffix(1, 0), " 0%");
        c.eq("the bar and the name agree on the ceiling", Progress.suffix(1, 140), " 100%");
        c.eq("no measure, so the state says it", Progress.suffix(1, -1), " working");
        c.eq("an error with no measure says error", Progress.suffix(2, -1), " error");
        c.eq("a paused job says paused", Progress.suffix(4, -1), " paused");
        c.eq("indeterminate is still work", Progress.suffix(3, -1), " working");
        c.eq("an error with a measure keeps the number", Progress.suffix(2, 60), " 60%");
        c.eq("and a finished job leaves the name alone", Progress.suffix(0, 60), "");
    }

    private static void words(Check c) {
        c.eq("error is a word", Progress.stateWord(2), "error");
        c.eq("paused is a word", Progress.stateWord(4), "paused");
        c.eq("and the rest are work", Progress.stateWord(1), "working");
        c.eq("including the one with no number", Progress.stateWord(3), "working");
    }

    private static void labels(Check c) {
        c.eq("the bar face leaves the name exactly as it was",
                Progress.label("build", false, Progress.BAR, 1, 42, 24), "build");
        c.eq("the title face writes the percentage on it",
                Progress.label("build", false, Progress.TITLE, 1, 42, 24), "build 42%");
        c.eq("none writes nothing, whatever the program says",
                Progress.label("build", false, Progress.NONE, 1, 42, 24), "build");
        c.eq("the badge comes first",
                Progress.label("build", true, Progress.TITLE, 1, 42, 24), "\u2022 build 42%");
        c.eq("a long name is cut, and the percentage survives",
                Progress.label("a-very-long-directory-name", false, Progress.TITLE, 1, 42, 24),
                "a-very-long-directo\u2026 42%");
        c.eq("counting: the percentage is 4 of the 24",
                Progress.label("a-very-long-directory-name", false, Progress.TITLE, 1, 42, 24).length(),
                24);
        c.eq("a name that fits is not cut",
                Progress.label("aaaaaaaaaaaaaaaaaaaa", false, Progress.TITLE, 1, 42, 24),
                "aaaaaaaaaaaaaaaaaaaa 42%");
        c.eq("a title already too long is cut on the bar face too",
                Progress.label("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", false, Progress.BAR, 1, 42, 24),
                "aaaaaaaaaaaaaaaaaaaaaaa\u2026");
        c.eq("an empty title is just the suffix",
                Progress.label("", false, Progress.TITLE, 1, 7, 24), " 7%");
    }
}
