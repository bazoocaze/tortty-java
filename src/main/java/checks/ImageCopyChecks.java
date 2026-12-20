package checks;

import term.KittyImages;
import term.Term;
import ui.ImageClip;

import java.awt.image.BufferedImage;
import java.util.Base64;

/**
 * Copying a picture out of the grid: the placement model's visible rectangle
 * and click target, and the codec that turns an image into clipboard PNG bytes.
 *
 * <p>The model checks mirror Rust's graphics tests: the source crop is cut by
 * the viewport and the history offset, and the click looks at the same top
 * placement the painter drew. The codec checks cover exact PNG passthrough,
 * cropping, raw-to-PNG encoding and refusal.
 */
public final class ImageCopyChecks {

    private static final String E = "\u001b";
    /** A 2x2 RGB image: four pixels, twelve bytes. */
    private static final byte[] PX2 = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};

    private ImageCopyChecks() {}

    public static void run(Check c) {
        theVisibleRectIsCutByTheView(c);
        theClickFindsTheTopPlacement(c);
        theClickFollowsTheHistoryOffset(c);
        theCodecRoundTripsAndCrops(c);
        pngBytesPassesAPngThroughAndRefusesABrokenOne(c);
        rawPicturesBecomePng(c);
        theClipboardCeilingIsTheMeasuredOne(c);
    }

    private static String apc(String ctrl) {
        return E + "_G" + ctrl + ";" + E + "\\";
    }

    private static String apc(String ctrl, byte[] data) {
        return E + "_G" + ctrl + ";"
                + Base64.getEncoder().encodeToString(data) + E + "\\";
    }

    /** The visible rectangle: whole, cut by the right and bottom edges, above view. */
    private static void theVisibleRectIsCutByTheView(Check c) {
        Term t = new Term(10, 10);
        byte[] raw = new byte[100 * 50 * 3];
        Check.feed(t, E + "[1;1H");
        Check.feed(t, apc("a=T,f=24,s=100,v=50,i=1,x=0,y=0,w=80,h=30,c=5,r=4", raw));
        KittyImages.Placement p = t.images.placements().get(0);
        c.eq("the whole crop in a wide view is unchanged", p.visible(10, 10, 0),
                new int[] {0, 0, 80, 30});
        c.eq("the right edge cuts 2 of 5 columns", p.visible(2, 10, 0),
                new int[] {0, 0, 32, 30});
        c.eq("the bottom cuts 2 of 4 rows", p.visible(10, 2, 0),
                new int[] {0, 0, 80, 15});
        c.eq("a placement above the view shows nothing", p.visible(10, 5, 10),
                new int[] {0, 0, 0, 0});
    }

    /** The click lands on the same placement the painter draws on top. */
    private static void theClickFindsTheTopPlacement(Check c) {
        Term t = new Term(10, 8);
        Check.feed(t, E + "[1;1H");
        Check.feed(t, apc("a=T,f=24,s=2,v=2,i=1,z=1", PX2));
        Check.feed(t, E + "[1;1H");
        Check.feed(t, apc("a=T,f=24,s=2,v=2,i=2,z=0", PX2));
        KittyImages.Placement top = t.images.placementAt(0, 0);
        c.is("a higher z is on top", top != null && top.imageId == 1);

        Term u = new Term(10, 8);
        Check.feed(u, E + "[1;1H");
        Check.feed(u, apc("a=T,f=24,s=2,v=2,i=9,z=0", PX2));
        Check.feed(u, E + "[1;1H");
        Check.feed(u, apc("a=T,f=24,s=2,v=2,i=7,z=0", PX2));
        top = u.images.placementAt(0, 0);
        c.is("a tie goes to the higher image id (paint order's last)", top != null && top.imageId == 9);

        Term v = new Term(10, 8);
        Check.feed(v, E + "[1;1H");
        Check.feed(v, apc("a=T,f=24,s=2,v=2,i=5,z=-1", PX2));
        top = v.images.placementAt(0, 0);
        c.is("a negative z under the text is still found", top != null && top.imageId == 5);
        c.is("an empty cell has no placement", v.images.placementAt(5, 5) == null);

        Term w = new Term(10, 8);
        Check.feed(w, E + "[1;1H");
        Check.feed(w, apc("a=T,f=24,s=2,v=2,i=3,U=1,c=1,r=1", PX2));
        c.is("a virtual U=1 placement has no click target",
                w.images.placementAt(0, 0) == null && w.images.targetAtView(0, 0, 10, 8, 0) == null);
    }

    /** History: the view offset decides which buffer row a screen row means. */
    private static void theClickFollowsTheHistoryOffset(Check c) {
        Term t = new Term(6, 4);
        Check.feed(t, E + "[4;1H");
        Check.feed(t, apc("a=T,f=24,s=2,v=2,i=1", PX2));
        KittyImages.Placement p = t.images.placements().get(0);
        for (int i = 0; i < 20 && p.line > -1; i++) Check.feed(t, "\n");
        c.eq("the picture scrolled into the history", p.line, -1);
        c.eq("the history view sees the whole crop", p.visible(6, 4, 1),
                new int[] {0, 0, 2, 2});
        c.eq("the live view sees none of it", p.visible(6, 4, 0),
                new int[] {0, 0, 0, 0});

        c.is("at the live view the click finds nothing there", t.imageTarget(0, 0) == null);
        t.scrollView(1);
        KittyImages.Target target = t.imageTarget(0, 0);
        c.is("the history view finds the picture on the row the painter draws",
                target != null && target.whole());
        c.is("and the row beside it is empty", t.imageTarget(0, 1) == null);
        t.scrollToBottom();
        c.is("back at live, the same cell has no target", t.imageTarget(0, 0) == null);
    }

    private static BufferedImage picture(int w, int h) {
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                bi.setRGB(x, y, 0xFF000000 | ((x * 40 + 10) << 16)
                        | ((y * 50 + 20) << 8) | (x + y * 7 + 3));
            }
        }
        return bi;
    }

    private static void theCodecRoundTripsAndCrops(Check c) {
        BufferedImage bi = new BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB);
        int[] px = {0xFF112233, 0xFF445566, 0xFF778899,
                0xFFFFFFFF, 0x00000000, 0xFF010203};
        bi.setRGB(0, 0, 3, 2, px, 0, 3);
        byte[] png = ImageClip.encodePng(bi);
        c.is("an image encodes to PNG bytes", png != null && png.length > 0);
        BufferedImage back = ImageClip.decode(png, KittyImages.FMT_PNG, 0, 0);
        c.is("and decodes back", back != null);
        if (back != null) {
            c.eq("the PNG keeps its width", back.getWidth(), 3);
            c.eq("and its height", back.getHeight(), 2);
            c.eq("and its pixels", back.getRGB(0, 0, 3, 2, null, 0, 3), px);
        }

        BufferedImage src = picture(4, 3);
        BufferedImage crop = ImageClip.crop(src, 1, 1, 2, 2);
        c.is("a crop inside the image is built", crop != null);
        if (crop != null) {
            c.eq("the crop has the asked width", crop.getWidth(), 2);
            c.eq("and height", crop.getHeight(), 2);
            c.eq("and the source pixels", crop.getRGB(0, 0, 2, 2, null, 0, 2),
                    src.getRGB(1, 1, 2, 2, null, 0, 2));
        }
        c.is("a crop past the right edge is refused", ImageClip.crop(src, 3, 0, 2, 1) == null);
        c.is("a crop past the bottom is refused", ImageClip.crop(src, 0, 2, 1, 2) == null);
        c.is("a zero-size crop is refused", ImageClip.crop(src, 0, 0, 0, 1) == null);
        c.is("a negative origin is refused", ImageClip.crop(src, -1, 0, 1, 1) == null);
    }

    /** The dangerous header: 24 bytes the protocol accepts and the decoder refuses. */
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

    private static void pngBytesPassesAPngThroughAndRefusesABrokenOne(Check c) {
        byte[] png = ImageClip.encodePng(picture(4, 3));
        Term t = new Term(10, 4);
        Check.feed(t, apc("a=T,f=100,i=1", png));
        KittyImages.Image img = t.images.image(1);
        c.is("the terminal stored the whole PNG", img != null);
        ImageClip.Encoded whole = ImageClip.pngBytes(img, null, 0);
        c.is("a whole PNG is copied", whole != null);
        if (whole != null) {
            c.eq("as the exact original bytes", whole.png(), png);
            c.eq("with its width", whole.width(), 4);
            c.eq("and height", whole.height(), 3);
        }
        ImageClip.Encoded cut = ImageClip.pngBytes(img, new int[] {1, 1, 2, 2}, 0);
        c.is("a visible rect is cropped", cut != null);
        if (cut != null) {
            c.eq("to the asked width", cut.width(), 2);
            c.eq("and height", cut.height(), 2);
            c.is("and is not the whole picture's bytes",
                    !java.util.Arrays.equals(cut.png(), png));
            BufferedImage decoded = ImageClip.decode(cut.png(), KittyImages.FMT_PNG, 0, 0);
            BufferedImage source = ImageClip.decode(png, KittyImages.FMT_PNG, 0, 0);
            c.is("the crop decodes", decoded != null && source != null);
            if (decoded != null && source != null) {
                c.eq("and its pixels match the source crop",
                        decoded.getRGB(0, 0, 2, 2, null, 0, 2),
                        source.getRGB(1, 1, 2, 2, null, 0, 2));
            }
        }
        c.is("a crop outside the image is refused",
                ImageClip.pngBytes(img, new int[] {3, 2, 2, 2}, 0) == null);

        Term b = new Term(10, 4);
        Check.feed(b, apc("a=T,f=100,i=5", pngHeaderOnly(2, 2)));
        c.is("the terminal takes a broken PNG on the wire", b.images.image(5) != null);
        c.is("but copying it refuses it", ImageClip.pngBytes(b.images.image(5), null, 0) == null);
    }

    private static void rawPicturesBecomePng(Check c) {
        Term t = new Term(10, 4);
        byte[] rgba = {(byte) 1, (byte) 2, (byte) 3, (byte) 0xFF,
                (byte) 4, (byte) 5, (byte) 6, (byte) 0xFF,
                (byte) 7, (byte) 8, (byte) 9, (byte) 0xFF,
                (byte) 10, (byte) 11, (byte) 12, (byte) 0xFF};
        Check.feed(t, apc("a=T,f=32,s=2,v=2,i=2", rgba));
        ImageClip.Encoded enc = ImageClip.pngBytes(t.images.image(2), null, 0);
        c.is("raw RGBA encodes as PNG", enc != null);
        if (enc != null) {
            c.eq("with the image's width", enc.width(), 2);
            c.eq("and height", enc.height(), 2);
            BufferedImage back = ImageClip.decode(enc.png(), KittyImages.FMT_PNG, 0, 0);
            c.is("and decodes", back != null);
            if (back != null) {
                c.eq("with the raw pixels", back.getRGB(0, 0, 2, 2, null, 0, 2),
                        new int[] {0xFF010203, 0xFF040506, 0xFF070809, 0xFF0A0B0C});
            }
        }

        Term r = new Term(10, 4);
        Check.feed(r, apc("a=T,f=24,s=2,v=2,i=3", PX2));
        ImageClip.Encoded rgb = ImageClip.pngBytes(r.images.image(3), null, 0);
        c.is("raw RGB encodes as PNG too", rgb != null);
        if (rgb != null) {
            BufferedImage back = ImageClip.decode(rgb.png(), KittyImages.FMT_PNG, 0, 0);
            c.is("and decodes", back != null && back.getWidth() == 2 && back.getHeight() == 2);
        }
    }

    private static void theClipboardCeilingIsTheMeasuredOne(Check c) {
        c.eq("the clipboard limit is X's measured request size",
                ImageClip.MAX_PNG, 16_777_212);
        c.is("a PNG at the limit fits", !ImageClip.tooBig(ImageClip.MAX_PNG));
        c.is("one byte past it does not", ImageClip.tooBig(ImageClip.MAX_PNG + 1));
    }
}
