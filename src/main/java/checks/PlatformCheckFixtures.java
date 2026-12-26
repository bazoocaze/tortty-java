package checks;

import java.nio.file.Path;

/**
 * Test fixtures that name the system on purpose — the one file the platform
 * gate excludes. The checks build the paths they exercise from here instead of
 * scattering literals through the suite, and nothing outside {@code checks} may
 * use this class.
 */
final class PlatformCheckFixtures {

    private PlatformCheckFixtures() {}

    static final String TEMP = "/tmp";
    static final String SHM_DIR = "/dev/shm";

    /** The environment variable that names the shell to a child on this system. */
    static String shellKey() { return "SHELL"; }

    static String temp(String name) { return TEMP + "/" + name; }

    /** The shm object a {@code t=s} name points at on this system. */
    static Path shm(String name) {
        String n = name.startsWith("/") ? name.substring(1) : name;
        return Path.of(SHM_DIR, n);
    }
}
