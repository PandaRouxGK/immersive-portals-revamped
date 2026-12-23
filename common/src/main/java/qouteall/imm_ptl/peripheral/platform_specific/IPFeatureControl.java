package qouteall.imm_ptl.peripheral.platform_specific;

import qouteall.imm_ptl.core.platform_specific.IPPlatform;

public class IPFeatureControl {
    public static boolean isProvidedByJarInJar() {
        return IPPlatform.get().isProvidedByJarInJar();
    }

    public static boolean enableVanillaBehaviorChangingByDefault() {
        return !isProvidedByJarInJar();
    }
}
