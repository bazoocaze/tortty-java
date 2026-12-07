package ui;

import java.util.HashMap;
import java.util.Map;

/**
 * The pictures that could not be decoded, so they are neither tried again on
 * every paint nor left as a hole with no explanation (`B99`, Rust `fe49699`).
 *
 * <p>An image the terminal accepted on the wire can still fail later, when the
 * layer that owns the screen turns its bytes into pixels: a PNG whose header
 * lies, a body the decoder cannot read, a picture past what this JVM takes. The
 * failure is invisible there — the grid shows the background where the picture
 * should be — and expensive: a paint decodes it again every frame, and the
 * animation timer does it sixty times a second.
 *
 * <p>The record is the <b>version</b> of the image, plus the first frame the
 * decoders could not build, and the version is the only thing that earns another
 * try: a resend brings a new one. Frame indices are deliberately not part of the
 * key. An animation moves its current frame several times a second, and keying on
 * it would retry — and say the same sentence again — on every step, which is the
 * cost this record exists to avoid; the frames are chained, so a broken one
 * poisons every frame built on it anyway.
 */
public final class Pictures {

    /** What is known to be bad: image id → the version, and the frame it broke at. */
    public record Bad(long version, int frame) {}

    private final Map<Integer, Bad> bad = new HashMap<>();

    /**
     * True when this version of the picture cannot show {@code frame}: it broke at
     * that frame or before it, so decoding again would only fail again.
     */
    public boolean lost(int id, long version, int frame) {
        Bad was = bad.get(id);
        return was != null && was.version() == version && was.frame() <= frame;
    }

    /**
     * Records that this version could not build {@code frame}, and answers whether
     * it is news: the same version failing again is the same picture failing again,
     * and saying it twice would only bury the first mention.
     */
    public boolean failed(int id, long version, int frame) {
        Bad was = bad.get(id);
        if (was != null && was.version() == version) return false;
        bad.put(id, new Bad(version, frame));
        return true;
    }

    /** Forgets every picture: the pixels were dropped, so nothing is on file. */
    public void forget() {
        bad.clear();
    }

    /** How many pictures are on file: for the checks, and to see the record is bounded. */
    public int size() {
        return bad.size();
    }
}
