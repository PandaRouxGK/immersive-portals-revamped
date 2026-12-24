/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 */
package qouteall.imm_ptl.core.compat.sable_physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IPPhysicsNativeTest {
    @Test
    void selectsWindowsDll() {
        assertEquals("ipa_rapier_x86_64_windows.dll", IPPhysicsNative.fileNameFor("Windows 11", "amd64"));
        assertEquals("ipa_rapier_aarch64_windows.dll", IPPhysicsNative.fileNameFor("Windows 11", "aarch64"));
    }

    @Test
    void selectsLinuxSo() {
        assertEquals("ipa_rapier_x86_64_linux.so", IPPhysicsNative.fileNameFor("Linux", "amd64"));
        assertEquals("ipa_rapier_x86_64_linux.so", IPPhysicsNative.fileNameFor("Linux", "x86_64"));
        assertEquals("ipa_rapier_aarch64_linux.so", IPPhysicsNative.fileNameFor("Linux", "aarch64"));
    }

    @Test
    void selectsMacosDylib() {
        assertEquals("ipa_rapier_x86_64_macos.dylib", IPPhysicsNative.fileNameFor("Mac OS X", "x86_64"));
        assertEquals("ipa_rapier_aarch64_macos.dylib", IPPhysicsNative.fileNameFor("Darwin", "arm"));
    }

    @Test
    void rejectsUnknownPlatforms() {
        assertNull(IPPhysicsNative.fileNameFor("FreeBSD", "amd64"));
        assertNull(IPPhysicsNative.fileNameFor("Linux", "riscv64"));
        assertNull(IPPhysicsNative.fileNameFor(null, "amd64"));
        assertNull(IPPhysicsNative.fileNameFor("Windows 11", null));
    }
}
