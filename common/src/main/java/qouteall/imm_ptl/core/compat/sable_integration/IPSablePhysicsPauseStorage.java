/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Stores Sable's per-level physics pause flag across world reloads, so a ship held in a
 * straddle session stays still when the world is reloaded.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;

public final class IPSablePhysicsPauseStorage extends SavedData {

    public static final Codec<IPSablePhysicsPauseStorage> CODEC = CompoundTag.CODEC.xmap(
        IPSablePhysicsPauseStorage::fromTag,
        IPSablePhysicsPauseStorage::toTag
    );

    public static final SavedDataType<IPSablePhysicsPauseStorage> TYPE = new SavedDataType<>(
        Identifier.fromNamespaceAndPath("immersive_portals", "sable_physics_pause"),
        IPSablePhysicsPauseStorage::new,
        CODEC,
        DataFixTypes.LEVEL
    );

    private final Map<String, Boolean> pausedByDimension = new HashMap<>();

    public IPSablePhysicsPauseStorage() {
    }

    public static IPSablePhysicsPauseStorage of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    private static IPSablePhysicsPauseStorage fromTag(CompoundTag tag) {
        IPSablePhysicsPauseStorage storage = new IPSablePhysicsPauseStorage();
        CompoundTag paused = tag.getCompoundOrEmpty("paused");
        for (String key : paused.keySet()) {
            storage.pausedByDimension.put(key, paused.getBooleanOr(key, false));
        }
        return storage;
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        CompoundTag paused = new CompoundTag();
        for (Map.Entry<String, Boolean> entry : pausedByDimension.entrySet()) {
            paused.putBoolean(entry.getKey(), entry.getValue());
        }
        tag.put("paused", paused);
        return tag;
    }

    public Boolean get(String dimension) {
        return pausedByDimension.get(dimension);
    }

    public void set(String dimension, boolean paused) {
        Boolean previous = pausedByDimension.put(dimension, paused);
        if (previous == null || previous != paused) {
            setDirty();
        }
    }
}
