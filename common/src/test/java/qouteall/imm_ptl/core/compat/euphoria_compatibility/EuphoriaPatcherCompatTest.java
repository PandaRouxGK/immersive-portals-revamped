package qouteall.imm_ptl.core.compat.euphoria_compatibility;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import qouteall.imm_ptl.core.compat.euphoria_compatibility.EuphoriaPatcherCompat.DimensionDefineUsage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EuphoriaPatcherCompatTest {
    @ParameterizedTest
    @CsvSource({
        "false, false, false, false",
        "true,  false, false, true",
        "false, true,  false, true",
        "false, false, true,  true",
        "true,  true,  false, true",
        "true,  false, true,  true",
        "false, true,  true,  true",
        "true,  true,  true,  true"
    })
    void suppressesDimensionRefreshOnlyDuringTemporaryPortalOrWorldSwitches(
        boolean renderingViews,
        boolean portalRendering,
        boolean worldSwitched,
        boolean expectedSuppressed
    ) {
        assertEquals(
            expectedSuppressed,
            EuphoriaPatcherCompat.shouldSuppressDimensionRefresh(renderingViews, portalRendering, worldSwitched)
        );
    }

    @Test
    void genuineDimensionChangeOnMainRenderIsNotSuppressed() {
        assertFalse(EuphoriaPatcherCompat.shouldSuppressDimensionRefresh(false, false, false));
    }

    @Test
    void runsPrePortalDimensionSyncOnlyWhenNotSuppressed() {
        int[] calls = {0};
        assertFalse(EuphoriaPatcherCompat.runDimensionSyncIfAllowed(true, false, false, () -> calls[0]++));
        assertFalse(EuphoriaPatcherCompat.runDimensionSyncIfAllowed(false, true, false, () -> calls[0]++));
        assertFalse(EuphoriaPatcherCompat.runDimensionSyncIfAllowed(false, false, true, () -> calls[0]++));
        assertEquals(0, calls[0]);

        assertTrue(EuphoriaPatcherCompat.runDimensionSyncIfAllowed(false, false, false, () -> calls[0]++));
        assertEquals(1, calls[0]);
    }

    @Test
    void skipsSwapWhenDimensionDefinesEvaluateIdenticallyForComplementaryEuphoria() {
        DimensionDefineUsage complementary = new DimensionDefineUsage(
            Set.of(
                "END",
                "AD_ASTRA_MARS",
                "STELLARIS_MARS",
                "AD_ASTRA_MOON",
                "STELLARIS_MOON",
                "TWILIGHTFOREST_TWILIGHT_FOREST",
                "AETHER_THE_AETHER"
            ),
            false
        );

        // Overworld <-> Nether have identical defines -> skip swap
        assertTrue(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "nether", complementary));
        assertTrue(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("nether", "overworld", complementary));
        assertTrue(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "overworld", complementary));

        // End differs from both Overworld and Nether -> must NOT skip swap
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "end", complementary));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("end", "overworld", complementary));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("nether", "end", complementary));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("end", "nether", complementary));

        // Modded dimensions referenced in the pack must NOT skip swap
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "ad_astra_mars", complementary));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("ad_astra_mars", "nether", complementary));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "aether_the_aether", complementary));

        // Null / blank inputs never skip
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines(null, "nether", complementary));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", null, complementary));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("", "nether", complementary));
    }

    @Test
    void doesNotSkipOverworldNetherWhenCustomPackChecksNetherOrInProperties() {
        DimensionDefineUsage netherAware = new DimensionDefineUsage(Set.of("NETHER", "END"), false);
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "nether", netherAware));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("nether", "overworld", netherAware));

        // Pack that checks EUPHORIA_PATCHES_DIMENSION_IN_PROPERTIES: vanilla overworld <-> nether are both in mappings,
        // but unmapped modded dimensions must still trigger a swap.
        DimensionDefineUsage inPropertiesAware = new DimensionDefineUsage(Set.of("END"), true);
        assertTrue(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "nether", inPropertiesAware));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "mod_custom_dim", inPropertiesAware));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "end", inPropertiesAware));

        // Null usage fallback: conservatively skips ONLY Overworld <-> Nether
        assertTrue(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "nether", null));
        assertTrue(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("nether", "overworld", null));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "end", null));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "mod_custom_dim", null));
    }

    @Test
    void scansDirectoryAndZipShaderpacksForEuphoriaDimensionDefines(@TempDir Path tempDir) throws IOException {
        // Directory shaderpack
        Path dirPack = tempDir.resolve("TestPackDir");
        Path shadersDir = dirPack.resolve("shaders");
        Files.createDirectories(shadersDir.resolve("lib"));
        Files.writeString(
            shadersDir.resolve("shaders.properties"),
            "#if defined EUPHORIA_PATCHES_MOD_INSTALLED && !defined CURRENT_EUPHORIA_PATCHES_DIMENSION_END\n",
            StandardCharsets.UTF_8
        );
        Files.writeString(
            shadersDir.resolve("lib").resolve("modded.glsl"),
            "#ifdef CURRENT_EUPHORIA_PATCHES_DIMENSION_AETHER_THE_AETHER\n#endif\n",
            StandardCharsets.UTF_8
        );

        DimensionDefineUsage dirUsage = EuphoriaPatcherCompat.scanShaderpackDimensionDefines(dirPack);
        assertNotNull(dirUsage);
        assertEquals(Set.of("END", "AETHER_THE_AETHER"), dirUsage.referencedDimensionTokens);
        assertFalse(dirUsage.usesDimensionInProperties);
        assertTrue(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "nether", dirUsage));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "end", dirUsage));
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "aether_the_aether", dirUsage));

        // Zip shaderpack (also referencing EUPHORIA_PATCHES_DIMENSION_IN_PROPERTIES)
        Path zipPack = tempDir.resolve("TestPackZip.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPack))) {
            zos.putNextEntry(new ZipEntry("shaders/shaders.properties"));
            zos.write("#ifdef EUPHORIA_PATCHES_DIMENSION_IN_PROPERTIES\n#endif\n".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("shaders/program/sky.fsh"));
            zos.write("#ifdef CURRENT_EUPHORIA_PATCHES_DIMENSION_END\n#endif\n".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        DimensionDefineUsage zipUsage = EuphoriaPatcherCompat.scanShaderpackDimensionDefines(zipPack);
        assertNotNull(zipUsage);
        assertEquals(Set.of("END"), zipUsage.referencedDimensionTokens);
        assertTrue(zipUsage.usesDimensionInProperties);
    }

    @Test
    void scansNonUtf8FilesAndIncShaderIncludesWithoutSkipping(@TempDir Path tempDir) throws IOException {
        Path pack = tempDir.resolve("Latin1Pack");
        Path shadersDir = pack.resolve("shaders");
        Files.createDirectories(shadersDir.resolve("lib"));

        // Include invalid UTF-8 bytes (e.g. Latin-1 copyright/umlaut bytes 0xA9, 0xFC) in the same file as a define
        byte[] latin1WithDefine = "// \u00A9 \u00FC comment\n#ifdef CURRENT_EUPHORIA_PATCHES_DIMENSION_NETHER\n#endif\n"
            .getBytes(StandardCharsets.ISO_8859_1);
        Files.write(shadersDir.resolve("lib").resolve("custom.inc"), latin1WithDefine);

        DimensionDefineUsage usage = EuphoriaPatcherCompat.scanShaderpackDimensionDefines(pack);
        assertNotNull(usage);
        assertEquals(Set.of("NETHER"), usage.referencedDimensionTokens);
        assertFalse(EuphoriaPatcherCompat.haveEquivalentDimensionDefines("overworld", "nether", usage));
    }
}
