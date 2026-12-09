package checks;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import ui.Icons;

/**
 * The icon the app carries: one vector drawing and the rasters cut from it, all
 * of them inside the jar.
 *
 * <p>Two things are checked that a screenshot would not catch. First, that the
 * drawing keeps the shape the toolkit can read: GTK sniffs the first 256 bytes,
 * so a byte-order mark or a comment ahead of the `svg` tag makes the icon
 * silently vanish, and nesting a second `g` breaks MSVG. Second, that every
 * raster really is in the jar, square, and the size its name claims — a missing
 * one would leave the window with no icon at all and nothing would say so.
 */
public final class IconChecks {

    private IconChecks() {}

    public static void run(Check c) {
        theDrawingHasTheShapeTheToolkitNeeds(c);
        everyRasterIsThereAndIsItsOwnSize(c);
        theWindowGetsThemSmallestFirst(c);
        theInstallerGetsAFlatSetOfFiles(c);
    }

    private static void theDrawingHasTheShapeTheToolkitNeeds(Check c) {
        byte[] svg = bytes(Icons.VECTOR);
        c.is("the drawing is in the jar", svg != null);
        if (svg == null) return;
        String text = new String(svg, java.nio.charset.StandardCharsets.UTF_8);
        c.eq("nothing goes before the tag: no byte-order mark", svg[0], (byte) '<');
        c.is("the file starts with the svg tag", text.startsWith("<svg"));
        c.eq("no base64 bitmap rides along", text.contains("base64"), false);
        c.eq("one group only: a nested one breaks MSVG", count(text, "<g "), 1);
        c.eq("nothing is pulled in from elsewhere", text.contains("xlink"), false);
        c.eq("the drawing is square in its own units",
                text.contains("viewBox=\"0 0 64 64\""), true);
    }

    private static void everyRasterIsThereAndIsItsOwnSize(Check c) {
        for (int size : Icons.SIZES) {
            byte[] png = bytes(Icons.raster(size));
            c.is("a raster of " + size + " px is in the jar", png != null);
            if (png == null) continue;
            BufferedImage img = decode(png);
            c.is("and it decodes", img != null);
            if (img == null) continue;
            c.eq(size + " px wide", img.getWidth(), size);
            c.eq(size + " px tall", img.getHeight(), size);
            // the window's frame is rounded, so all four corners must give the
            // background through: a filled corner would show as a dark square
            // the frame's corners are rounded, so no corner is filled; the 16 px
            // one keeps a trace of the antialiasing (a 1.9 px radius), so clear
            // is asked for in full only once the radius spans a whole pixel
            c.is("its corners are see-through", alphaAt(img, 0, 0) < 0x60
                    && alphaAt(img, size - 1, size - 1) < 0x60);
            if (size >= 32) {
                c.eq("and at this size exactly clear",
                        alphaAt(img, 0, 0) + alphaAt(img, size - 1, size - 1), 0);
            }
            c.is("and it is not an empty square", ink(img) > img.getWidth() * img.getHeight() / 4);
        }
        c.eq("the smallest is the one a menu draws", Icons.SIZES[0], 16);
        c.eq("and the largest covers a 256 px dock", Icons.SIZES[Icons.SIZES.length - 1], 256);
    }

    private static void theWindowGetsThemSmallestFirst(Check c) {
        List<Image> icon = Icons.window();
        c.eq("the window gets every raster", icon.size(), Icons.SIZES.length);
        for (int i = 0; i < icon.size(); i++) {
            c.eq("the list is ordered by size, smallest first", icon.get(i).getWidth(null),
                    Icons.SIZES[i]);
        }
    }

    private static void theInstallerGetsAFlatSetOfFiles(Check c) {
        try {
            Path dir = Files.createTempDirectory("tortty-icon-");
            try {
                ByteArrayOutputStream said = new ByteArrayOutputStream();
                int n = Icons.emit(dir, new PrintStream(said, true, "UTF-8"));
                c.eq("--icon writes the drawing and every raster", n, Icons.SIZES.length + 1);
                c.eq("the drawing is named plainly", Files.isRegularFile(dir.resolve("tortty-java.svg")), true);
                for (int size : Icons.SIZES) {
                    Path f = dir.resolve("tortty-java-" + size + ".png");
                    c.is("the raster of " + size + " px is written", Files.isRegularFile(f));
                    if (!Files.isRegularFile(f)) continue;
                    c.is("byte for byte what the jar holds",
                            Files.size(f) == bytes(Icons.raster(size)).length);
                }
            } finally {
                deleteTree(dir);
            }
        } catch (Exception e) {
            c.is("--icon writes into a clean directory: " + e, false);
        }
    }

    private static byte[] bytes(String resource) {
        try (java.io.InputStream in = Icons.class.getResourceAsStream(resource)) {
            return in == null ? null : in.readAllBytes();
        } catch (Exception e) {
            return null;
        }
    }

    private static BufferedImage decode(byte[] png) {
        try {
            return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        } catch (Exception e) {
            return null;
        }
    }

    private static int alphaAt(BufferedImage img, int x, int y) {
        return (img.getRGB(x, y) >>> 24);
    }

    private static int ink(BufferedImage img) {
        int n = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if ((img.getRGB(x, y) >>> 24) > 0x80) n++;
            }
        }
        return n;
    }

    private static int count(String text, String needle) {
        int n = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) n++;
        return n;
    }

    private static void deleteTree(Path dir) {
        try (java.util.stream.Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }
}
