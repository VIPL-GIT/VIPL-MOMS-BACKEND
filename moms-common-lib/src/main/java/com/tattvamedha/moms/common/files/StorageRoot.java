package com.tattvamedha.moms.common.files;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/**
 * Where MOMS keeps uploaded files: always an absolute directory outside the source tree, the web roots and the
 * mobile assets, so code updates never touch them.
 *
 * <ul>
 *   <li>Windows: the uploads folder under MOMS in ProgramData (normally C:/ProgramData/MOMS/uploads);</li>
 *   <li>Linux and others: /var/lib/moms/uploads.</li>
 *   <li>Linux and others: {@code /var/lib/moms/uploads}.</li>
 * </ul>
 * Upload rules (sizes, types) are not configured here: they live in PostgreSQL and are edited in the portal.
 */
public final class StorageRoot {

    public static final String ENV = "MOMS_STORAGE_ROOT";
    public static final String WINDOWS_DEFAULT = "C:\\ProgramData\\MOMS\\uploads";
    public static final String LINUX_DEFAULT = "/var/lib/moms/uploads";

    private StorageRoot() {
    }

    /** The root for this machine. */
    public static Path resolve() {
        return resolve(System.getenv(), System.getProperty("os.name", ""), System.getProperty("user.dir", ""));
    }

    /**
     * Pure form for tests. Refuses a root inside the working directory (the project checkout when started from it),
     * so files can never end up in the source tree by accident.
     */
    public static Path resolve(Map<String, String> env, String osName, String workingDirectory) {
        String override = env.get(ENV);
        Path root;
        if (override != null && !override.isBlank()) {
            root = Path.of(override.trim());
            if (!root.isAbsolute()) {
                throw new IllegalStateException(ENV + " must be an absolute path.");
            }
        } else if (osName.toLowerCase(Locale.ROOT).startsWith("windows")) {
            String programData = env.get("ProgramData");
            root = programData == null || programData.isBlank()
                    ? Path.of(WINDOWS_DEFAULT) : Path.of(programData, "MOMS", "uploads");
        } else {
            root = Path.of(LINUX_DEFAULT);
        }
        root = root.toAbsolutePath().normalize();
        if (workingDirectory != null && !workingDirectory.isBlank()) {
            Path work = Path.of(workingDirectory).toAbsolutePath().normalize();
            if (root.startsWith(work) && !work.equals(work.getRoot())) {
                throw new IllegalStateException("The file storage directory must be outside the application folder.");
            }
        }
        return root;
    }
}
