package qouteall.imm_ptl.core;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression test for Forge/NeoForge early classloading NPEs:
 * guarantees no class captures {@code Minecraft.getInstance()} in {@code <clinit>}
 * or stores {@link net.minecraft.client.Minecraft} in a static field, because mod
 * lifecycle hooks and mixin preparation can initialize classes before {@code Minecraft}
 * has assigned its singleton instance.
 */
class NoEagerMinecraftInitTest {

    private static final String MINECRAFT_OWNER = "net/minecraft/client/Minecraft";
    private static final String MINECRAFT_DESC = "Lnet/minecraft/client/Minecraft;";

    private static final Pattern STATIC_FIELD_MC_INIT = Pattern.compile(
        "\\bstatic\\b[^;\\n]*=[^;\\n]*Minecraft\\.getInstance\\s*\\("
    );

    @Test
    void noCommonClassCallsMinecraftGetInstanceInClinitOrStoresStaticMinecraftField()
        throws IOException, URISyntaxException {
        URL location = IPGlobal.class.getProtectionDomain().getCodeSource().getLocation();
        assertNotNull(location, "Could not resolve common classes code source");
        Path codeSource = Path.of(location.toURI());

        List<String> violations = new ArrayList<>();
        int scannedClasses = 0;

        if (Files.isDirectory(codeSource)) {
            try (Stream<Path> walk = Files.walk(codeSource)) {
                List<Path> classFiles = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".class"))
                    .toList();
                for (Path classFile : classFiles) {
                    try (InputStream is = Files.newInputStream(classFile)) {
                        scannedClasses += inspectClassBytes(is, violations);
                    }
                }
            }
        }
        else {
            try (JarFile jar = new JarFile(codeSource.toFile())) {
                var entries = jar.entries();
                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    if (!entry.isDirectory() && entry.getName().endsWith(".class")) {
                        try (InputStream is = jar.getInputStream(entry)) {
                            scannedClasses += inspectClassBytes(is, violations);
                        }
                    }
                }
            }
        }

        assertTrue(
            scannedClasses >= 100,
            "Expected to scan at least 100 compiled classes in common, got " + scannedClasses
        );
        assertTrue(
            violations.isEmpty(),
            "Found eager static Minecraft.getInstance() captures:\n" + String.join("\n", violations)
        );
    }

    @Test
    void noModuleMainSourceHasStaticFieldCallingMinecraftGetInstance() throws IOException {
        Path repoRoot = findRepoRoot();
        assertNotNull(repoRoot, "Could not locate repository root containing settings.gradle");

        List<String> modules = List.of(
            "common",
            "fabric",
            "neoforge",
            "forge",
            "dimlib-common",
            "dimlib-fabric",
            "dimlib-neoforge",
            "dimlib-forge"
        );

        List<String> violations = new ArrayList<>();
        int scannedFiles = 0;

        for (String module : modules) {
            Path srcDir = repoRoot.resolve(module).resolve("src").resolve("main").resolve("java");
            if (!Files.isDirectory(srcDir)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(srcDir)) {
                List<Path> javaFiles = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java"))
                    .toList();
                for (Path javaFile : javaFiles) {
                    scannedFiles++;
                    String content = Files.readString(javaFile, StandardCharsets.UTF_8);
                    if (!content.contains("Minecraft.getInstance")) {
                        continue;
                    }
                    String[] lines = content.split("\\R");
                    for (int i = 0; i < lines.length; i++) {
                        String trimmed = lines[i].trim();
                        if (trimmed.startsWith("//") || trimmed.startsWith("*")) {
                            continue;
                        }
                        if (STATIC_FIELD_MC_INIT.matcher(trimmed).find()) {
                            violations.add(repoRoot.relativize(javaFile) + ":" + (i + 1) + ": " + trimmed);
                        }
                    }
                }
            }
        }

        assertTrue(
            scannedFiles >= 100,
            "Expected to scan at least 100 Java source files across modules, got " + scannedFiles
        );
        assertTrue(
            violations.isEmpty(),
            "Found eager static field initializers calling Minecraft.getInstance():\n"
                + String.join("\n", violations)
        );
    }

    private static int inspectClassBytes(InputStream is, List<String> violations) throws IOException {
        ClassNode cn = new ClassNode();
        new ClassReader(is).accept(cn, 0);
        if (!cn.name.startsWith("qouteall/")) {
            return 0;
        }

        for (FieldNode f : cn.fields) {
            if ((f.access & Opcodes.ACC_STATIC) != 0 && MINECRAFT_DESC.equals(f.desc)) {
                violations.add("[STATIC_FIELD] " + cn.name + "." + f.name + ":" + f.desc);
            }
        }

        for (MethodNode m : cn.methods) {
            if (!"<clinit>".equals(m.name)) {
                continue;
            }
            for (AbstractInsnNode insn : m.instructions) {
                if (insn instanceof MethodInsnNode mi
                    && MINECRAFT_OWNER.equals(mi.owner)
                    && "getInstance".equals(mi.name)) {
                    violations.add("[CLINIT] " + cn.name + ".<clinit> invokes Minecraft.getInstance()");
                }
            }
        }
        return 1;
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
