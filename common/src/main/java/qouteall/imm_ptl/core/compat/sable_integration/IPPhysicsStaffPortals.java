/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 *
 * Fabric 26.4.1 port: physics staff drag re-framing is stubbed for now (the Simulated physics
 * staff packets, mixin_create accessors and IPStraddlePick are not ported yet). The portal map
 * helpers (isMappable, mapOf, levelOf, resolve) are real and used by IPHandlePortals.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import qouteall.imm_ptl.core.compat.sable_straddle.IPPortalIsometry;
import qouteall.imm_ptl.core.compat.sable_straddle.IPPortalSimilarity;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.global_portals.GlobalPortalStorage;
import qouteall.q_misc_util.Helper;

import java.util.UUID;

/**
 * The Create Aeronautics (Simulated) physics staff across portals, server side. Drag handling is stubbed on
 * 26.4.1; the frame helpers follow the ported ship-mounted portals and handles.
 */
public final class IPPhysicsStaffPortals {
    private static final Logger LOGGER = LogUtils.getLogger();

    static final String LINKS = "links";
    static final String LINK_PORTAL = "portal";
    static final String LINK_DIM = "dim";
    static final String LINK_INVERSE = "inverse";
    static final int MAX_LINKS = 2;

    private IPPhysicsStaffPortals() {
    }

    public static void reset() {
    }

    public static boolean isMappable(final Portal portal) {
        return !(portal instanceof Mirror);
    }

    public static IPPortalSimilarity mapOf(final Portal portal) {
        return Math.abs(portal.getScale() - 1.0) < 1.0e-6
            ? IPPortalSimilarity.rigid(IPPortalIsometry.of(portal)) : IPPortalSimilarity.of(portal);
    }

    public static void onPlayerTeleported(final ServerPlayer player, final ResourceKey<Level> from, final Portal portal) {
        // stub: needs the Simulated physics staff drag sessions (not ported to 26.4.1 yet)
    }

    public static void onShipMoved(final ServerLevel src, final ServerLevel dst, final UUID shipId, final Portal portal,
                                   final IPSableBridge.Moved moved) {
        // stub: needs the Simulated physics staff drag sessions (not ported to 26.4.1 yet)
    }

    public static void noteShift(final MinecraftServer server, final UUID ship, final net.minecraft.core.BlockPos by) {
    }

    public static void tellCarried(final ServerPlayer player, final Portal portal) {
    }

    static boolean hasShip(final ServerLevel level, final UUID ship) {
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        final SubLevel sub = container == null ? null : container.getSubLevel(ship);
        return sub != null && !sub.isRemoved();
    }

    @Nullable
    static ServerLevel levelOf(final MinecraftServer server, final UUID ship) {
        if (server == null) {
            return null;
        }
        for (final ServerLevel level : server.getAllLevels()) {
            if (hasShip(level, ship)) {
                return level;
            }
        }
        return null;
    }

    @Nullable
    private static Portal findPortal(final ServerLevel level, final UUID id) {
        final Entity entity = level.getEntity(id);
        if (entity instanceof final Portal portal) {
            return portal;
        }
        for (final Portal portal : GlobalPortalStorage.get(level).data) {
            if (portal.getUUID().equals(id)) {
                return portal;
            }
        }
        return null;
    }

    /**
     * @return the map from {@code player}'s world into {@code shipLevel} along the portals named by {@code chain}, or
     * null when they do not lead there (or one is a mirror)
     */
    @Nullable
    static IPPortalSimilarity resolve(final ServerPlayer player, final ServerLevel shipLevel, final ListTag links) {
        ResourceKey<Level> at = player.level().dimension();
        IPPortalSimilarity frame = IPPortalSimilarity.IDENTITY;
        for (int i = 0; i < links.size(); i++) {
            final CompoundTag link = links.getCompoundOrEmpty(i);
            final Identifier dimId = Identifier.tryParse(link.getStringOr(LINK_DIM, ""));
            final MinecraftServer server = player.level().getServer();
            final ServerLevel level = dimId == null || server == null ? null
                : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimId));
            final UUID portalId = Helper.getUuid(link, LINK_PORTAL);
            final Portal portal = level == null || portalId == null ? null : findPortal(level, portalId);
            if (portal == null || !isMappable(portal)) {
                return null;
            }
            if (link.getBooleanOr(LINK_INVERSE, false)) {
                if (!portal.getDestDim().equals(at)) {
                    return null;
                }
                frame = frame.then(mapOf(portal).inverse());
                at = level.dimension();
            } else {
                if (!level.dimension().equals(at)) {
                    return null;
                }
                frame = frame.then(mapOf(portal));
                at = portal.getDestDim();
            }
        }
        return at.equals(shipLevel.dimension()) ? frame : null;
    }
}
