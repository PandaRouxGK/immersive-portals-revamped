/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 *
 * Fabric 26.4.1 port: Minecraft 26.4 stores saved data as codec-backed SavedDataType entries under
 * data/<namespace>/<path>.dat, so the SavedData.Factory API and NeoForge's IOUtilities are gone.
 * The 3.x mod-id takeover of old files is no longer done here (new worlds only); adoptKey is kept
 * for keys inside compound tags.
 */
package qouteall.imm_ptl.core.compat;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.slf4j.Logger;

/**
 * Names saved under 3.x's mod id. 3.0 renames the mod id from {@code ip_aeronautics} to
 * {@code immersive_portals_revamped} and saves its names under the new one, removing ours; this line reads either and
 * writes ours, removing 3.x's copy, so a world can go back and forth between the latest 2.x and 3.x.
 */
public final class IPSavedNames {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Our mod id, under which we save. */
    public static final String OWN_ID = "ip_aeronautics";
    /** The mod id of 3.x: read where 3.x saved a name under it, never written. */
    public static final String NEXT_ID = "immersive_portals_revamped";

    private IPSavedNames() {
    }

    /** The overworld's saved data of {@code type}. */
    public static <T extends SavedData> T savedData(final MinecraftServer server, final SavedDataType<T> type) {
        return server.overworld().getDataStorage().computeIfAbsent(type);
    }

    /**
     * A key in {@code tag} saved under our id or 3.x's ({@code <id><rest>}): 3.x's moves to ours. Returns whether the
     * key is there now.
     */
    public static boolean adoptKey(final CompoundTag tag, final String rest) {
        final String ours = OWN_ID + rest;
        final String next = NEXT_ID + rest;
        if (tag.contains(next)) {
            if (!tag.contains(ours)) {
                tag.put(ours, tag.get(next));
            }
            tag.remove(next);
        }
        return tag.contains(ours);
    }
}
