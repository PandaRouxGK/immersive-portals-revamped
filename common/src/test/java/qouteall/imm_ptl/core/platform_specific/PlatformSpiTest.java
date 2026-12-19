package qouteall.imm_ptl.core.platform_specific;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import qouteall.dimlib.api.event.DimLibEvent;
import qouteall.imm_ptl.core.platform_specific.test_impl.PrivateLoaderApiFixture;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlatformSpiTest {

    @Test
    void dimLibEventRespectsPhaseOrdering() {
        DimLibEvent<Runnable> event = DimLibEvent.createArrayBacked(
            Runnable.class,
            listeners -> () -> {
                for (Runnable r : listeners) {
                    r.run();
                }
            }
        );

        Identifier early = Identifier.fromNamespaceAndPath("test", "early");
        Identifier late = Identifier.fromNamespaceAndPath("test", "late");
        event.addPhaseOrdering(early, DimLibEvent.DEFAULT_PHASE);
        event.addPhaseOrdering(DimLibEvent.DEFAULT_PHASE, late);

        List<String> order = new ArrayList<>();
        event.register(late, () -> order.add("late"));
        event.register(() -> order.add("default"));
        event.register(early, () -> order.add("early"));

        event.invoker().run();
        assertEquals(List.of("early", "default", "late"), order);
    }

    @Test
    void earlyPlatformCheckParsesAndComparesVersionsAcrossLoaders() {
        assertTrue(EarlyPlatformCheck.isVersionInRange("1.11.7+26.3-neoforge", ">=1.11.0 <1.13.0"));
        assertTrue(EarlyPlatformCheck.isVersionInRange("1.12.3+26.3-fabric", ">=1.11.0 <1.13.0"));
        assertFalse(EarlyPlatformCheck.isVersionInRange("1.13.0+26.3-neoforge", ">=1.11.0 <1.13.0"));
        assertFalse(EarlyPlatformCheck.isVersionInRange("${version}", ">=1.11.0 <1.13.0"));

        assertTrue(EarlyPlatformCheck.compareVersions("26.3.0", "26.3.0-beta.2") > 0);
        assertTrue(EarlyPlatformCheck.compareVersions("26.3.0-beta.2", "26.3.0-beta.1") > 0);
        assertEquals(0, EarlyPlatformCheck.compareVersions("1.11.7+26.3-fabric", "1.11.7+26.3-neoforge"));
        assertArrayEquals(new int[]{26, 3, 0}, EarlyPlatformCheck.parseMajorMinorPatch("26.3.0-beta.2"));
        assertNull(EarlyPlatformCheck.parseMajorMinorPatch("${version}"));

        assertEquals("immersive_portals", EarlyPlatformCheck.normalizeNeoForgeModId("iportal"));
        assertEquals("immersive_portals", EarlyPlatformCheck.normalizeNeoForgeModId("imm_ptl_core"));
        assertEquals("sodium", EarlyPlatformCheck.normalizeNeoForgeModId("sodium"));
    }

    @Test
    void earlyPlatformCheckReflectsThroughPublicInterfacesNotPackagePrivateImpls() throws Exception {
        Object fabricContainer = PrivateLoaderApiFixture.newPrivateFabricContainer("1.11.7+mc26.3");
        // Confirm the fixture actually triggers IllegalAccessException when invoked on concrete impl class
        assertThrows(
            IllegalAccessException.class,
            () -> fabricContainer.getClass().getMethod("getMetadata").invoke(fabricContainer)
        );
        String fabricVer = EarlyPlatformCheck.extractFabricFriendlyVersion(
            fabricContainer,
            PrivateLoaderApiFixture.FakeModContainer.class,
            PrivateLoaderApiFixture.FakeModMetadata.class,
            PrivateLoaderApiFixture.FakeVersion.class
        );
        assertEquals("1.11.7+mc26.3", fabricVer);
        assertTrue(EarlyPlatformCheck.isVersionInRange(fabricVer, ">=1.11.0 <1.13.0"));

        Object fmlFileInfo = PrivateLoaderApiFixture.newPrivateFmlModFileInfo("iris", "1.12.3+26.3-neoforge");
        assertThrows(
            IllegalAccessException.class,
            () -> fmlFileInfo.getClass().getMethod("getMods").invoke(fmlFileInfo)
        );
        String fmlVer = EarlyPlatformCheck.extractFmlModVersion(
            fmlFileInfo,
            "iris",
            PrivateLoaderApiFixture.FakeModFileInfo.class,
            PrivateLoaderApiFixture.FakeModInfo.class
        );
        assertEquals("1.12.3+26.3-neoforge", fmlVer);
        assertTrue(EarlyPlatformCheck.isVersionInRange(fmlVer, ">=1.11.0 <1.13.0"));
    }
}
