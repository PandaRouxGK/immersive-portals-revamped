package qouteall.imm_ptl.core.compat.euphoria_compatibility;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.portalview.PortalViewRenderer;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Runtime helpers for Euphoria Patcher compatibility.
 * Uses zero compile-time Euphoria Patcher types so Immersive Portals builds and runs cleanly without it.
 * <p>
 * Euphoria Patcher swaps Iris' active {@code ShaderPack} and calls {@code PipelineManager.destroyPipeline()}
 * whenever it observes {@code Minecraft.level} changing dimension in {@code PipelineManager.preparePipeline()}.
 * This compat layer prevents two avoidable costs:
 * <ol>
 *   <li>Suppresses Euphoria Patcher's dimension refresh during temporary {@link ClientWorldLoader#withSwitchedWorld}
 *       switches (portal view rendering, remote world ticking, packet redirection) so they never cause a per-frame
 *       Iris/Sodium/Voxy destroy-and-rebuild ping-pong loop.</li>
 *   <li>Skips {@code DimensionShaderRefresh.applySwap} on real dimension transitions where Euphoria's dimension
 *       preprocessor defines ({@code CURRENT_EUPHORIA_PATCHES_DIMENSION_*} and
 *       {@code EUPHORIA_PATCHES_DIMENSION_IN_PROPERTIES}) evaluate identically in the active shaderpack (e.g.
 *       Overworld &#x2194; Nether in Complementary + Euphoria Patches, where only {@code END} and specific modded
 *       dimensions differ), letting Iris reuse its cached {@code pipelinesPerDimension} and portal-view camera
 *       pipelines with 0 ms shader switching.</li>
 * </ol>
 */
public final class EuphoriaPatcherCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("ImmPtlEuphoriaCompat");

    private static final Pattern DIMENSION_DEFINE_PATTERN =
        Pattern.compile("\\bCURRENT_EUPHORIA_PATCHES_DIMENSION_([A-Z0-9_]+)\\b");
    private static final String DIMENSION_IN_PROPERTIES_DEFINE =
        "EUPHORIA_PATCHES_DIMENSION_IN_PROPERTIES";

    private static boolean refreshMembersResolved = false;
    private static @Nullable MethodHandle beforePreparePipelineHandle = null;
    private static @Nullable Field lastHandledDimField = null;
    private static @Nullable WeakReference<Object> lastSyncedMainLevelRef = null;

    private static boolean shaderPackPathMethodResolved = false;
    private static @Nullable Method getCurrentShaderpackPathMethod = null;

    private static @Nullable Path cachedScanPath = null;
    private static long cachedScanStamp = Long.MIN_VALUE;
    private static @Nullable DimensionDefineUsage cachedScanUsage = null;

    private EuphoriaPatcherCompat() {}

    static final class DimensionDefineUsage {
        final Set<String> referencedDimensionTokens;
        final boolean usesDimensionInProperties;

        DimensionDefineUsage(Set<String> referencedDimensionTokens, boolean usesDimensionInProperties) {
            this.referencedDimensionTokens = Collections.unmodifiableSet(new HashSet<>(referencedDimensionTokens));
            this.usesDimensionInProperties = usesDimensionInProperties;
        }
    }

    public static boolean shouldSuppressDimensionRefresh() {
        return shouldSuppressDimensionRefresh(
            PortalViewRenderer.isRenderingViews(),
            PortalRendering.isRendering(),
            ClientWorldLoader.getIsWorldSwitched()
        );
    }

    static boolean shouldSuppressDimensionRefresh(
        boolean renderingViews,
        boolean portalRendering,
        boolean worldSwitched
    ) {
        return renderingViews || portalRendering || worldSwitched;
    }

    /**
     * Returns {@code true} when Euphoria Patcher's {@code DimensionShaderRefresh.applySwap(targetDimension, ...)}
     * can safely be skipped because the active shaderpack evaluates all Euphoria dimension defines identically
     * for {@code lastHandledDim} and {@code targetDimension}.
     */
    public static boolean shouldSkipEquivalentDimensionSwap(@Nullable String targetDimension) {
        if (targetDimension == null) {
            return false;
        }
        String lastHandledDim = readLastHandledDim();
        if (lastHandledDim == null) {
            return false;
        }
        DimensionDefineUsage usage = getActivePackDimensionDefineUsage();
        return haveEquivalentDimensionDefines(lastHandledDim, targetDimension, usage);
    }

    /**
     * Pure decision helper for whether transitioning from {@code fromDimension} to {@code toDimension}
     * changes any Euphoria dimension preprocessor define actually referenced by the active shaderpack.
     */
    static boolean haveEquivalentDimensionDefines(
        @Nullable String fromDimension,
        @Nullable String toDimension,
        @Nullable DimensionDefineUsage usage
    ) {
        if (fromDimension == null || toDimension == null) {
            return false;
        }
        String from = normalizeDimensionToken(fromDimension);
        String to = normalizeDimensionToken(toDimension);
        if (from.isEmpty() || to.isEmpty()) {
            return false;
        }
        if (from.equals(to)) {
            return true;
        }
        if (usage == null) {
            // Conservative fallback when the shaderpack cannot be inspected: only treat Overworld <-> Nether
            // as equivalent (End and modded dimensions still swap).
            return isOverworldOrNether(from) && isOverworldOrNether(to);
        }

        String fromEffective = usage.referencedDimensionTokens.contains(from) ? from : "";
        String toEffective = usage.referencedDimensionTokens.contains(to) ? to : "";
        if (!fromEffective.equals(toEffective)) {
            return false;
        }

        if (usage.usesDimensionInProperties) {
            // Vanilla dimension categories ("overworld", "nether", "end") are always in mappings;
            // for non-vanilla dimensions we conservatively avoid skipping when the pack checks this macro.
            return isVanillaDimensionCategory(from) && isVanillaDimensionCategory(to);
        }

        return true;
    }

    private static String normalizeDimensionToken(String dim) {
        return dim.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean isOverworldOrNether(String upperDim) {
        return "OVERWORLD".equals(upperDim) || "NETHER".equals(upperDim);
    }

    private static boolean isVanillaDimensionCategory(String upperDim) {
        return "OVERWORLD".equals(upperDim) || "NETHER".equals(upperDim) || "END".equals(upperDim);
    }

    /**
     * Scans a shaderpack root (directory or {@code .zip}) under {@code shaders/} for all referenced
     * {@code CURRENT_EUPHORIA_PATCHES_DIMENSION_*} defines and {@code EUPHORIA_PATCHES_DIMENSION_IN_PROPERTIES}.
     */
    static @Nullable DimensionDefineUsage scanShaderpackDimensionDefines(@Nullable Path packPath) {
        if (packPath == null || !Files.exists(packPath)) {
            return null;
        }
        Set<String> tokens = new HashSet<>();
        boolean[] usesInProperties = {false};

        try {
            if (Files.isDirectory(packPath)) {
                Path shadersDir = packPath.resolve("shaders");
                Path rootToScan = Files.isDirectory(shadersDir) ? shadersDir : packPath;
                try (Stream<Path> walk = Files.walk(rootToScan)) {
                    walk.filter(Files::isRegularFile)
                        .filter(p -> isShaderTextFile(p.getFileName().toString()))
                        .forEach(file -> {
                            try {
                                String content = Files.readString(file, StandardCharsets.ISO_8859_1);
                                collectDefinesFromText(content, tokens, usesInProperties);
                            }
                            catch (IOException ignored) {
                            }
                        });
                }
                return new DimensionDefineUsage(tokens, usesInProperties[0]);
            }
            if (packPath.toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                try (ZipFile zip = new ZipFile(packPath.toFile())) {
                    Enumeration<? extends ZipEntry> entries = zip.entries();
                    while (entries.hasMoreElements()) {
                        ZipEntry entry = entries.nextElement();
                        if (entry.isDirectory()) {
                            continue;
                        }
                        String name = entry.getName();
                        if (!isShaderTextFile(name)) {
                            continue;
                        }
                        try (InputStream in = zip.getInputStream(entry)) {
                            String content = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
                            collectDefinesFromText(content, tokens, usesInProperties);
                        }
                        catch (IOException ignored) {
                        }
                    }
                }
                return new DimensionDefineUsage(tokens, usesInProperties[0]);
            }
        }
        catch (Throwable t) {
            LOGGER.debug("Could not scan Euphoria shaderpack {} for dimension defines", packPath, t);
            return null;
        }
        return null;
    }

    private static void collectDefinesFromText(
        String text,
        Set<String> tokens,
        boolean[] usesInProperties
    ) {
        if (text.contains("CURRENT_EUPHORIA_PATCHES_DIMENSION_")) {
            Matcher matcher = DIMENSION_DEFINE_PATTERN.matcher(text);
            while (matcher.find()) {
                tokens.add(matcher.group(1));
            }
        }
        if (!usesInProperties[0] && text.contains(DIMENSION_IN_PROPERTIES_DEFINE)) {
            usesInProperties[0] = true;
        }
    }

    private static boolean isShaderTextFile(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".properties")
            || lower.endsWith(".glsl")
            || lower.endsWith(".inc")
            || lower.endsWith(".vsh")
            || lower.endsWith(".fsh")
            || lower.endsWith(".gsh")
            || lower.endsWith(".csh")
            || lower.endsWith(".tcs")
            || lower.endsWith(".tes");
    }

    private static @Nullable DimensionDefineUsage getActivePackDimensionDefineUsage() {
        Path packPath = readCurrentShaderpackPath();
        if (packPath == null) {
            return null;
        }
        long stamp = computePackStamp(packPath);
        if (Objects.equals(packPath, cachedScanPath) && stamp == cachedScanStamp) {
            return cachedScanUsage;
        }
        DimensionDefineUsage scanned = scanShaderpackDimensionDefines(packPath);
        cachedScanPath = packPath;
        cachedScanStamp = stamp;
        cachedScanUsage = scanned;
        if (scanned != null) {
            LOGGER.debug(
                "Scanned Euphoria shaderpack {} dimension defines: tokens={}, usesInProperties={}",
                packPath.getFileName(), scanned.referencedDimensionTokens, scanned.usesDimensionInProperties
            );
        }
        return scanned;
    }

    private static long computePackStamp(Path packPath) {
        try {
            long stamp = Files.getLastModifiedTime(packPath).toMillis();
            if (Files.isDirectory(packPath)) {
                Path shadersDir = packPath.resolve("shaders");
                Path props = shadersDir.resolve("shaders.properties");
                if (Files.isRegularFile(props)) {
                    stamp ^= Files.getLastModifiedTime(props).toMillis() * 31L;
                }
                Path moddedDims = shadersDir.resolve("lib").resolve("moddedDimensions.glsl");
                if (Files.isRegularFile(moddedDims)) {
                    stamp ^= Files.getLastModifiedTime(moddedDims).toMillis() * 131L;
                }
            }
            return stamp;
        }
        catch (Throwable ignored) {
            return 0L;
        }
    }

    /**
     * Triggers Euphoria Patcher's fast-path dimension check before {@link PortalViewRenderer} builds
     * camera pipelines for the current frame. On a genuine seamless dimension transition whose Euphoria
     * dimension defines actually differ (e.g. Overworld &#x2192; End), this swaps Iris' {@code ShaderPack}
     * and destroys old pipelines once upfront rather than letting portal view rendering compile a
     * reverse-portal camera pipeline against the previous dimension's pack only for main
     * {@code LevelRenderer.render} to destroy and recompile it milliseconds later.
     * <p>
     * On normal same-dimension frames, {@code DimensionShaderRefresh.beforePreparePipeline()} performs a
     * single reference check on {@code Minecraft.level} and returns immediately. No-op when Euphoria Patcher
     * is not loaded or while suppressed.
     */
    public static void syncDimensionBeforePortalViews() {
        syncDimensionBeforePortalViews(null);
    }

    /**
     * Same-level fast path: skips the reflective/handle call into Euphoria Patcher on frames where
     * {@code currentLevel} is the exact same {@code ClientLevel} instance as the previous frame
     * (main-world {@code PipelineManager.preparePipeline} already keeps Euphoria's heartbeat warm),
     * while firing immediately on the exact frame a seamless dimension transition occurs.
     */
    public static void syncDimensionBeforePortalViews(@Nullable Object currentLevel) {
        if (currentLevel != null) {
            WeakReference<Object> ref = lastSyncedMainLevelRef;
            if (ref != null && ref.get() == currentLevel) {
                return;
            }
        }
        boolean ran = runDimensionSyncIfAllowed(
            PortalViewRenderer.isRenderingViews(),
            PortalRendering.isRendering(),
            ClientWorldLoader.getIsWorldSwitched(),
            () -> {
                resolveRefreshMembers();
                MethodHandle handle = beforePreparePipelineHandle;
                if (handle == null) {
                    return;
                }
                try {
                    handle.invokeExact();
                }
                catch (Throwable t) {
                    LOGGER.debug(
                        "Failed to invoke EuphoriaPatcher DimensionShaderRefresh.beforePreparePipeline()", t
                    );
                }
            }
        );
        if (ran && currentLevel != null) {
            lastSyncedMainLevelRef = new WeakReference<>(currentLevel);
        }
    }

    static boolean runDimensionSyncIfAllowed(
        boolean renderingViews,
        boolean portalRendering,
        boolean worldSwitched,
        Runnable syncAction
    ) {
        if (shouldSuppressDimensionRefresh(renderingViews, portalRendering, worldSwitched)) {
            return false;
        }
        syncAction.run();
        return true;
    }

    private static @Nullable String readLastHandledDim() {
        resolveRefreshMembers();
        if (lastHandledDimField == null) {
            return null;
        }
        try {
            Object val = lastHandledDimField.get(null);
            return val instanceof String s ? s : null;
        }
        catch (Throwable t) {
            LOGGER.debug("Failed to read DimensionShaderRefresh.lastHandledDim", t);
            return null;
        }
    }

    private static @Nullable Path readCurrentShaderpackPath() {
        if (!shaderPackPathMethodResolved) {
            shaderPackPathMethodResolved = true;
            try {
                Class<?> cls = Class.forName(
                    "com.euphoriapatches.euphoria_patcher.integration.ShaderLoader"
                );
                getCurrentShaderpackPathMethod = cls.getMethod("getCurrentShaderpackPath");
            }
            catch (Throwable t) {
                LOGGER.debug("Could not resolve EuphoriaPatcher ShaderLoader.getCurrentShaderpackPath()", t);
                getCurrentShaderpackPathMethod = null;
            }
        }
        if (getCurrentShaderpackPathMethod == null) {
            return null;
        }
        try {
            Object val = getCurrentShaderpackPathMethod.invoke(null);
            return val instanceof Path p ? p : null;
        }
        catch (Throwable t) {
            LOGGER.debug("Failed to invoke ShaderLoader.getCurrentShaderpackPath()", t);
            return null;
        }
    }

    private static void resolveRefreshMembers() {
        if (refreshMembersResolved) {
            return;
        }
        refreshMembersResolved = true;
        try {
            Class<?> cls = Class.forName(
                "com.euphoriapatches.euphoria_patcher.integration.iris.DimensionShaderRefresh"
            );
            beforePreparePipelineHandle = MethodHandles.publicLookup()
                .unreflect(cls.getMethod("beforePreparePipeline"))
                .asType(MethodType.methodType(void.class));
            try {
                Field f = cls.getDeclaredField("lastHandledDim");
                f.setAccessible(true);
                lastHandledDimField = f;
            }
            catch (Throwable t) {
                LOGGER.debug("Could not resolve DimensionShaderRefresh.lastHandledDim", t);
                lastHandledDimField = null;
            }
        }
        catch (ClassNotFoundException ignored) {
            beforePreparePipelineHandle = null;
            lastHandledDimField = null;
        }
        catch (Throwable t) {
            LOGGER.debug("Could not resolve EuphoriaPatcher DimensionShaderRefresh members", t);
            beforePreparePipelineHandle = null;
            lastHandledDimField = null;
        }
    }
}
