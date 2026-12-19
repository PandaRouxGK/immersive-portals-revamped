package qouteall.imm_ptl.core;

import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientWorldLoaderDisposeTest {
    @Test
    void classHasNoEagerStaticMinecraftField() {
        for (Field field : ClientWorldLoader.class.getDeclaredFields()) {
            boolean isStaticMinecraft =
                Modifier.isStatic(field.getModifiers()) && Minecraft.class.isAssignableFrom(field.getType());
            assertFalse(
                isStaticMinecraft,
                "ClientWorldLoader must not cache Minecraft.getInstance() in a static field: " + field.getName()
            );
        }
        // Accessing a static method confirms <clinit> succeeded without Minecraft.getInstance() initialized.
        assertFalse(ClientWorldLoader.getIsInitialized());
    }

    @Test
    void disposesSecondaryRenderersWithSwitchedSetLevelNullBeforeCloseAndSkipsMain() {
        String mainRenderer = "main_renderer";
        String netherRenderer = "nether_renderer";
        String endRenderer = "end_renderer";

        Map<String, String> extractors = Map.of(
            mainRenderer, "main_extractor",
            netherRenderer, "nether_extractor",
            endRenderer, "end_extractor"
        );

        AtomicReference<String> activeRenderer = new AtomicReference<>(mainRenderer);
        List<String> events = new ArrayList<>();

        ClientWorldLoader.disposeSecondaryWorldRenderers(
            List.of(mainRenderer, netherRenderer, endRenderer),
            mainRenderer,
            extractors::get,
            (renderer, action) -> {
                String prev = activeRenderer.getAndSet(renderer);
                events.add("switch:" + renderer);
                try {
                    action.run();
                }
                finally {
                    activeRenderer.set(prev);
                    events.add("restore:" + prev);
                }
            },
            extractor -> events.add("setLevelNull:" + extractor + "@active=" + activeRenderer.get()),
            renderer -> events.add("close:" + renderer + "@active=" + activeRenderer.get())
        );

        assertEquals(
            List.of(
                "switch:nether_renderer",
                "setLevelNull:nether_extractor@active=nether_renderer",
                "restore:main_renderer",
                "close:nether_renderer@active=main_renderer",
                "switch:end_renderer",
                "setLevelNull:end_extractor@active=end_renderer",
                "restore:main_renderer",
                "close:end_renderer@active=main_renderer"
            ),
            events
        );
        assertEquals(mainRenderer, activeRenderer.get());
    }

    @Test
    void continuesDisposingRemainingRenderersWhenSetLevelCloseOrLookupThrows() {
        String mainRenderer = "main_renderer";
        String failingSetLevel = "failing_set_level";
        String failingClose = "failing_close";
        String missingExtractor = "missing_extractor";
        String failingLookup = "failing_lookup";
        String healthyRenderer = "healthy_renderer";

        AtomicReference<String> activeRenderer = new AtomicReference<>(mainRenderer);
        List<String> events = new ArrayList<>();

        ClientWorldLoader.disposeSecondaryWorldRenderers(
            Arrays.asList(
                null,
                mainRenderer,
                failingSetLevel,
                failingClose,
                missingExtractor,
                failingLookup,
                healthyRenderer
            ),
            mainRenderer,
            renderer -> {
                if (renderer.equals(failingLookup)) {
                    throw new RuntimeException("lookup failure");
                }
                if (renderer.equals(missingExtractor)) {
                    return null;
                }
                return renderer + "_extractor";
            },
            (renderer, action) -> {
                String prev = activeRenderer.getAndSet(renderer);
                try {
                    action.run();
                }
                finally {
                    activeRenderer.set(prev);
                }
            },
            extractor -> {
                events.add("setLevelNull:" + extractor);
                if (extractor.startsWith(failingSetLevel)) {
                    throw new RuntimeException("setLevel(null) failure");
                }
            },
            renderer -> {
                events.add("close:" + renderer);
                if (renderer.equals(failingClose)) {
                    throw new RuntimeException("close() failure");
                }
            }
        );

        assertEquals(mainRenderer, activeRenderer.get());
        // Every secondary renderer must still get close(), and healthy_renderer must get both setLevel(null) and close()
        assertEquals(
            List.of(
                "setLevelNull:failing_set_level_extractor",
                "close:failing_set_level",
                "setLevelNull:failing_close_extractor",
                "close:failing_close",
                "close:missing_extractor",
                "close:failing_lookup",
                "setLevelNull:healthy_renderer_extractor",
                "close:healthy_renderer"
            ),
            events
        );
        assertTrue(events.indexOf("setLevelNull:healthy_renderer_extractor") < events.indexOf("close:healthy_renderer"));
    }
}
