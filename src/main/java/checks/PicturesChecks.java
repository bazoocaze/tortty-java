package checks;

import java.util.Base64;
import term.KittyImages;
import term.Sixel;
import term.Term;
import ui.Pictures;

/**
 * `B99`: a picture the terminal could not draw says so, once (`Rust fe49699`),
 * and a picture is sized by its header and capped by its pixels (`Rust 463c6f6`).
 *
 * <p>The failure has two halves. The wire half is what the protocol can answer:
 * a kitty transmission above the pixel cap gets its `EINVAL:pixels`, while an
 * `OSC 1337` and a sixel carry no error channel and answer nobody — those
 * refusals travel to the app, which says them in a box. The screen half is the
 * late one: an accepted picture whose bytes do not decode is a hole in the grid,
 * and the record of it keeps the same broken bytes from being decoded on every
 * paint.
 */
public final class PicturesChecks {

    private static final String E = "\u001b";

    private PicturesChecks() {
    }

    public static void run(Check c) {
        theRuleWaitsForANewVersion(c);
        aPictureIsSizedByItsHeader(c);
        thePixelCapIsAnsweredOnTheWire(c);
        aRefusalWithNoWireIsSaidToTheOwner(c);
        theCeilingsAreOneNumber(c);
        theWordsNameTheFailure(c);
    }

    /**
     * The rule is the version: an image that failed is not decoded again until a
     * resend gives it a new one, and the frame is recorded so what is built on it
     * is lost too while what came before still draws. An animation steps its
     * current frame several times a second and must not become a retry.
     */
    private static void theRuleWaitsForANewVersion(Check c) {
        Pictures p = new Pictures();
        c.is("a picture nobody has tried is not lost", !p.lost(7, 1, 1));
        c.is("the first failure is news", p.failed(7, 1, 1));
        c.is("and it is on file from then on", p.lost(7, 1, 1));
        c.is("the same version failing again is not news", !p.failed(7, 1, 1));
        c.eq("one picture, one entry", p.size(), 1);

        Pictures q = new Pictures();
        c.is("a failure at the third frame is news", q.failed(9, 5, 3));
        c.is("the frame that broke is lost", q.lost(9, 5, 3));
        c.is("and every frame built on it", q.lost(9, 5, 7));
        c.is("a frame before it still draws", !q.lost(9, 5, 2));
        c.is("an animation step does not retry it", q.lost(9, 5, 4));
        c.is("a resend is a new version, so it is tried again", !q.lost(9, 6, 3));
        c.is("and that failure is news too", q.failed(9, 6, 3));

        c.is("another picture is its own record", !p.lost(8, 1, 1));

        p.forget();
        c.eq("forgetting drops everything", p.size(), 0);
        c.is("and a picture that failed before is lost again", !p.lost(7, 1, 1));
    }

    /**
     * A PNG's own header is the authority: `s=`/`v=` beside it used to size the
     * stored picture differently from the decoded one, which draws the corner of
     * it (`Rust 463c6f6`).
     */
    private static void aPictureIsSizedByItsHeader(Check c) {
        Term t = new Term(20, 6);
        String r = reply(t, apc("a=T,f=100,s=9,v=9,i=7", pngHeader(2, 3)));
        c.is("the terminal takes a PNG whose header it can read: " + r, r.contains("OK"));
        KittyImages.Image img = t.images.image(7);
        c.is("the picture was stored", img != null);
        c.eq("the header says 2x3, and the hint beside it is ignored",
                img == null ? "<none>" : img.width + "x" + img.height, "2x3");

        // bytes 16…23 of something that is not a PNG are not a size: reading
        // them as one stored a picture nothing would ever decode
        byte[] notPng = pngHeader(2, 3);
        notPng[1] = 'X';
        Term u = new Term(20, 6);
        String r2 = reply(u, apc("a=T,f=100,s=2,v=3,i=11", notPng));
        c.is("a PNG without its signature is refused: " + r2, r2.contains("EINVAL:size"));
        c.is("and nothing was stored", u.images.image(11) == null);
    }

    /**
     * The cap is checked where the size is read, so a stream that names a million
     * pixels in a handful of bytes is refused before anything allocates them.
     */
    private static void thePixelCapIsAnsweredOnTheWire(Check c) {
        Term t = new Term(20, 6);
        String r = reply(t, apc("a=T,f=100,i=8", pngHeader(4000, 3000)));
        c.is("a picture above the pixel cap is refused: " + r, r.contains("EINVAL:pixels"));
        c.is("and nothing was stored", t.images.image(8) == null);

        Term u = new Term(20, 6);
        reply(u, apc("a=t,f=32,s=2,v=2,i=9", new byte[16]));
        String f = reply(u, apc("a=f,f=100,i=9", pngHeader(4000, 3000)));
        c.is("a frame above the cap is refused the same way: " + f, f.contains("EINVAL:pixels"));
        c.eq("and the image keeps its own size",
                u.images.image(9) == null ? "<none>" : u.images.image(9).width + "x"
                        + u.images.image(9).height, "2x2");
    }

    /**
     * An `OSC 1337` and a sixel have no reply channel, so what they are refused
     * for reaches the app, which says it once — a hole in the grid with no
     * explanation reads as a broken terminal.
     */
    private static void aRefusalWithNoWireIsSaidToTheOwner(Check c) {
        Term t = new Term(20, 6);
        String b64 = Base64.getEncoder().encodeToString(pngHeader(4000, 3000));
        Check.feed(t, E + "]1337;File=inline=1:" + b64 + "\u0007");
        java.util.List<String> why = t.takeRefused();
        c.eq("the iTerm2 picture above the cap is refused", why.size(), 1);
        c.is("and the words say why: " + why, !why.isEmpty() && why.get(0).contains("pixel cap"));
        c.is("reading the refusals empties them", t.takeRefused().isEmpty());

        Term s = new Term(20, 6);
        Check.feed(s, E + "P0;0;0q#1;2;100;0;0!9000000~" + E + "\\");
        java.util.List<String> said = s.takeRefused();
        c.eq("a sixel above the cap is refused", said.size(), 1);
        c.is("and named as a sixel: " + said, !said.isEmpty() && said.get(0).startsWith("sixel: "));
        c.is("a sixel that fits says nothing", fits());

        // iTerm2 carries no reply channel either, and a picture nothing can size
        // is not drawn: Rust refuses it with the same words
        byte[] unnamed = pngHeader(2, 3);
        unnamed[0] = 0;
        Term v = new Term(20, 6);
        Check.feed(v, E + "]1337;File=inline=1:"
                + Base64.getEncoder().encodeToString(unnamed) + "\u0007");
        java.util.List<String> nobody = v.takeRefused();
        c.eq("an iTerm2 picture whose size cannot be read is refused", nobody.size(), 1);
        c.is("with the words Rust uses: " + nobody,
                !nobody.isEmpty() && nobody.get(0).contains("not the size it claims"));
        c.eq("and no placement was made", v.images.placements().size(), 0);
    }

    private static boolean fits() {
        Term t = new Term(20, 6);
        Check.feed(t, E + "P0;0;0q#1;2;100;0;0!4~" + E + "\\");
        return t.takeRefused().isEmpty() && !t.images.paintOrder().isEmpty();
    }

    /**
     * `B100` (Rust `10d7fad`): the notice names the failure, never the id. The id
     * is what makes fifty broken pictures fifty boxes — each text different, so
     * the toast's `×N` never collapses them — and it says nothing the owner can
     * act on. One text per class of failure is the whole rule.
     */
    private static void theWordsNameTheFailure(Check c) {
        c.eq("a broken PNG says so, and nothing else", Pictures.undecoded(KittyImages.FMT_PNG),
                "the picture did not decode (broken PNG)");
        c.eq("a sixel says its own reason", Pictures.undecoded(KittyImages.FMT_SIXEL),
                "the picture did not decode (a sixel whose walk does not finish)");
        c.eq("and the alpha form is the same picture",
                Pictures.undecoded(KittyImages.FMT_SIXEL_ALPHA),
                Pictures.undecoded(KittyImages.FMT_SIXEL));
        c.eq("raw bytes that do not fill their size say so",
                Pictures.undecoded(KittyImages.FMT_RGBA),
                "the picture did not decode (raw data shorter than its size)");
        // three classes of failure, three texts: a regression that made them one
        // would be invisible to the equality above, and `×N` would then count a
        // sixel and a broken PNG as the same news
        String png = Pictures.undecoded(KittyImages.FMT_PNG);
        String sixel = Pictures.undecoded(KittyImages.FMT_SIXEL);
        String raw = Pictures.undecoded(KittyImages.FMT_RGBA);
        c.is("each class of failure keeps its own words: " + png + " | " + sixel + " | " + raw,
                !png.equals(sixel) && !sixel.equals(raw) && !png.equals(raw));
        c.is("and the words carry no number that would make them differ",
                !Pictures.undecoded(KittyImages.FMT_PNG).matches(".*\\d.*"));
    }

    /** One ceiling for every protocol, and the tests keep it from drifting. */
    private static void theCeilingsAreOneNumber(Check c) {
        c.eq("sixel and the image cap are the same number",
                Sixel.MAX_PIXELS, KittyImages.MAX_IMAGE_PIXELS);
        c.is("a picture exactly at the cap is taken",
                !KittyImages.tooBig(KittyImages.MAX_IMAGE_PIXELS, 1));
        c.is("one pixel past it is refused",
                KittyImages.tooBig(KittyImages.MAX_IMAGE_PIXELS + 1, 1));
    }

    /** The 24 bytes a PNG header is: the signature, `IHDR`, and the size. */
    private static byte[] pngHeader(int w, int h) {
        byte[] d = new byte[24];
        byte[] sig = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
        System.arraycopy(sig, 0, d, 0, 8);
        d[8] = 0;
        d[9] = 0;
        d[10] = 0;
        d[11] = 13;
        d[12] = 'I';
        d[13] = 'H';
        d[14] = 'D';
        d[15] = 'R';
        be32(d, 16, w);
        be32(d, 20, h);
        return d;
    }

    private static void be32(byte[] d, int off, int v) {
        d[off] = (byte) (v >>> 24);
        d[off + 1] = (byte) (v >>> 16);
        d[off + 2] = (byte) (v >>> 8);
        d[off + 3] = (byte) v;
    }

    private static String apc(String ctrl, byte[] data) {
        return E + "_G" + ctrl + ";" + Base64.getEncoder().encodeToString(data) + E + "\\";
    }

    private static String reply(Term t, String body) {
        t.takeChildOut();
        Check.feed(t, body);
        return Check.childOut(t);
    }
}
