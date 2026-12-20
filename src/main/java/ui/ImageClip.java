package ui;

import term.KittyImages;
import term.Sixel;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * Bytes and pixels for the picture copy: the one codec the screen and
 * the clipboard share, headless-safe (no {@code Toolkit}).
 *
 * <p>The screen decodes through {@link #decode} and {@link #imageOf}; the
 * clipboard takes the bytes through {@link #pngBytes}. Only the root frame is
 * copied, even while an animation plays — the frames are not, as Rust's
 * {@code picture_png} reads the root image. A whole PNG is passed through
 * untouched (the exact bytes the client sent) after checking that it decodes,
 * so a broken picture the screen refused is not copied as if it were whole.
 */
public final class ImageClip {

    /** Measured X maximum request size (Rust {@code 7574c2f}). */
    public static final int MAX_PNG = 16_777_212;

    /** One encoded picture: the PNG bytes and the size the pixels have. */
    public record Encoded(int width, int height, byte[] png) {}

    private ImageClip() {}

    /** Whether a PNG of this many bytes is past what the clipboard takes. */
    public static boolean tooBig(int length) {
        return length > MAX_PNG;
    }

    /** Decodes one image payload: PNG through ImageIO, raw RGB/RGBA by hand. */
    public static BufferedImage decode(byte[] data, int format, int w, int h) {
        if (data == null) return null;
        try {
            if (format == KittyImages.FMT_PNG) {
                return ImageIO.read(new ByteArrayInputStream(data));
            }
            if (format != KittyImages.FMT_RGB && format != KittyImages.FMT_RGBA) return null;
            if (w <= 0 || h <= 0) return null;
            boolean rgba = format == KittyImages.FMT_RGBA;
            int bpp = rgba ? 4 : 3;
            if ((long) w * h * bpp > data.length) return null;
            BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            int[] row = new int[w];
            for (int y = 0; y < h; y++) {
                int off = y * w * bpp;
                for (int x = 0; x < w; x++) {
                    int i = off + x * bpp;
                    int r = data[i] & 0xff, g = data[i + 1] & 0xff, b = data[i + 2] & 0xff;
                    int alpha = rgba ? (data[i + 3] & 0xff) : 255;
                    row[x] = (alpha << 24) | (r << 16) | (g << 8) | b;
                }
                bi.setRGB(0, y, w, 1, row, 0, w);
            }
            return bi;
        } catch (Exception e) {
            return null;
        }
    }

    /** The pixels of a stored image, with {@code bgRgb} behind a sixel's `P2=0`. */
    public static BufferedImage imageOf(KittyImages.Image img, int bgRgb) {
        if (img == null) return null;
        if (img.format == KittyImages.FMT_SIXEL || img.format == KittyImages.FMT_SIXEL_ALPHA) {
            int[] under = img.format == KittyImages.FMT_SIXEL
                    ? new int[] {(bgRgb >> 16) & 0xff, (bgRgb >> 8) & 0xff, bgRgb & 0xff}
                    : null;
            Sixel.Raster r = Sixel.decode(img.data, under, new int[] {img.width, img.height});
            if (r == null) return null;
            return decode(r.rgba(), KittyImages.FMT_RGBA, r.width(), r.height());
        }
        return decode(img.data, img.format, img.width, img.height);
    }

    /** A fresh cropped copy, refusing any rectangle outside the source. */
    public static BufferedImage crop(BufferedImage src, int x, int y, int w, int h) {
        if (src == null || w <= 0 || h <= 0 || x < 0 || y < 0
                || (long) x + w > src.getWidth() || (long) y + h > src.getHeight()) {
            return null;
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] px = new int[w * h];
        src.getRGB(x, y, w, h, px, 0, w);
        out.setRGB(0, 0, w, h, px, 0, w);
        return out;
    }

    /** Encodes a picture as PNG, or null when the writer refuses. */
    public static byte[] encodePng(BufferedImage bi) {
        if (bi == null) return null;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(bi, "png", out)) return null;
            return out.toByteArray();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * The PNG to put on the clipboard: the whole picture when {@code rect} is
     * null (the exact arriving bytes for a PNG), or the visible source rectangle
     * cropped out of it. Null when the picture does not decode or the crop is
     * outside the image.
     */
    public static Encoded pngBytes(KittyImages.Image img, int[] rect, int bgRgb) {
        if (img == null) return null;
        if (rect == null && img.format == KittyImages.FMT_PNG) {
            if (decode(img.data, KittyImages.FMT_PNG, img.width, img.height) == null) return null;
            return new Encoded(img.width, img.height, img.data.clone());
        }
        BufferedImage bi = imageOf(img, bgRgb);
        if (bi == null) return null;
        if (rect != null) {
            if (rect.length < 4) return null;
            bi = crop(bi, rect[0], rect[1], rect[2], rect[3]);
            if (bi == null) return null;
        }
        byte[] png = encodePng(bi);
        if (png == null) return null;
        return new Encoded(bi.getWidth(), bi.getHeight(), png);
    }
}
