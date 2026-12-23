/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 *
 * Fabric 26.4.1 port: saved as a codec-backed SavedDataType (Minecraft 26.4 replaced SavedData.Factory
 * and the save overrides). Portals are stored as a string list of UUIDs.
 */
package qouteall.imm_ptl.core.compat.ship_portals;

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

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Portals of shattered clusters that could not break with the rest: not loaded, or on a ship that is not. They finish
 * when they can ({@link IPShipPortalAnchors}, end of the server tick). Saved, so a restart in between loses nothing.
 */
final class IPShipPortalBrokenLinks extends SavedData {

    private final Set<UUID> portals = new HashSet<>();

    private static final Codec<IPShipPortalBrokenLinks> CODEC = CompoundTag.CODEC.xmap(
        IPShipPortalBrokenLinks::load, IPShipPortalBrokenLinks::save
    );

    static final SavedDataType<IPShipPortalBrokenLinks> TYPE = new SavedDataType<>(
        Identifier.fromNamespaceAndPath(IPSavedNames.OWN_ID, "broken_links"),
        IPShipPortalBrokenLinks::new,
        CODEC,
        DataFixTypes.LEVEL
    );

    static IPShipPortalBrokenLinks of(final MinecraftServer server) {
        return IPSavedNames.savedData(server, TYPE);
    }

    private static IPShipPortalBrokenLinks load(final CompoundTag tag) {
        final IPShipPortalBrokenLinks links = new IPShipPortalBrokenLinks();
        for (final Tag portal : tag.getListOrEmpty("portals")) {
            try {
                if (portal instanceof StringTag string) {
                    links.portals.add(UUID.fromString(string.value()));
                }
            } catch (final RuntimeException e) {
                // skip a malformed id
            }
        }
        return links;
    }

    private CompoundTag save() {
        final CompoundTag tag = new CompoundTag();
        final ListTag list = new ListTag();
        for (final UUID portal : this.portals) {
            list.add(StringTag.valueOf(portal.toString()));
        }
        tag.put("portals", list);
        return tag;
    }

    boolean isEmpty() {
        return this.portals.isEmpty();
    }

    boolean contains(final UUID portal) {
        return this.portals.contains(portal);
    }

    List<UUID> portals() {
        return List.copyOf(this.portals);
    }

    void add(final UUID portal) {
        if (this.portals.add(portal)) {
            this.setDirty();
        }
    }

    void remove(final UUID portal) {
        if (this.portals.remove(portal)) {
            this.setDirty();
        }
    }
}
