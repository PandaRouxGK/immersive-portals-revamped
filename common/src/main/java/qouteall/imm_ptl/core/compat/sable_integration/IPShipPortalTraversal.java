/*
 * Immersive Portals Revamped - reconstructed and modified file.
 * Original: Immersive Aeronautics 1.1.4 by ItsSoBread (Apache License 2.0), a derivative of
 * Immersive Portals for NeoForge (iPortalTeam; Apache License 2.0). Rebuilt as source from the
 * binary release and modified for Immersive Portals Revamped, 2026. This project's changes are
 * licensed under the PolyForm Shield License 1.0.0; the original code stays under the Apache
 * License 2.0. See NOTICE.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import java.lang.ref.WeakReference;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import qouteall.imm_ptl.core.platform_specific.EarlyPlatformCheck;
import org.slf4j.Logger;

/**
 * Facade/guard for ship-through-portal traversal, called from {@code ServerTeleportationManager.tick}.
 * Checks {@code ModList.isLoaded("sable")} once and delegates to {@link IPShipPortalTraversalImpl#tick}. Every server
 * starts afresh ({@link IPShipPortalTraversalImpl#clearState}, before its levels load and again when it stops: a
 * singleplayer game runs one server per world load in the same JVM), and its first tick replays the teleport journal.
 * A Throwable never reaches the server (Sable class loading failures among them): it is logged and the next tick tries
 * again.
 */
public final class IPShipPortalTraversal {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean sableLoaded;
    private static boolean checkedSable;
    private static boolean errorLogged;
    /** The server whose first tick has run (weak, so a closed singleplayer server is not kept alive). */
    private static WeakReference<MinecraftServer> currentServer = new WeakReference<>(null);

    private IPShipPortalTraversal() {
    }

    /** Fabric port: no-op. The Fabric platform calls {@link #onServerCleared()} and {@link #onPlayerJoined}. */
    public static void init() {
    }

    public static void onServerCleared() {
        clearState();
    }

    public static void onPlayerJoined(ServerPlayer player) {
        if (isSableLoaded()) {
            IPShipPortalTraversalImpl.onPlayerJoined(player);
        }
    }

    private static boolean isSableLoaded() {
        if (!checkedSable) {
            checkedSable = true;
            sableLoaded = EarlyPlatformCheck.isModLoaded("sable");
            if (!sableLoaded) {
                LOGGER.debug("[IPShipPortal] sable not present; ship portal traversal disabled");
            }
        }
        return sableLoaded;
    }

    private static void clearState() {
        try {
            if (isSableLoaded()) {
                errorLogged = false;
                IPShipPortalTraversalImpl.clearState();
            }
        } catch (Throwable e) {
            LOGGER.error("[IPShipPortal] clearing the ship state failed: {}", e.toString(), e);
        }
    }

    public static void tick(MinecraftServer server) {
        try {
            if (!isSableLoaded()) {
                return;
            }

            if (currentServer.get() != server) {
                currentServer = new WeakReference<>(server);
                IPShipPortalTraversalImpl.onServerStarted(server);
            }

            IPShipPortalTraversalImpl.tick(server);
        } catch (Throwable e) {
            if (!errorLogged) {
                errorLogged = true;
                LOGGER.error("[IPShipPortal] ship tick failed (logged once per server): {}", e.toString(), e);
            }
        }
    }
}
