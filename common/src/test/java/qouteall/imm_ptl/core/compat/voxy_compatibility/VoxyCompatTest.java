package qouteall.imm_ptl.core.compat.voxy_compatibility;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import qouteall.imm_ptl.core.compat.voxy_compatibility.VoxyCompat.WarmRendererCache;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoxyCompatTest {
    @ParameterizedTest
    @CsvSource({
        "false, false, false, true",
        "true,  false, false, false",
        "false, true,  false, false",
        "false, false, true,  false",
        "true,  true,  false, false",
        "true,  false, true,  false",
        "false, true,  true,  false",
        "true,  true,  true,  false"
    })
    void blocksShutdownDuringPortalRenderingOrTemporaryWorldSwitch(
        boolean renderingViews,
        boolean portalRendering,
        boolean worldSwitched,
        boolean expectedAllowed
    ) {
        assertEquals(
            expectedAllowed,
            VoxyCompat.allowShutdownRenderer(renderingViews, portalRendering, worldSwitched)
        );
        assertTrue(
            VoxyCompat.allowShutdownRenderer(renderingViews, portalRendering, worldSwitched, true),
            "Forced cleanup/session-end shutdown must bypass portal-view/world-switch suppression"
        );
    }

    @Test
    void warmRendererCacheKeepsVisitedDimensionsAndEvictsLruOnlyWhenCapacityExceeded() {
        String overworld = "overworld";
        String nether = "the_nether";
        String end = "the_end";
        String custom = "custom_dim";
        List<String> all = List.of(overworld, nether, end, custom);

        Map<String, Boolean> hasVoxy = new HashMap<>();
        hasVoxy.put(overworld, true);
        hasVoxy.put(nether, false);
        hasVoxy.put(end, false);
        hasVoxy.put(custom, false);

        List<String> shutDownOrder = new ArrayList<>();
        WarmRendererCache<String> cache = new WarmRendererCache<>(3);
        cache.touch(overworld, 1);

        // Entering Nether (2nd visited dim): Overworld stays warm!
        cache.evictForActive(nether, all, 1, r -> Boolean.TRUE.equals(hasVoxy.get(r)), r -> {
            shutDownOrder.add(r);
            hasVoxy.put(r, false);
        });
        assertTrue(shutDownOrder.isEmpty());
        assertTrue(hasVoxy.get(overworld));
        cache.touch(nether, 1);
        hasVoxy.put(nether, true);

        // Entering End (3rd visited dim): Overworld and Nether both stay warm (size == maxWarm == 3)!
        cache.evictForActive(end, all, 1, r -> Boolean.TRUE.equals(hasVoxy.get(r)), r -> {
            shutDownOrder.add(r);
            hasVoxy.put(r, false);
        });
        assertTrue(shutDownOrder.isEmpty());
        assertTrue(hasVoxy.get(overworld));
        assertTrue(hasVoxy.get(nether));
        cache.touch(end, 1);
        hasVoxy.put(end, true);

        // Touch Overworld so LRU order is [nether, end, overworld]
        cache.touchIfPresent(overworld);

        // Entering 4th dimension: evicts ONLY the least recently used (nether), keeping end and overworld warm!
        cache.evictForActive(custom, all, 1, r -> Boolean.TRUE.equals(hasVoxy.get(r)), r -> {
            shutDownOrder.add(r);
            hasVoxy.put(r, false);
        });
        assertEquals(List.of(nether), shutDownOrder);
        assertFalse(hasVoxy.get(nether));
        assertTrue(hasVoxy.get(end));
        assertTrue(hasVoxy.get(overworld));
    }

    @Test
    void evictsUnvisitedAndStaleGenerationRenderersImmediately() {
        String overworld = "overworld";
        String nether = "the_nether";
        String unvisited = "portal_only_dim";
        List<String> all = List.of(overworld, nether, unvisited);

        Map<String, Boolean> hasVoxy = new HashMap<>();
        hasVoxy.put(overworld, true);
        hasVoxy.put(nether, false);
        hasVoxy.put(unvisited, true);

        List<String> shutDownOrder = new ArrayList<>();
        WarmRendererCache<String> cache = new WarmRendererCache<>(3);
        cache.touch(overworld, 1); // generation 1 (now stale when generation is 2)

        // Generation advanced to 2 (e.g. Iris reload) and unvisited somehow has a system: both shut down
        cache.evictForActive(nether, all, 2, r -> Boolean.TRUE.equals(hasVoxy.get(r)), r -> {
            shutDownOrder.add(r);
            hasVoxy.put(r, false);
        });
        assertEquals(List.of(overworld, unvisited), shutDownOrder);
        assertFalse(hasVoxy.get(overworld));
        assertFalse(hasVoxy.get(unvisited));

        // Never shuts down the active renderer itself
        hasVoxy.put(nether, true);
        cache.touch(nether, 2);
        shutDownOrder.clear();
        cache.evictForActive(nether, all, 2, r -> Boolean.TRUE.equals(hasVoxy.get(r)), r -> {
            shutDownOrder.add(r);
            hasVoxy.put(r, false);
        });
        assertTrue(shutDownOrder.isEmpty());
        assertTrue(hasVoxy.get(nether));
    }

    @Test
    void createsVoxyForActiveDimensionOnlyAfterMainFrameAndIrisPipelineReady() {
        // Already has system: do not recreate
        assertFalse(VoxyCompat.shouldCreateForActiveRenderer(true, true, true, false));
        // Before first frame renders in new dimension: wait
        assertFalse(VoxyCompat.shouldCreateForActiveRenderer(false, false, true, false));
        // Before Iris prepares new dimension's pipeline: wait (prevents binding to outgoing dimension!)
        assertFalse(VoxyCompat.shouldCreateForActiveRenderer(false, true, false, false));
        // Already attempted for this generation (e.g. Voxy disabled in config): do not spam retries
        assertFalse(VoxyCompat.shouldCreateForActiveRenderer(false, true, true, true));
        // Ready and not yet attempted: create once!
        assertTrue(VoxyCompat.shouldCreateForActiveRenderer(false, true, true, false));
    }

    @ParameterizedTest
    @CsvSource({
        // renderingViews, portalRendering, worldSwitched, shadersActive, mainPipelineReady -> expectedAllowed
        "false, false, false, true,  true,  true",
        "false, false, false, true,  false, false",
        "false, false, false, false, false, true",
        "false, false, false, false, true,  true",
        "true,  false, false, true,  true,  false",
        "false, true,  false, true,  true,  false",
        "false, false, true,  true,  true,  false"
    })
    void blocksCreateRendererWhenShadersActiveAndMainPipelineNotReadyForCurrentDimension(
        boolean renderingViews,
        boolean portalRendering,
        boolean worldSwitched,
        boolean shadersActive,
        boolean mainPipelineReady,
        boolean expectedAllowed
    ) {
        assertEquals(
            expectedAllowed,
            VoxyCompat.shouldAllowCreateForState(
                renderingViews, portalRendering, worldSwitched, shadersActive, mainPipelineReady
            )
        );
    }

    @Test
    void detectsMidSessionShaderStateTransitionsForImmediateVoxyShutdown() {
        assertFalse(VoxyCompat.didShaderStateTransition(null, false));
        assertFalse(VoxyCompat.didShaderStateTransition(null, true));
        assertFalse(VoxyCompat.didShaderStateTransition(false, false));
        assertFalse(VoxyCompat.didShaderStateTransition(true, true));
        assertTrue(VoxyCompat.didShaderStateTransition(true, false), "Shaders ON -> OFF must flush Voxy warm renderers");
        assertTrue(VoxyCompat.didShaderStateTransition(false, true), "Shaders OFF -> ON must flush Voxy warm renderers");
    }
}
