package qouteall.imm_ptl.core.teleportation;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

public class CrossPortalSound {
    public static final float VOLUME_RADIUS_MULT = 16f;
    public static final float MIN_SOUND_RADIUS = 16f;
    public static final double MAX_SOUND_RADIUS = 64.0;

    public record SoundPortalCandidate(
        Vec3 soundEnterPortalPoint,
        Vec3 soundExitPortalPoint
    ) {}

    public record ResolvedPortalSound(
        Vec3 exitPoint,
        float volumeAtPortal,
        double dEnter,
        double dExit
    ) {
        public double totalDistance() {
            return dEnter + dExit;
        }
    }

    public static boolean isPlayerWorld(ClientLevel world) {
        if (world == null) {
            return false;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || client.player.level() == null) {
            return false;
        }
        return world.dimension() == client.player.level().dimension();
    }

    public static double computeSoundRadius(float soundVol) {
        return Math.min(MAX_SOUND_RADIUS, Math.max(VOLUME_RADIUS_MULT * soundVol, MIN_SOUND_RADIUS));
    }

    public static boolean isWithinSoundRange(double dEnter, double dExit, double soundRadius) {
        return dEnter >= 0.0 && dExit >= 0.0 && (dEnter + dExit) < soundRadius;
    }

    /**
     * Computes the volume to play at {@code soundExitPortalPoint}. OpenAL applies its own linear
     * distance attenuation for {@code dExit}, so only the pre-portal travel {@code dEnter} is
     * attenuated here, and sounds whose combined path {@code dEnter + dExit >= soundRadius} are culled.
     */
    public static float computeVolumeAtPortal(
        float soundVol, double dEnter, double dExit, double soundRadius
    ) {
        if (soundVol <= 0.0f || soundRadius <= 0.0 || !isWithinSoundRange(dEnter, dExit, soundRadius)) {
            return 0.0f;
        }
        return soundVol * Math.max(0.0f, 1.0f - (float) (dEnter / soundRadius));
    }

    @Nullable
    public static ResolvedPortalSound evaluateCandidate(
        SoundPortalCandidate candidate,
        Vec3 soundPos,
        Vec3 playerEyePos,
        float soundVol
    ) {
        double soundRadius = computeSoundRadius(soundVol);
        double dEnter = candidate.soundEnterPortalPoint().distanceTo(soundPos);
        double dExit = candidate.soundExitPortalPoint().distanceTo(playerEyePos);
        float volumeAtPortal = computeVolumeAtPortal(soundVol, dEnter, dExit, soundRadius);
        if (volumeAtPortal <= 0.0f) {
            return null;
        }
        return new ResolvedPortalSound(candidate.soundExitPortalPoint(), volumeAtPortal, dEnter, dExit);
    }

    @Nullable
    public static ResolvedPortalSound selectBestCandidate(
        Collection<SoundPortalCandidate> candidates,
        Vec3 soundPos,
        Vec3 playerEyePos,
        float soundVol
    ) {
        ResolvedPortalSound best = null;
        for (SoundPortalCandidate candidate : candidates) {
            ResolvedPortalSound resolved = evaluateCandidate(candidate, soundPos, playerEyePos, soundVol);
            if (resolved != null && (best == null || resolved.totalDistance() < best.totalDistance())) {
                best = resolved;
            }
        }
        return best;
    }

    /**
     * Resolves the best cross-portal sound path, preferring portals in {@code soundWorld} that point
     * back to the player's dimension, and falling back to one-way portals in the player's dimension
     * pointing into {@code soundWorld} when no in-range reverse portal exists.
     */
    @Nullable
    public static ResolvedPortalSound resolveBestPortalSound(
        Collection<SoundPortalCandidate> reversePortalsInSoundWorld,
        Supplier<Collection<SoundPortalCandidate>> oneWayPortalsInPlayerWorld,
        Vec3 soundPos,
        Vec3 playerEyePos,
        float soundVol
    ) {
        ResolvedPortalSound primary = selectBestCandidate(
            reversePortalsInSoundWorld, soundPos, playerEyePos, soundVol
        );
        if (primary != null) {
            return primary;
        }
        Collection<SoundPortalCandidate> fallback = oneWayPortalsInPlayerWorld.get();
        if (fallback == null || fallback.isEmpty()) {
            return null;
        }
        return selectBestCandidate(fallback, soundPos, playerEyePos, soundVol);
    }

    public static SoundPortalCandidate candidateFromReversePortal(Portal portal, Vec3 soundPos) {
        Vec3 soundEnterPortalPoint = portal.getNearestPointInPortal(soundPos);
        Vec3 soundExitPortalPoint = portal.transformPoint(soundEnterPortalPoint);
        return new SoundPortalCandidate(soundEnterPortalPoint, soundExitPortalPoint);
    }

    public static SoundPortalCandidate candidateFromOneWayPortal(Portal portal, Vec3 soundPos) {
        return candidateFromOneWayTransform(
            soundPos,
            portal::inverseTransformPoint,
            portal::getNearestPointInPortal,
            portal::transformPoint
        );
    }

    public static SoundPortalCandidate candidateFromOneWayTransform(
        Vec3 soundPos,
        UnaryOperator<Vec3> inverseTransformPoint,
        UnaryOperator<Vec3> nearestPointInOriginPortal,
        UnaryOperator<Vec3> transformPoint
    ) {
        Vec3 soundPosInPlayerSpace = inverseTransformPoint.apply(soundPos);
        Vec3 soundExitPortalPoint = nearestPointInOriginPortal.apply(soundPosInPlayerSpace);
        Vec3 soundEnterPortalPoint = transformPoint.apply(soundExitPortalPoint);
        return new SoundPortalCandidate(soundEnterPortalPoint, soundExitPortalPoint);
    }

    @Nullable
    public static SimpleSoundInstance createCrossPortalSound(
        ClientLevel soundWorld,
        SoundEvent soundEvent,
        SoundSource soundSource,
        Vec3 soundPos,
        float soundVol,
        float soundPitch,
        long seed
    ) {
        Minecraft client = Minecraft.getInstance();

        if (client == null || client.player == null || client.player.level() == null) {
            return null;
        }
        if (soundVol <= 0.0f) {
            return null;
        }

        Profiler.get().push("cross_portal_sound");
        try {
            Level playerLevel = client.player.level();
            ResourceKey<Level> playerDim = playerLevel.dimension();
            ResourceKey<Level> soundWorldDim = soundWorld.dimension();
            Vec3 playerEyePos = client.player.getEyePosition();
            double soundRadius = computeSoundRadius(soundVol);
            double searchRadius = Math.max(IPGlobal.maxNormalPortalRadius, soundRadius);

            List<SoundPortalCandidate> reverseCandidates = IPMcHelper.getNearbyPortalList(
                soundWorld, soundPos, searchRadius,
                portal -> portal.getDestDim() == playerDim
            ).stream().map(
                portal -> candidateFromReversePortal(portal, soundPos)
            ).toList();

            ResolvedPortalSound resolved = resolveBestPortalSound(
                reverseCandidates,
                () -> IPMcHelper.getNearbyPortalList(
                    playerLevel, playerEyePos, searchRadius,
                    portal -> portal.getDestDim() == soundWorldDim
                ).stream().map(
                    portal -> candidateFromOneWayPortal(portal, soundPos)
                ).toList(),
                soundPos,
                playerEyePos,
                soundVol
            );

            if (resolved == null) {
                return null;
            }

            return new SimpleSoundInstance(
                soundEvent,
                soundSource,
                resolved.volumeAtPortal(),
                soundPitch,
                RandomSource.create(seed),
                resolved.exitPoint().x(),
                resolved.exitPoint().y(),
                resolved.exitPoint().z()
            );
        }
        finally {
            Profiler.get().pop();
        }
    }
}
