/*
 * Immersive Portals Revamped - reconstructed and modified file.
 * Original: Immersive Aeronautics 1.1.4 by ItsSoBread (Apache License 2.0), a derivative of
 * Immersive Portals for NeoForge (iPortalTeam; Apache License 2.0). Rebuilt as source from the
 * binary release and modified for Immersive Portals Revamped, 2026. This project's changes are
 * licensed under the PolyForm Shield License 1.0.0; the original code stays under the Apache
 * License 2.0. See NOTICE.
 *
 * Fabric 26.4.1 port: adapted to the 26.4 Sable renderer API. In 26.4 Sable compiles sub-level
 * sections on the CPU (VanillaChunkedSubLevelRenderData.compileSections) and extracts
 * PlotSectionMesh snapshots from LevelExtractor.extract. SubLevelRenderData is no longer bound to
 * a SectionRenderDispatcher, so the render-data rebind is not needed. This drives Sable's
 * pre-render and section compile for the portal-side world.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.SubLevelRenderData;
import dev.ryanhcode.sable.sublevel.render.dispatcher.SubLevelRenderDispatcher;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.slf4j.Logger;

/**
 * Drives Sable's vanilla-renderer work for a portal-side world: builds a render region cache, asks
 * the {@link SubLevelRenderDispatcher} to prepare the current camera and compiles the nearby
 * sections of every ship in the world's container.
 */
public class IPSablePortalCullImpl {
    private static final Logger LOGGER = LogUtils.getLogger();

    static boolean cull(LevelExtractor extractor, ClientLevel world, Camera camera, float partialTick) {
        ClientSubLevelContainer container = SubLevelContainer.getContainer(world);
        if (container == null) {
            return false;
        }

        List<ClientSubLevel> subLevels = container.getAllSubLevels();
        if (subLevels == null || !subLevels.iterator().hasNext()) {
            return false;
        }

        SubLevelRenderDispatcher dispatcher = SubLevelRenderDispatcher.get();
        dispatcher.preRenderChunks(camera);
        PrioritizeChunkUpdates updates = Minecraft.getInstance().options.prioritizeChunkUpdates().get();
        RenderRegionCache regionCache = new RenderRegionCache();

        for (ClientSubLevel subLevel : subLevels) {
            if (subLevel.isRemoved()) {
                continue;
            }
            SubLevelRenderData renderData = subLevel.getRenderData();
            if (renderData != null) {
                renderData.compileSections(updates, regionCache, camera);
            }
        }

        return true;
    }
}
