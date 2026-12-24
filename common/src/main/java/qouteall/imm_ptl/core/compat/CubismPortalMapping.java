package qouteall.imm_ptl.core.compat;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.platform_specific.IPPlatform;
import qouteall.q_misc_util.Helper;

import java.lang.reflect.Method;

/**
 * Uses Cubism's portal position mapping when both levels are cube levels, so that a Nether portal leads to
 * the same face of the Nether cube instead of using vanilla 8-to-1 storage coordinates. Also asks Cubism for
 * the chunks of the neighbor faces that a player sees across the seams of the cube, because Immersive Portals
 * replaces Cubism's seam chunk tracking with its own chunk tracker. On the client, tells Cubism about chunks
 * and level changes handled by the Immersive Portals client chunk map.
 */
public class CubismPortalMapping {
    private static final String COMPAT_CLASS = "dev.cubism.compat.immersive_portals.CubismPortalCompat";
    private static final String CLIENT_COMPAT_CLASS = "dev.cubism.client.compat.immersive_portals.CubismClientPortalCompat";
    private static final long[] NO_CHUNKS = new long[0];
    private static Method mapPortalPosition;
    private static Method collectSeamChunks;
    private static boolean checked;
    private static boolean available;
    private static Method onClientLevelChanged;
    private static Method onClientViewCenter;
    private static Method onClientViewRadius;
    private static Method onClientChunkPacket;
    private static Method onClientChunkUnloaded;
    private static Method collectSeamChunksAt;
    private static boolean clientChecked;
    private static boolean clientAvailable;
    
    private static void init() {
        if (checked) {
            return;
        }
        checked = true;
        try {
            Class<?> compatClass = Class.forName(COMPAT_CLASS);
            mapPortalPosition = compatClass.getMethod(
                "mapPortalPosition", ServerLevel.class, ServerLevel.class, BlockPos.class
            );
            collectSeamChunks = compatClass.getMethod(
                "collectSeamChunks", ServerPlayer.class, int.class
            );
            available = true;
        }
        catch (ClassNotFoundException | NoSuchMethodException e) {
            Helper.log("Cubism is present but its portal mapping is not available: " + e);
        }
        try {
            collectSeamChunksAt = Class.forName(COMPAT_CLASS).getMethod(
                "collectSeamChunks", ServerLevel.class, double.class, double.class, double.class, int.class
            );
        }
        catch (ClassNotFoundException | NoSuchMethodException e) {
            Helper.log("Cubism seam chunks at a position are not available: " + e);
        }
    }
    
    private static void initClient() {
        if (clientChecked) {
            return;
        }
        clientChecked = true;
        try {
            Class<?> compatClass = Class.forName(CLIENT_COMPAT_CLASS);
            onClientLevelChanged = compatClass.getMethod("onClientLevelChanged", ClientLevel.class);
            onClientViewCenter = compatClass.getMethod("onViewCenter", int.class, int.class);
            onClientViewRadius = compatClass.getMethod("onViewRadius", int.class);
            onClientChunkPacket = compatClass.getMethod("onChunkPacket", ClientLevel.class, int.class, int.class);
            onClientChunkUnloaded = compatClass.getMethod("onChunkUnloaded", ClientLevel.class, int.class, int.class);
            clientAvailable = true;
        }
        catch (ClassNotFoundException | NoSuchMethodException e) {
            Helper.log("Cubism is present but its client compat is not available: " + e);
        }
    }
    
    @Nullable
    public static BlockPos mapPosition(BlockPos from, ServerLevel fromWorld, ServerLevel toWorld) {
        if (!IPPlatform.get().isModLoaded("cubism")) {
            return null;
        }
        init();
        if (!available) {
            return null;
        }
        try {
            return (BlockPos) mapPortalPosition.invoke(null, fromWorld, toWorld, from);
        }
        catch (ReflectiveOperationException e) {
            available = false;
            Helper.log("Cubism portal mapping failed: " + e);
            return null;
        }
    }
    
    /**
     * Packed chunk positions of the neighbor faces that the player sees across the seams of the cube, each
     * followed by its distance in chunks in cube space, or an empty array.
     */
    public static long[] collectSeamChunks(ServerPlayer player, int viewDistance) {
        if (!IPPlatform.get().isModLoaded("cubism")) {
            return NO_CHUNKS;
        }
        init();
        if (!available) {
            return NO_CHUNKS;
        }
        try {
            return (long[]) collectSeamChunks.invoke(null, player, viewDistance);
        }
        catch (ReflectiveOperationException e) {
            available = false;
            Helper.log("Cubism seam chunk collection failed: " + e);
            return NO_CHUNKS;
        }
    }
    
    /**
     * Packed chunk positions of the neighbor faces seen across the seams around a position in the given
     * level, each followed by its distance in chunks, or an empty array.
     */
    public static long[] collectSeamChunksInLevel(
        ServerLevel level, double x, double y, double z, int viewDistance
    ) {
        if (!IPPlatform.get().isModLoaded("cubism")) {
            return NO_CHUNKS;
        }
        init();
        if (collectSeamChunksAt == null) {
            return NO_CHUNKS;
        }
        try {
            return (long[]) collectSeamChunksAt.invoke(null, level, x, y, z, viewDistance);
        }
        catch (ReflectiveOperationException e) {
            collectSeamChunksAt = null;
            Helper.log("Cubism seam chunk collection at a position failed: " + e);
            return NO_CHUNKS;
        }
    }
    
    public static void onClientLevelChanged(ClientLevel level) {
        if (!IPPlatform.get().isModLoaded("cubism")) {
            return;
        }
        initClient();
        if (!clientAvailable) {
            return;
        }
        try {
            onClientLevelChanged.invoke(null, level);
        }
        catch (ReflectiveOperationException e) {
            clientAvailable = false;
            Helper.log("Cubism client level change hook failed: " + e);
        }
    }
    
    public static void onClientViewCenter(int x, int z) {
        if (!IPPlatform.get().isModLoaded("cubism")) {
            return;
        }
        initClient();
        if (!clientAvailable) {
            return;
        }
        try {
            onClientViewCenter.invoke(null, x, z);
        }
        catch (ReflectiveOperationException e) {
            clientAvailable = false;
            Helper.log("Cubism client view center hook failed: " + e);
        }
    }
    
    public static void onClientViewRadius(int radius) {
        if (!IPPlatform.get().isModLoaded("cubism")) {
            return;
        }
        initClient();
        if (!clientAvailable) {
            return;
        }
        try {
            onClientViewRadius.invoke(null, radius);
        }
        catch (ReflectiveOperationException e) {
            clientAvailable = false;
            Helper.log("Cubism client view radius hook failed: " + e);
        }
    }
    
    public static void onClientChunkPacket(ClientLevel level, int chunkX, int chunkZ) {
        if (!IPPlatform.get().isModLoaded("cubism")) {
            return;
        }
        initClient();
        if (!clientAvailable) {
            return;
        }
        try {
            onClientChunkPacket.invoke(null, level, chunkX, chunkZ);
        }
        catch (ReflectiveOperationException e) {
            clientAvailable = false;
            Helper.log("Cubism client chunk packet hook failed: " + e);
        }
    }
    
    public static void onClientChunkUnloaded(ClientLevel level, int chunkX, int chunkZ) {
        if (!IPPlatform.get().isModLoaded("cubism")) {
            return;
        }
        initClient();
        if (!clientAvailable) {
            return;
        }
        try {
            onClientChunkUnloaded.invoke(null, level, chunkX, chunkZ);
        }
        catch (ReflectiveOperationException e) {
            clientAvailable = false;
            Helper.log("Cubism client chunk unload hook failed: " + e);
        }
    }
}
