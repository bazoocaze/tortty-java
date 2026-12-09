package ui;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * The icon the app carries: one vector drawing and the rasters cut from it.
 *
 * <p>There is one copy, in the jar — `/icon/tortty-java.svg` plus a PNG per size
 * — so the installers lay the desktop's copy out of the app itself (`--icon
 * DIR`) instead of keeping a second home for it. The window's icon is the PNG
 * set: AWT has no SVG reader.
 *
 * <p>The drawing is a window with a coffee cup in it: caffè, Java. It is vector
 * on purpose — GTK renders an SVG icon at whatever size the panel asks for, and
 * a scaled bitmap would not survive a 256 px dock next to a 16 px menu.
 */
public final class Icons {

    private Icons() {}

    /** The sizes bundled, smallest first. `setIconImages` wants them in that order. */
    public static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256};

    /** The drawing itself, for the icon theme's `scalable` directory. */
    public static final String VECTOR = "/icon/tortty-java.svg";

    /** Where the raster of {@code size} pixels lives in the jar. */
    public static String raster(int size) {
        return "/icon/tortty-java-" + size + ".png";
    }

    /**
     * The window's icon: every raster that is really in the jar, smallest first.
     *
     * <p>An absent picture is not an error — a jar stripped of its resources
     * should open without an icon, not refuse to open.
     */
    public static List<Image> window() {
        List<Image> out = new ArrayList<>();
        for (int size : SIZES) {
            byte[] png = bytes(raster(size));
            if (png == null) continue;
            try {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
                if (img != null) out.add(img);
            } catch (IOException ignored) {
            }
        }
        return out;
    }

    /**
     * Write the flat icon set — the drawing and its rasters — into {@code dir},
     * naming each file as it is called in the jar. The caller decides the layout:
     * the icon theme wants `tortty-java.svg` under `scalable/apps` and each PNG
     * renamed to `tortty-java.png` inside `NNxNN/apps`.
     *
     * @return how many files were written
     */
    public static int emit(Path dir, PrintStream out) throws IOException {
        Files.createDirectories(dir);
        int n = 0;
        String name = Path.of(VECTOR).getFileName().toString();
        byte[] svg = bytes(VECTOR);
        if (svg == null) throw new IOException("the jar has no " + VECTOR);
        Files.write(dir.resolve(name), svg);
        out.println(dir.resolve(name));
        n++;
        for (int size : SIZES) {
            byte[] png = bytes(raster(size));
            if (png == null) continue;
            Path file = dir.resolve(Path.of(raster(size)).getFileName().toString());
            Files.write(file, png);
            out.println(file);
            n++;
        }
        return n;
    }

    private static byte[] bytes(String resource) {
        try (InputStream in = Icons.class.getResourceAsStream(resource)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }
}
