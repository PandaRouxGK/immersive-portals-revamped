/*
 * Immersive Portals Revamped - reconstructed and modified file.
 * Original: Immersive Aeronautics 1.1.4 by ItsSoBread (Apache License 2.0), a derivative of
 * Immersive Portals for NeoForge (iPortalTeam; Apache License 2.0). Rebuilt as source from the
 * binary release and modified for Immersive Portals Revamped, 2026. This project's changes are
 * licensed under the PolyForm Shield License 1.0.0; the original code stays under the Apache
 * License 2.0. See NOTICE.
 *
 * M1 port to our Fabric 26.4.1 base: one-step move (serialize, remove, reload in the destination).
 * No Create glue, no Pym scaling, no ropes/balloons/wires, no ipa_rapier.
 */
package qouteall.imm_ptl.core.compat.sable_integration;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelData;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer;
import dev.ryanhcode.sable.util.SableNBTUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.slf4j.Logger;

import java.util.BitSet;

public final class IPSableBridge {
    private static final Logger LOGGER = LogUtils.getLogger();

    private IPSableBridge() {
    }

    public static AABB worldAabb(SubLevel sub) {
        BoundingBox3dc bounds = sub.boundingBox();
        return new AABB(bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ());
    }

    /**
     * Moves a ship to dstLevel at destPos with its orientation premultiplied by rotation (null: unchanged).
     * The ship arrives at rest. Returns null when the move is refused or fails; the ship is then restored
     * in the source level when possible.
     */
    public static @Nullable Moved moveThroughPortal(
        ServerSubLevel sub, ServerLevel srcLevel, ServerLevel dstLevel, Vec3 destPos, @Nullable Quaterniond rotation
    ) {
        return moveThroughPortal(sub, srcLevel, dstLevel, destPos, rotation, null);
    }

    /**
     * Moves a ship to dstLevel at destPos with its orientation premultiplied by rotation (null: unchanged).
     * When {@code carried} is not null the ship is reloaded with that velocity (a straddle hand-off: the
     * velocity was mapped through the portal by the caller); otherwise it arrives at rest.
     * Returns null when the move is refused or fails; the ship is then restored in the source level when possible.
     */
    public static @Nullable Moved moveThroughPortal(
        ServerSubLevel sub, ServerLevel srcLevel, ServerLevel dstLevel, Vec3 destPos, @Nullable Quaterniond rotation,
        @Nullable Velocity carried
    ) {
        ServerSubLevelContainer srcContainer = SubLevelContainer.getContainer(srcLevel);
        ServerSubLevelContainer dstContainer = SubLevelContainer.getContainer(dstLevel);
        String refusal = whyNotMovable(sub, srcLevel, dstLevel);
        if (refusal != null) {
            LOGGER.warn("[IPShipPortal] ship {} cannot move to {}: {}; it stays where it is",
                sub.getUniqueId(), dstLevel.dimension().identifier(), refusal);
            return null;
        }
        if (srcContainer == null || dstContainer == null) {
            LOGGER.warn("[IPShipPortal] missing container src={} dst={}", srcContainer, dstContainer);
            return null;
        }

        SubLevelData data = SubLevelSerializer.toData(sub, java.util.List.of());
        CompoundTag fullTag = data.fullTag();
        CompoundTag preEditCopy = fullTag.copy();
        CompoundTag poseTag = fullTag.getCompoundOrEmpty("pose");
        Pose3d pose = SableNBTUtils.readPose3d(poseTag);
        pose.position().set(destPos.x, destPos.y, destPos.z);
        if (rotation != null) {
            pose.orientation().premul(rotation);
        }
        fullTag.put("pose", SableNBTUtils.writePose3d(pose));
        if (carried == null) {
            // Arrive at rest (the tag's saved velocities are reapplied on load by Sable).
            fullTag.remove("linear_velocity");
            fullTag.remove("angular_velocity");
        } else {
            fullTag.put("linear_velocity", SableNBTUtils.writeVector3d(new Vector3d(carried.linear())));
            fullTag.put("angular_velocity", SableNBTUtils.writeVector3d(new Vector3d(carried.angular())));
        }

        IPShipPortalJournal.write(
            srcLevel.getServer(), data.uuid(), srcLevel.dimension().identifier(), dstLevel.dimension().identifier(),
            srcLevel.getMinY(), data
        );
        srcContainer.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);

        Loaded loaded;
        try {
            loaded = tryLoad(srcLevel.getMinY(), dstLevel, dstContainer, data, dstLevel == srcLevel);
        } catch (RuntimeException e) {
            LOGGER.warn("[IPShipPortal] destination load threw for ship {}: {}", data.uuid(), e.toString());
            loaded = null;
        }

        if (loaded != null) {
            if (carried != null) {
                setVelocity(loaded.sub(), carried);
            }
            IPShipPortalJournal.delete(srcLevel.getServer(), data.uuid());
            return new Moved(loaded.sub(), loaded.shift());
        }

        // Restore in the source level from the unedited copy.
        try {
            SubLevelData original = SubLevelSerializer.fromData(preEditCopy);
            if (original != null) {
                ServerSubLevel restored = SubLevelSerializer.fullyLoad(srcLevel, original);
                if (restored != null) {
                    LOGGER.info("[IPShipPortal] ship {} restored in {}", data.uuid(), srcLevel.dimension().identifier());
                    IPShipPortalJournal.delete(srcLevel.getServer(), data.uuid());
                    return null;
                }
            }
        } catch (Throwable e) {
            LOGGER.error("[IPShipPortal] source restore failed for ship {}", data.uuid(), e);
        }
        return null;
    }

    /** Reloads a serialized sub-level in a destination container, rewriting plot and section coordinates. */
    public static @Nullable Loaded reloadInDestination(
        int srcMinY, ServerLevel dstLevel, ServerSubLevelContainer dstContainer, SubLevelData data
    ) {
        return tryLoad(srcMinY, dstLevel, dstContainer, data, false);
    }

    /** A velocity mapped through a portal, used to carry a ship's motion across a straddle hand-off. */
    public record Velocity(Vector3dc linear, Vector3dc angular) {
    }

    private static void setVelocity(ServerSubLevel sub, Velocity velocity) {
        try {
            RigidBodyHandle body = RigidBodyHandle.of(sub);
            if (body == null) {
                return;
            }
            Vector3d linear = body.getLinearVelocity(new Vector3d());
            Vector3d angular = body.getAngularVelocity(new Vector3d());
            body.addLinearAndAngularVelocity(
                new Vector3d(velocity.linear()).sub(linear), new Vector3d(velocity.angular()).sub(angular)
            );
        } catch (Throwable e) {
            LOGGER.warn("[IPShipPortal] could not carry the ship's velocity through the portal: {}", e.toString());
        }
    }

    public static @Nullable String whyNotMovable(ServerSubLevel sub, ServerLevel srcLevel, ServerLevel dstLevel) {
        ServerSubLevelContainer srcContainer = SubLevelContainer.getContainer(srcLevel);
        ServerSubLevelContainer dstContainer = SubLevelContainer.getContainer(dstLevel);
        if (srcContainer == null || dstContainer == null) {
            return "no ship container in " + (srcContainer == null ? srcLevel : dstLevel).dimension().identifier();
        }
        BoundingBox3ic bounds = sub.getPlot().getBoundingBox();
        if (!bounds.equals(BoundingBox3i.EMPTY)) {
            int srcMinBuildHeight = srcLevel.getMinY();
            int usedSections = ((bounds.maxY() - srcMinBuildHeight) >> 4) - ((bounds.minY() - srcMinBuildHeight) >> 4);
            if (usedSections >= dstLevel.getSectionsCount()) {
                return "it is too tall for " + dstLevel.dimension().identifier();
            }
        }
        int plotX = sub.getPlot().plotPos.x() - srcContainer.getOrigin().x;
        int plotZ = sub.getPlot().plotPos.z() - srcContainer.getOrigin().y;
        if (findFreePlot(dstContainer, plotX, plotZ) == null) {
            return "the ship container of " + dstLevel.dimension().identifier() + " has no free plot";
        }
        return null;
    }

    private static @Nullable Loaded tryLoad(
        int srcMinBuildHeight, ServerLevel dstLevel, ServerSubLevelContainer dstContainer,
        SubLevelData data, boolean otherPlot
    ) {
        CompoundTag fullTag = data.fullTag();
        CompoundTag plotTag = fullTag.getCompoundOrEmpty("plot");
        int oldPlotX = plotTag.getIntOr("plot_x", 0);
        int oldPlotZ = plotTag.getIntOr("plot_z", 0);

        int[] usedSections = usedSectionIndexRange(plotTag);
        int dstSectionCount = dstLevel.getSectionsCount();
        if (usedSections != null && usedSections[1] - usedSections[0] >= dstSectionCount) {
            LOGGER.warn("[IPShipPortal] ship {} is too tall for {}; move aborted", data.uuid(), dstLevel.dimension().identifier());
            return null;
        }

        int[] freePlot = otherPlot ? findFreePlotOtherThan(dstContainer, oldPlotX, oldPlotZ)
            : findFreePlot(dstContainer, oldPlotX, oldPlotZ);
        if (freePlot == null) {
            LOGGER.warn("[IPShipPortal] destination container has no free plot; move aborted for {}", data.uuid());
            return null;
        }

        int logRegionSize = dstContainer.getLogPlotSize() + 4;
        int shiftX = freePlot[0] - oldPlotX << logRegionSize;
        int shiftZ = freePlot[1] - oldPlotZ << logRegionSize;

        int dstMinBuildHeight = dstLevel.getMinY();
        int sectionShift = (srcMinBuildHeight - dstMinBuildHeight) >> 4;
        if (usedSections != null) {
            if (usedSections[0] + sectionShift < 0) {
                sectionShift = -usedSections[0];
            }
            if (usedSections[1] + sectionShift >= dstSectionCount) {
                sectionShift = dstSectionCount - 1 - usedSections[1];
            }
        }
        int shiftY = (dstMinBuildHeight - srcMinBuildHeight) + (sectionShift << 4);

        if (shiftX != 0 || shiftZ != 0) {
            plotTag.putInt("plot_x", freePlot[0]);
            plotTag.putInt("plot_z", freePlot[1]);
        }
        if (sectionShift != 0) {
            rekeySections(plotTag, sectionShift);
        }
        keySectionsForDestination(plotTag, dstLevel);
        if (shiftX != 0 || shiftY != 0 || shiftZ != 0) {
            offsetPlotCoordinates(plotTag, shiftX, shiftY, shiftZ);
            Pose3d pose = SableNBTUtils.readPose3d(fullTag.getCompoundOrEmpty("pose"));
            pose.rotationPoint().add(shiftX, shiftY, shiftZ);
            fullTag.put("pose", SableNBTUtils.writePose3d(pose));
        }
        refreshWorldBounds(fullTag);

        SubLevelData edited = SubLevelSerializer.fromData(fullTag);
        if (edited == null) {
            LOGGER.warn("[IPShipPortal] edited ship data for {} failed to parse; move aborted", data.uuid());
            return null;
        }

        LOGGER.info(
            "[IPShipPortal] loading ship {} into {}: plot ({},{}) -> ({},{}), section shift {}, block shift ({}, {}, {})",
            data.uuid(), dstLevel.dimension().identifier(), oldPlotX, oldPlotZ, freePlot[0], freePlot[1],
            sectionShift, shiftX, shiftY, shiftZ
        );
        ServerSubLevel loaded = SubLevelSerializer.fullyLoad(dstLevel, edited);
        if (loaded == null) {
            return null;
        }
        return new Loaded(loaded, new BlockPos(shiftX, shiftY, shiftZ));
    }

    private static int @Nullable [] usedSectionIndexRange(CompoundTag plotTag) {
        CompoundTag chunks = plotTag.getCompoundOrEmpty("chunks");
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (String chunkKey : chunks.keySet()) {
            CompoundTag sections = chunks.getCompoundOrEmpty(chunkKey).getCompoundOrEmpty("sections");
            for (String sectionKey : sections.keySet()) {
                int index;
                try {
                    index = Integer.parseInt(sectionKey);
                } catch (NumberFormatException e) {
                    continue;
                }
                min = Math.min(min, index);
                max = Math.max(max, index);
            }
        }
        return min == Integer.MAX_VALUE ? null : new int[]{min, max};
    }

    private static void rekeySections(CompoundTag plotTag, int sectionShift) {
        CompoundTag chunks = plotTag.getCompoundOrEmpty("chunks");
        for (String chunkKey : chunks.keySet()) {
            CompoundTag chunk = chunks.getCompoundOrEmpty(chunkKey);
            CompoundTag sections = chunk.getCompoundOrEmpty("sections");
            CompoundTag rekeyed = new CompoundTag();
            for (String sectionKey : sections.keySet()) {
                String newKey;
                try {
                    newKey = String.valueOf(Integer.parseInt(sectionKey) + sectionShift);
                } catch (NumberFormatException e) {
                    newKey = sectionKey;
                }
                rekeyed.put(newKey, sections.get(sectionKey));
            }
            chunk.put("sections", rekeyed);
        }
    }

    private static void keySectionsForDestination(CompoundTag plotTag, ServerLevel dstLevel) {
        if (!plotTag.contains("min_section_y")) {
            return;
        }
        plotTag.putInt("min_section_y", dstLevel.getMinSectionY());
    }

    private static void refreshWorldBounds(CompoundTag fullTag) {
        if (!fullTag.contains("world_bounds")) {
            return;
        }
        BoundingBox3d old = SableNBTUtils.readBoundingBox(fullTag.getCompoundOrEmpty("world_bounds"));
        Pose3d pose = SableNBTUtils.readPose3d(fullTag.getCompoundOrEmpty("pose"));
        double halfDiagonal = 0.5 * Math.sqrt(
            (old.maxX - old.minX) * (old.maxX - old.minX)
                + (old.maxY - old.minY) * (old.maxY - old.minY)
                + (old.maxZ - old.minZ) * (old.maxZ - old.minZ)
        ) + 1.0;
        Vector3d c = pose.position();
        fullTag.put("world_bounds", SableNBTUtils.writeBoundingBox(new BoundingBox3d(
            c.x - halfDiagonal, c.y - halfDiagonal, c.z - halfDiagonal,
            c.x + halfDiagonal, c.y + halfDiagonal, c.z + halfDiagonal
        )));
    }

    private static void offsetPlotCoordinates(CompoundTag plotTag, int dx, int dy, int dz) {
        CompoundTag chunks = plotTag.getCompoundOrEmpty("chunks");
        for (String chunkKey : chunks.keySet()) {
            CompoundTag chunk = chunks.getCompoundOrEmpty(chunkKey);
            offsetCoordinateList(chunk.getListOrEmpty("block_entities"), dx, dy, dz);
            offsetCoordinateList(chunk.getListOrEmpty("block_ticks"), dx, dy, dz);
            offsetCoordinateList(chunk.getListOrEmpty("fluid_ticks"), dx, dy, dz);
        }
    }

    private static void offsetCoordinateList(ListTag list, int dx, int dy, int dz) {
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i).orElseGet(CompoundTag::new);
            if (entry.contains("x")) {
                entry.putInt("x", entry.getIntOr("x", 0) + dx);
            }
            if (entry.contains("y")) {
                entry.putInt("y", entry.getIntOr("y", 0) + dy);
            }
            if (entry.contains("z")) {
                entry.putInt("z", entry.getIntOr("z", 0) + dz);
            }
            if (entry.contains("Controller")) {
                int[] controller = entry.getIntArray("Controller").orElse(new int[0]);
                if (controller.length == 3) {
                    entry.putIntArray("Controller", new int[]{controller[0] + dx, controller[1] + dy, controller[2] + dz});
                }
            }
        }
    }

    private static int[] findFreePlot(ServerSubLevelContainer container, int preferredX, int preferredZ) {
        BitSet occupancy = container.getOccupancy();
        int sideLength = 1 << container.getLogSideLength();
        if (isPlotFree(container, occupancy, sideLength, preferredX, preferredZ)) {
            return new int[]{preferredX, preferredZ};
        }
        for (int z = 0; z < sideLength; z++) {
            for (int x = 0; x < sideLength; x++) {
                if (isPlotFree(container, occupancy, sideLength, x, z)) {
                    return new int[]{x, z};
                }
            }
        }
        return null;
    }

    private static int @Nullable [] findFreePlotOtherThan(ServerSubLevelContainer container, int avoidX, int avoidZ) {
        BitSet occupancy = container.getOccupancy();
        int sideLength = 1 << container.getLogSideLength();
        for (int z = 0; z < sideLength; z++) {
            for (int x = 0; x < sideLength; x++) {
                if ((x != avoidX || z != avoidZ) && isPlotFree(container, occupancy, sideLength, x, z)) {
                    return new int[]{x, z};
                }
            }
        }
        return null;
    }

    private static boolean isPlotFree(ServerSubLevelContainer container, BitSet occupancy, int sideLength, int x, int z) {
        return x >= 0 && x < sideLength && z >= 0 && z < sideLength && !occupancy.get(container.getIndex(x, z));
    }

    public record Loaded(ServerSubLevel sub, BlockPos shift) {
    }

    /** Result of a successful move: the reloaded ship and the plot shift applied to its block coordinates. */
    public record Moved(ServerSubLevel sub, BlockPos shift) {
    }
}
