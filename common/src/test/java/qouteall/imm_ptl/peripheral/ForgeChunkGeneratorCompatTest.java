package qouteall.imm_ptl.peripheral;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression test for Forge {@code ChunkGenerator.featuresPerStep} compatibility
 * ({@code ClearableLazy} vs vanilla {@code Supplier}) and Mixin {@code minVersion} declarations.
 */
class ForgeChunkGeneratorCompatTest {

    private static final Pattern MIN_VERSION_PATTERN = Pattern.compile("\"minVersion\"\\s*:\\s*\"0\\.8\"");

    @Test
    void peripheralMixinConfigHasNoChunkGeneratorSupplierAccessor() throws IOException {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("imm_ptl_peripheral.mixins.json")) {
            assertNotNull(is, "imm_ptl_peripheral.mixins.json must exist on classpath");
            String json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            assertFalse(
                json.contains("IEChunkGenerator_AlternateDim"),
                "imm_ptl_peripheral.mixins.json must not register IEChunkGenerator_AlternateDim "
                    + "(Forge patches ChunkGenerator.featuresPerStep from Supplier to ClearableLazy)"
            );
            assertTrue(
                MIN_VERSION_PATTERN.matcher(json).find(),
                "imm_ptl_peripheral.mixins.json must declare \"minVersion\": \"0.8\""
            );
        }

        assertNull(
            getClass().getClassLoader().getResource(
                "qouteall/imm_ptl/peripheral/mixin/common/alternate_dimension/IEChunkGenerator_AlternateDim.class"
            ),
            "IEChunkGenerator_AlternateDim mixin class must not exist"
        );
    }

    @Test
    void normalSkylandGeneratorDoesNotOverwriteFeaturesPerStep() throws IOException {
        String path = "qouteall/imm_ptl/peripheral/alternate_dimension/NormalSkylandGenerator.class";
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(path)) {
            assertNotNull(is, "Missing compiled class: " + path);
            ClassNode cn = new ClassNode();
            new ClassReader(is).accept(cn, 0);
            for (MethodNode m : cn.methods) {
                for (AbstractInsnNode insn : m.instructions) {
                    if (insn instanceof MethodInsnNode mi) {
                        assertFalse(
                            mi.owner.endsWith("IEChunkGenerator_AlternateDim")
                                || "ip_setFeaturesPerStep".equals(mi.name),
                            "NormalSkylandGenerator must rely on ChunkGenerator.<init> instead of "
                                + mi.owner + "." + mi.name
                        );
                    }
                    else if (insn instanceof FieldInsnNode fi) {
                        assertFalse(
                            "featuresPerStep".equals(fi.name),
                            "NormalSkylandGenerator must not directly access ChunkGenerator.featuresPerStep"
                        );
                    }
                    else if (insn instanceof TypeInsnNode ti) {
                        assertFalse(
                            ti.desc.endsWith("IEChunkGenerator_AlternateDim"),
                            "NormalSkylandGenerator must not cast to IEChunkGenerator_AlternateDim"
                        );
                    }
                }
            }
        }
    }

    @Test
    void allMixinConfigsDeclareMinVersion08() throws IOException {
        Path repoRoot = findRepoRoot();
        assertNotNull(repoRoot, "Could not locate repository root containing settings.gradle");

        List<Path> expectedConfigs = List.of(
            repoRoot.resolve("common/src/main/resources/imm_ptl.mixins.json"),
            repoRoot.resolve("common/src/main/resources/imm_ptl_compat.mixins.json"),
            repoRoot.resolve("common/src/main/resources/imm_ptl_peripheral.mixins.json"),
            repoRoot.resolve("common/src/main/resources/q_misc_util.mixins.json"),
            repoRoot.resolve("dimlib-common/src/main/resources/dimlib.mixins.json"),
            repoRoot.resolve("fabric/src/main/resources/imm_ptl_fabric.mixins.json")
        );

        List<String> missingMinVersion = new ArrayList<>();
        for (Path config : expectedConfigs) {
            assertTrue(Files.isRegularFile(config), "Expected mixin config missing: " + config);
            String json = Files.readString(config, StandardCharsets.UTF_8);
            if (!MIN_VERSION_PATTERN.matcher(json).find()) {
                missingMinVersion.add(repoRoot.relativize(config).toString());
            }
        }

        assertTrue(
            missingMinVersion.isEmpty(),
            "Mixin JSON configs missing \"minVersion\": \"0.8\": " + missingMinVersion
        );
    }

    private static Path findRepoRoot() {
        Path cur = Path.of("").toAbsolutePath();
        while (cur != null) {
            if (Files.isRegularFile(cur.resolve("settings.gradle"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        return null;
    }
}
