/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 *
 * Fabric 26.4.1 port: saved as a codec-backed SavedDataType (Minecraft 26.4 replaced SavedData.Factory
 * and the save overrides). Portals are stored as a string list of UUIDs.
 */
package qouteall.imm_ptl.core.compat.sable_straddle;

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
import qouteall.imm_ptl.core.compat.IPSavedNames;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Which portals each ship straddles, kept across a restart and across the ship unloading, so a ship that loads still
 * through a portal gets its session back on the same face ({@link IPStraddleController#considerShip}).
 */
final class IPStraddleSavedSessions extends SavedData {
    /** Ships kept at most; the oldest go first (a ship removed while unloaded never comes back to clear its entry). */
    private static final int MAX_SHIPS = 512;

    private final Map<UUID, List<UUID>> portalsByShip = new LinkedHashMap<>();

    private static final Codec<IPStraddleSavedSessions> CODEC = CompoundTag.CODEC.xmap(
        IPStraddleSavedSessions::load, IPStraddleSavedSessions::save
    );

    static final SavedDataType<IPStraddleSavedSessions> TYPE = new SavedDataType<>(
        Identifier.fromNamespaceAndPath(IPSavedNames.OWN_ID, "straddle_sessions"),
        IPStraddleSavedSessions::new,
        CODEC,
        DataFixTypes.LEVEL
    );

    static IPStraddleSavedSessions of(final MinecraftServer server) {
        return IPSavedNames.savedData(server, TYPE);
    }

    private static IPStraddleSavedSessions load(final CompoundTag tag) {
        final IPStraddleSavedSessions saved = new IPStraddleSavedSessions();
        for (final Tag entry : tag.getListOrEmpty("ships")) {
            if (!(entry instanceof CompoundTag ship)) {
                continue;
            }
            final List<UUID> portals = new ArrayList<>();
            for (final Tag portal : ship.getListOrEmpty("portals")) {
                if (!(portal instanceof StringTag string)) {
                    continue;
                }
                try {
                    portals.add(UUID.fromString(string.value()));
                } catch (final IllegalArgumentException e) {
                    // skip a malformed id
                }
            }
            final String shipId = ship.getStringOr("ship", "");
            if (!shipId.isEmpty() && !portals.isEmpty()) {
                try {
                    saved.portalsByShip.put(UUID.fromString(shipId), portals);
                } catch (final IllegalArgumentException e) {
                    // skip a malformed ship id
                }
            }
        }
        return saved;
    }

    private CompoundTag save() {
        final ListTag ships = new ListTag();
        for (final Map.Entry<UUID, List<UUID>> entry : this.portalsByShip.entrySet()) {
            final CompoundTag ship = new CompoundTag();
            ship.putString("ship", entry.getKey().toString());
            final ListTag portals = new ListTag();
            for (final UUID portal : entry.getValue()) {
                portals.add(StringTag.valueOf(portal.toString()));
            }
            ship.put("portals", portals);
            ships.add(ship);
        }
        final CompoundTag tag = new CompoundTag();
        tag.put("ships", ships);
        return tag;
    }

    boolean has(final UUID ship, final UUID portal) {
        final List<UUID> portals = this.portalsByShip.get(ship);
        return portals != null && portals.contains(portal);
    }

    List<UUID> portalsOf(final UUID ship) {
        final List<UUID> portals = this.portalsByShip.get(ship);
        return portals == null ? List.of() : List.copyOf(portals);
    }

    void add(final UUID ship, final UUID portal) {
        final List<UUID> portals = this.portalsByShip.computeIfAbsent(ship, s -> new ArrayList<>(2));
        if (!portals.contains(portal)) {
            portals.add(portal);
            this.setDirty();
        }
        if (this.portalsByShip.size() > MAX_SHIPS) {
            final Iterator<UUID> oldest = this.portalsByShip.keySet().iterator();
            oldest.next();
            oldest.remove();
            this.setDirty();
        }
    }

    void remove(final UUID ship, final UUID portal) {
        final List<UUID> portals = this.portalsByShip.get(ship);
        if (portals != null && portals.remove(portal)) {
            if (portals.isEmpty()) {
                this.portalsByShip.remove(ship);
            }
            this.setDirty();
        }
    }

    void clear() {
        if (!this.portalsByShip.isEmpty()) {
            this.portalsByShip.clear();
            this.setDirty();
        }
    }
}
