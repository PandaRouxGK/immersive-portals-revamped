/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Saved straddle sessions, modeled on the Immersive Portals Revamped 1.21.1 IPStraddleSavedSessions:
 * remembers which portals each ship straddles so a reloaded ship reopens the same session.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class IPStraddleSavedSessions extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final Codec<IPStraddleSavedSessions> CODEC = CompoundTag.CODEC.xmap(
        IPStraddleSavedSessions::fromTag,
        IPStraddleSavedSessions::toTag
    );

    public static final SavedDataType<IPStraddleSavedSessions> TYPE = new SavedDataType<>(
        Identifier.fromNamespaceAndPath("immersive_portals", "straddle_sessions"),
        IPStraddleSavedSessions::new,
        CODEC,
        DataFixTypes.LEVEL
    );

    private final Map<UUID, List<UUID>> portalsByShip = new HashMap<>();

    public IPStraddleSavedSessions() {
    }

    public static IPStraddleSavedSessions of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    private static IPStraddleSavedSessions fromTag(CompoundTag tag) {
        IPStraddleSavedSessions saved = new IPStraddleSavedSessions();
        ListTag ships = tag.getListOrEmpty("ships");
        for (Tag shipTag : ships) {
            if (!(shipTag instanceof CompoundTag compound)) {
                continue;
            }
            try {
                UUID ship = UUID.fromString(compound.getStringOr("ship", ""));
                List<UUID> portals = new ArrayList<>();
                for (Tag portalTag : compound.getListOrEmpty("portals")) {
                    if (portalTag instanceof StringTag stringTag) {
                        try {
                            portals.add(UUID.fromString(stringTag.value()));
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
                if (!portals.isEmpty()) {
                    saved.portalsByShip.put(ship, portals);
                }
            } catch (IllegalArgumentException e) {
                LOGGER.warn("[IPShipPortal] straddle sessions: bad ship entry: {}", e.toString());
            }
        }
        return saved;
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        ListTag ships = new ListTag();
        for (Map.Entry<UUID, List<UUID>> entry : portalsByShip.entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            CompoundTag compound = new CompoundTag();
            compound.putString("ship", entry.getKey().toString());
            ListTag portals = new ListTag();
            for (UUID portal : entry.getValue()) {
                portals.add(StringTag.valueOf(portal.toString()));
            }
            compound.put("portals", portals);
            ships.add(compound);
        }
        tag.put("ships", ships);
        return tag;
    }

    public boolean has(UUID ship, UUID portal) {
        List<UUID> portals = portalsByShip.get(ship);
        return portals != null && portals.contains(portal);
    }

    public List<UUID> portalsOf(UUID ship) {
        List<UUID> portals = portalsByShip.get(ship);
        return portals == null ? List.of() : List.copyOf(portals);
    }

    public void add(UUID ship, UUID portal) {
        List<UUID> portals = portalsByShip.computeIfAbsent(ship, s -> new ArrayList<>(2));
        if (!portals.contains(portal)) {
            portals.add(portal);
            setDirty();
        }
    }

    public void remove(UUID ship, UUID portal) {
        List<UUID> portals = portalsByShip.get(ship);
        if (portals != null && portals.remove(portal)) {
            if (portals.isEmpty()) {
                portalsByShip.remove(ship);
            }
            setDirty();
        }
    }
}
