package qouteall.imm_ptl.core;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound.ResolvedPortalSound;
import qouteall.imm_ptl.core.teleportation.CrossPortalSound.SoundPortalCandidate;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrossPortalSoundTest {

    @Test
    void blockBreakAndBlockHitSoundsRemainAudibleAtRealisticDistances() {
        // Block-break sound (volume = 1.0f, soundRadius = 16.0)
        assertEquals(16.0, CrossPortalSound.computeSoundRadius(1.0f), 1e-6);
        assertEquals(0.75f, CrossPortalSound.computeVolumeAtPortal(1.0f, 4.0, 4.0, 16.0), 1e-6f);
        assertEquals(0.625f, CrossPortalSound.computeVolumeAtPortal(1.0f, 6.0, 6.0, 16.0), 1e-6f);

        // Changing dExit while staying within soundRadius must NOT double-attenuate volumeAtPortal
        // because OpenAL applies its own rolloff from soundExitPortalPoint to the listener.
        float volNearExit = CrossPortalSound.computeVolumeAtPortal(1.0f, 2.0, 2.0, 16.0);
        float volFarExit = CrossPortalSound.computeVolumeAtPortal(1.0f, 2.0, 10.0, 16.0);
        assertEquals(0.875f, volNearExit, 1e-6f);
        assertEquals(volNearExit, volFarExit, 1e-6f);

        // Block-hit / mining sound (stone: (1.0 + 1.0) / 8.0 = 0.25f, soundRadius = 16.0).
        // Previously 0.25f - dEnter / 16f hit zero at just 4 blocks; now it stays audible.
        assertEquals(16.0, CrossPortalSound.computeSoundRadius(0.25f), 1e-6);
        float hitAt4Blocks = CrossPortalSound.computeVolumeAtPortal(0.25f, 4.0, 2.0, 16.0);
        assertEquals(0.1875f, hitAt4Blocks, 1e-6f);
        assertTrue(hitAt4Blocks > 0.0f);

        float hitAt8Blocks = CrossPortalSound.computeVolumeAtPortal(0.25f, 8.0, 4.0, 16.0);
        assertEquals(0.125f, hitAt8Blocks, 1e-6f);
        assertTrue(hitAt8Blocks > 0.0f);

        // Loud sound scales radius up to MAX_SOUND_RADIUS (64.0)
        assertEquals(64.0, CrossPortalSound.computeSoundRadius(4.0f), 1e-6);
        assertEquals(64.0, CrossPortalSound.computeSoundRadius(10.0f), 1e-6);
        assertEquals(2.75f, CrossPortalSound.computeVolumeAtPortal(4.0f, 20.0, 20.0, 64.0), 1e-6f);

        // Zero or negative volume is always silent
        assertEquals(0.0f, CrossPortalSound.computeVolumeAtPortal(0.0f, 1.0, 1.0, 16.0), 1e-6f);
        assertEquals(0.0f, CrossPortalSound.computeVolumeAtPortal(-0.5f, 1.0, 1.0, 16.0), 1e-6f);
    }

    @Test
    void combinedDistanceCullsSoundsAtAndBeyondSoundRadius() {
        double radius = CrossPortalSound.computeSoundRadius(1.0f);
        assertEquals(16.0, radius, 1e-6);

        // Strict inequality: dEnter + dExit < soundRadius
        assertTrue(CrossPortalSound.isWithinSoundRange(7.9, 8.0, radius));
        assertFalse(CrossPortalSound.isWithinSoundRange(8.0, 8.0, radius));
        assertFalse(CrossPortalSound.isWithinSoundRange(10.0, 7.0, radius));
        assertFalse(CrossPortalSound.isWithinSoundRange(-1.0, 2.0, radius));
        assertFalse(CrossPortalSound.isWithinSoundRange(2.0, -1.0, radius));

        assertEquals(0.0f, CrossPortalSound.computeVolumeAtPortal(1.0f, 8.0, 8.0, radius), 1e-6f);
        assertEquals(0.0f, CrossPortalSound.computeVolumeAtPortal(1.0f, 10.0, 7.0, radius), 1e-6f);

        // Sound right at portal entry, player nearly at max range
        assertEquals(1.0f, CrossPortalSound.computeVolumeAtPortal(1.0f, 0.0, 15.5, radius), 1e-6f);

        // End-to-end candidate evaluation with 3D coordinates
        SoundPortalCandidate candidate = new SoundPortalCandidate(
            new Vec3(100.0, 64.0, 0.0),
            new Vec3(0.0, 64.0, 0.0)
        );
        // dEnter = 6, dExit = 6 -> combined 12 < 16 (audible)
        ResolvedPortalSound inRange = CrossPortalSound.evaluateCandidate(
            candidate,
            new Vec3(100.0, 64.0, 6.0),
            new Vec3(0.0, 64.0, -6.0),
            1.0f
        );
        assertNotNull(inRange);
        assertEquals(6.0, inRange.dEnter(), 1e-6);
        assertEquals(6.0, inRange.dExit(), 1e-6);
        assertEquals(0.625f, inRange.volumeAtPortal(), 1e-6f);
        assertEquals(new Vec3(0.0, 64.0, 0.0), inRange.exitPoint());

        // dEnter = 10, dExit = 6 -> combined 16 == 16 (culled)
        assertNull(CrossPortalSound.evaluateCandidate(
            candidate,
            new Vec3(100.0, 64.0, 10.0),
            new Vec3(0.0, 64.0, -6.0),
            1.0f
        ));

        // dEnter = 10, dExit = 8 -> combined 18 > 16 (culled)
        assertNull(CrossPortalSound.evaluateCandidate(
            candidate,
            new Vec3(100.0, 64.0, 10.0),
            new Vec3(0.0, 64.0, -8.0),
            1.0f
        ));
    }

    @Test
    void oneWayPortalFallbackResolvesWhenNoReversePortalInRange() {
        Vec3 soundPos = new Vec3(1000.0, 65.0, 4.0);
        Vec3 playerEyePos = new Vec3(0.0, 65.0, -3.0);

        // Scenario A: Reverse portal in soundWorld is in range -> preferred, fallback supplier NOT invoked
        SoundPortalCandidate reverseCandidate = new SoundPortalCandidate(
            new Vec3(1000.0, 65.0, 0.0),
            new Vec3(0.0, 65.0, 0.0)
        );
        AtomicBoolean fallbackInvoked = new AtomicBoolean(false);
        ResolvedPortalSound primaryResult = CrossPortalSound.resolveBestPortalSound(
            List.of(reverseCandidate),
            () -> {
                fallbackInvoked.set(true);
                return List.of();
            },
            soundPos,
            playerEyePos,
            0.25f
        );
        assertNotNull(primaryResult);
        assertFalse(fallbackInvoked.get(), "One-way fallback should not run when an in-range reverse portal exists");
        assertEquals(0.1875f, primaryResult.volumeAtPortal(), 1e-6f);

        // Scenario B: No reverse portal in soundWorld -> one-way portal in player's world pointing to soundWorld
        // One-way portal sits at (0, 64, 0) in player world (clamped X in [-1, 1], Y in [63, 66], Z = 0),
        // mapping +1000 along X into soundWorld.
        SoundPortalCandidate oneWayCandidate = CrossPortalSound.candidateFromOneWayTransform(
            soundPos,
            p -> p.subtract(1000.0, 0.0, 0.0),
            p -> new Vec3(
                Math.max(-1.0, Math.min(1.0, p.x)),
                Math.max(63.0, Math.min(66.0, p.y)),
                0.0
            ),
            p -> p.add(1000.0, 0.0, 0.0)
        );
        assertEquals(new Vec3(1000.0, 65.0, 0.0), oneWayCandidate.soundEnterPortalPoint());
        assertEquals(new Vec3(0.0, 65.0, 0.0), oneWayCandidate.soundExitPortalPoint());

        AtomicBoolean oneWayQueried = new AtomicBoolean(false);
        ResolvedPortalSound fallbackResult = CrossPortalSound.resolveBestPortalSound(
            List.of(),
            () -> {
                oneWayQueried.set(true);
                return List.of(oneWayCandidate);
            },
            soundPos,
            playerEyePos,
            0.25f
        );
        assertTrue(oneWayQueried.get(), "One-way fallback must be queried when no reverse portal exists");
        assertNotNull(fallbackResult);
        assertEquals(new Vec3(0.0, 65.0, 0.0), fallbackResult.exitPoint());
        assertEquals(4.0, fallbackResult.dEnter(), 1e-6);
        assertEquals(3.0, fallbackResult.dExit(), 1e-6);
        assertEquals(0.1875f, fallbackResult.volumeAtPortal(), 1e-6f);

        // Scenario C: Reverse portal exists in soundWorld but is out of combined range -> falls back to one-way portal
        SoundPortalCandidate farReversePortal = new SoundPortalCandidate(
            new Vec3(1000.0, 65.0, 20.0),
            new Vec3(0.0, 65.0, 20.0)
        );
        ResolvedPortalSound fallbackAfterOutOfRange = CrossPortalSound.resolveBestPortalSound(
            List.of(farReversePortal),
            () -> List.of(oneWayCandidate),
            soundPos,
            playerEyePos,
            1.0f
        );
        assertNotNull(fallbackAfterOutOfRange);
        assertEquals(new Vec3(0.0, 65.0, 0.0), fallbackAfterOutOfRange.exitPoint());
        assertEquals(0.75f, fallbackAfterOutOfRange.volumeAtPortal(), 1e-6f);

        // Scenario D: Multiple in-range candidates -> chooses shortest total acoustic distance (dEnter + dExit)
        SoundPortalCandidate fartherPortal = new SoundPortalCandidate(
            new Vec3(1000.0, 65.0, -2.0), // dEnter = 6
            new Vec3(0.0, 65.0, -2.0)     // dExit = 1 -> total = 7
        );
        SoundPortalCandidate closerPortal = new SoundPortalCandidate(
            new Vec3(1000.0, 65.0, 3.0),  // dEnter = 1
            new Vec3(0.0, 65.0, -2.0)     // dExit = 1 -> total = 2
        );
        ResolvedPortalSound best = CrossPortalSound.selectBestCandidate(
            List.of(fartherPortal, closerPortal),
            soundPos,
            playerEyePos,
            1.0f
        );
        assertNotNull(best);
        assertEquals(2.0, best.totalDistance(), 1e-6);

        // Scenario E: Scaled one-way portal (2x scale from player origin (0,0,0) to sound dest (500,0,0))
        SoundPortalCandidate scaledOneWay = CrossPortalSound.candidateFromOneWayTransform(
            new Vec3(500.0, 2.0, 6.0),
            p -> p.subtract(500.0, 0.0, 0.0).scale(0.5),
            p -> new Vec3(0.0, Math.max(-2.0, Math.min(2.0, p.y)), 0.0),
            p -> p.scale(2.0).add(500.0, 0.0, 0.0)
        );
        assertEquals(new Vec3(0.0, 1.0, 0.0), scaledOneWay.soundExitPortalPoint());
        assertEquals(new Vec3(500.0, 2.0, 0.0), scaledOneWay.soundEnterPortalPoint());

        // Scenario F: Neither primary nor fallback in range -> returns null
        assertNull(CrossPortalSound.resolveBestPortalSound(
            List.of(farReversePortal),
            () -> List.of(farReversePortal),
            soundPos,
            playerEyePos,
            1.0f
        ));
    }

    @Test
    void mixinClientLevelSoundBytecodeContractsMatchLiveClientLevel() throws IOException {
        // Verify MixinClientLevel_Sound is registered in imm_ptl.mixins.json
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("imm_ptl.mixins.json")) {
            assertNotNull(in, "imm_ptl.mixins.json not found on classpath");
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(
                json.contains("\"client.sound.MixinClientLevel_Sound\""),
                "MixinClientLevel_Sound must be registered in imm_ptl.mixins.json"
            );
        }

        ClassNode mixinNode = readClassNode(
            "qouteall/imm_ptl/core/mixin/client/sound/MixinClientLevel_Sound.class"
        );
        Map<String, Object> mixinAnn = getAnnotationValues(
            mixinNode.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;"
        );
        assertNotNull(mixinAnn, "@Mixin annotation missing on MixinClientLevel_Sound");
        assertEquals(
            List.of(Type.getObjectType("net/minecraft/client/multiplayer/ClientLevel")),
            mixinAnn.get("value"),
            "MixinClientLevel_Sound must target net.minecraft.client.multiplayer.ClientLevel"
        );

        ClassNode clientLevelNode = readClassNode(
            "net/minecraft/client/multiplayer/ClientLevel.class"
        );
        Set<String> liveClientLevelMethods = new HashSet<>();
        for (MethodNode m : clientLevelNode.methods) {
            liveClientLevelMethods.add(m.name + m.desc);
        }

        Set<String> hookedTargets = new HashSet<>();
        for (MethodNode m : mixinNode.methods) {
            Map<String, Object> injectAnn = getAnnotationValues(
                m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/injection/Inject;"
            );
            if (injectAnn == null) {
                continue;
            }
            assertEquals(
                Boolean.TRUE,
                injectAnn.get("cancellable"),
                "@Inject on " + m.name + " must be cancellable"
            );
            @SuppressWarnings("unchecked")
            List<String> targets = (List<String>) injectAnn.get("method");
            assertNotNull(targets, "@Inject method target missing on " + m.name);
            assertFalse(targets.isEmpty(), "@Inject method target list empty on " + m.name);

            for (String rawTarget : targets) {
                String normalized = stripOwnerPrefix(rawTarget);
                int parenIdx = normalized.indexOf('(');
                assertTrue(
                    parenIdx > 0,
                    "Expected explicit method descriptor on @Inject in MixinClientLevel_Sound." + m.name
                        + ", got: " + rawTarget
                );
                assertTrue(
                    liveClientLevelMethods.contains(normalized),
                    "Hooked method " + normalized + " (from MixinClientLevel_Sound." + m.name
                        + ") does not exist on live MC 26.3 ClientLevel.class"
                );
                hookedTargets.add(normalized);
            }
        }

        Set<String> expectedTargets = Set.of(
            "playSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZJ)V",
            "playBreakingSound(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V",
            "playLocalSound(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FF)V",
            "playSeededSound(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V"
        );

        for (String expected : expectedTargets) {
            assertTrue(
                liveClientLevelMethods.contains(expected),
                "Expected MC 26.3 ClientLevel method missing: " + expected
            );
            assertTrue(
                hookedTargets.contains(expected),
                "MixinClientLevel_Sound must hook ClientLevel." + expected
            );
        }
        assertEquals(expectedTargets, hookedTargets);
    }

    private static String stripOwnerPrefix(String target) {
        int semiIdx = target.indexOf(';');
        if (target.startsWith("L") && semiIdx > 0 && semiIdx < target.indexOf('(')) {
            return target.substring(semiIdx + 1);
        }
        return target;
    }

    private static ClassNode readClassNode(String resourcePath) throws IOException {
        try (InputStream in = CrossPortalSoundTest.class.getClassLoader().getResourceAsStream(resourcePath)) {
            assertNotNull(in, "Compiled class not found on classpath: " + resourcePath);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static Map<String, Object> getAnnotationValues(List<AnnotationNode> annotations, String desc) {
        if (annotations == null) {
            return null;
        }
        for (AnnotationNode ann : annotations) {
            if (ann.desc.equals(desc)) {
                Map<String, Object> map = new HashMap<>();
                if (ann.values != null) {
                    for (int i = 0; i + 1 < ann.values.size(); i += 2) {
                        map.put((String) ann.values.get(i), ann.values.get(i + 1));
                    }
                }
                return map;
            }
        }
        return null;
    }
}
