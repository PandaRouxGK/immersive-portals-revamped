/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port: maps the running OS and CPU architecture to the ipa_rapier library shipped in the jar.
 */
package qouteall.imm_ptl.core.compat.sable_physics;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Chooses the ipa_rapier native library file name for a platform. */
public final class IPPhysicsNative {
    public static final String LIB_NAME = "ipa_rapier";

    private IPPhysicsNative() {
    }

    /**
     * @param osName value of the {@code os.name} system property
     * @param osArch value of the {@code os.arch} system property
     * @return the library's file name for that platform, or null when we build none for it
     */
    @Nullable
    public static String fileNameFor(@Nullable String osName, @Nullable String osArch) {
        if (osName == null || osArch == null) {
            return null;
        }
        final String arch;
        if (osArch.equals("arm") || osArch.startsWith("aarch64")) {
            arch = "aarch64";
        } else if (osArch.equals("amd64") || osArch.equals("x86_64")) {
            arch = "x86_64";
        } else {
            return null;
        }

        final String lowerOs = osName.toLowerCase(Locale.ROOT);
        // Check macOS/Darwin before Windows: "darwin" contains "win".
        if (lowerOs.contains("mac") || lowerOs.contains("darwin")) {
            return LIB_NAME + "_" + arch + "_macos.dylib";
        }
        if (lowerOs.contains("win")) {
            return LIB_NAME + "_" + arch + "_windows.dll";
        }
        if (lowerOs.contains("linux")) {
            return LIB_NAME + "_" + arch + "_linux.so";
        }
        return null;
    }
}
