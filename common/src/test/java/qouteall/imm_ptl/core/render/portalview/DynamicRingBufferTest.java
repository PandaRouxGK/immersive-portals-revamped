package qouteall.imm_ptl.core.render.portalview;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicRingBufferTest {
    private static final class FakeBuffer {
        final String label;
        final int usage;
        final int size;
        int closeCount;

        FakeBuffer(String label, int usage, int size) {
            this.label = label;
            this.usage = usage;
            this.size = size;
        }

        void close() {
            this.closeCount++;
        }
    }

    private static final class FakeFence {
        final long submitIndex;
        int awaitCount;
        int closeCount;

        FakeFence(long submitIndex) {
            this.submitIndex = submitIndex;
        }

        void awaitCompletion(long currentBackendSubmitIndex) {
            if (this.submitIndex == currentBackendSubmitIndex) {
                throw new IllegalStateException("Cannot wait on a fence for the current submit");
            }
            this.awaitCount++;
        }

        void close() {
            this.closeCount++;
        }
    }

    /**
     * Mirrors {@code MixinMappableRingBuffer} + {@code MixinCommandEncoder} using
     * {@link DynamicRingBufferLogic} directly against a strict fake Blaze3D encoder whose
     * {@code currentSubmitIndex} behaves identically to {@code GlCommandEncoder} and
     * {@code VulkanCommandEncoder}.
     */
    private static final class Harness {
        long backendSubmitIndex = 2L;
        final List<FakeBuffer> createdBuffers = new ArrayList<>();
        final List<FakeFence> createdFences = new ArrayList<>();
        final Supplier<String> name;
        final int usage;
        final int size;

        FakeBuffer[] buffers;
        FakeFence[] fences;
        long[] fenceFrames;
        int current;

        Harness(Supplier<String> name, int usage, int size) {
            this.name = name;
            this.usage = usage;
            this.size = size;
            this.buffers = new FakeBuffer[DynamicRingBufferLogic.INITIAL_BUFFER_COUNT];
            this.fences = new FakeFence[DynamicRingBufferLogic.INITIAL_BUFFER_COUNT];
            for (int i = 0; i < this.buffers.length; i++) {
                this.buffers[i] = createBuffer(i);
            }
            this.fenceFrames = DynamicRingBufferLogic.createInitialFenceFrames(this.buffers.length);
        }

        private FakeBuffer createBuffer(int index) {
            FakeBuffer buffer = new FakeBuffer(this.name.get() + " #" + index, this.usage, this.size);
            this.createdBuffers.add(buffer);
            return buffer;
        }

        FakeBuffer currentBuffer() {
            int slot = this.current;
            if (this.fences[slot] != null) {
                long epoch = DynamicRingBufferLogic.currentSubmitEpoch();
                if (DynamicRingBufferLogic.isCurrentSubmitFence(this.fenceFrames[slot], epoch)
                    && DynamicRingBufferLogic.canGrow(this.buffers.length)) {
                    FakeBuffer fresh = createBuffer(this.buffers.length);
                    this.buffers = DynamicRingBufferLogic.insertAt(this.buffers, slot, fresh);
                    this.fences = DynamicRingBufferLogic.insertAt(this.fences, slot, null);
                    this.fenceFrames = DynamicRingBufferLogic.insertAt(
                        this.fenceFrames, slot, DynamicRingBufferLogic.NO_FENCE_FRAME
                    );
                }
            }

            // Vanilla MappableRingBuffer.currentBuffer() body:
            FakeFence fence = this.fences[this.current];
            if (fence != null) {
                fence.awaitCompletion(this.backendSubmitIndex);
                fence.close();
                this.fences[this.current] = null;
            }
            // Mixin @At("RETURN"):
            this.fenceFrames[this.current] = DynamicRingBufferLogic.NO_FENCE_FRAME;
            return this.buffers[this.current];
        }

        void rotate() {
            if (this.fences[this.current] != null) {
                this.fences[this.current].close();
            }
            FakeFence fence = new FakeFence(this.backendSubmitIndex);
            this.createdFences.add(fence);
            this.fences[this.current] = fence;
            this.fenceFrames[this.current] = DynamicRingBufferLogic.currentSubmitEpoch();
            this.current = DynamicRingBufferLogic.nextSlot(this.current, this.buffers.length);
        }

        void submitFrame() {
            this.backendSubmitIndex++;
            DynamicRingBufferLogic.onGpuSubmit();
        }

        void close() {
            for (int i = 0; i < this.buffers.length; i++) {
                if (this.buffers[i] != null) {
                    this.buffers[i].close();
                }
                if (this.fences[i] != null) {
                    this.fences[i].close();
                    this.fences[i] = null;
                }
                this.fenceFrames[i] = DynamicRingBufferLogic.NO_FENCE_FRAME;
            }
        }
    }

    @BeforeEach
    void resetEpoch() {
        DynamicRingBufferLogic.resetSubmitEpochForTest(1L);
    }

    @AfterEach
    void restoreEpoch() {
        DynamicRingBufferLogic.resetSubmitEpochForTest(1L);
    }

    @Test
    void growsDynamicallyWhenRotatedFourOrMoreTimesInSingleFrame() {
        Harness ring = new Harness(() -> "PostPass transparency", 130, 64);

        Set<FakeBuffer> usedThisFrame = new HashSet<>();
        for (int render = 0; render < 6; render++) {
            FakeBuffer mapped = ring.currentBuffer();
            // PostPass and Lightmap call currentBuffer() twice before rotate():
            // the second call must return the same slot without growing.
            FakeBuffer bound = ring.currentBuffer();
            assertSame(mapped, bound);
            assertTrue(usedThisFrame.add(mapped), "Each render in the same frame must get a distinct buffer");
            ring.rotate();
        }

        assertEquals(6, ring.buffers.length);
        assertEquals(6, ring.createdBuffers.size());
        assertEquals("PostPass transparency #3", ring.createdBuffers.get(3).label);
        assertEquals("PostPass transparency #5", ring.createdBuffers.get(5).label);
        assertEquals(130, ring.createdBuffers.get(5).usage);
        assertEquals(64, ring.createdBuffers.get(5).size);

        // Next frame after submit should reuse all 6 slots cleanly without growing further.
        ring.submitFrame();
        Set<FakeBuffer> usedNextFrame = new HashSet<>();
        for (int render = 0; render < 6; render++) {
            FakeBuffer buf = ring.currentBuffer();
            assertTrue(usedNextFrame.add(buf));
            ring.rotate();
        }
        assertEquals(6, ring.buffers.length, "Must not grow again once sized for 6 renders/frame");
        assertEquals(usedThisFrame, usedNextFrame);

        ring.close();
        assertAllClosedOnce(ring);
    }

    @Test
    void doesNotGrowDuringNormalRotationAcrossFrames() {
        Harness ring = new Harness(() -> "PostPass normal", 130, 32);

        for (int frame = 0; frame < 30; frame++) {
            int rendersThisFrame = (frame % 3) + 1; // 1, 2, or 3 renders per frame
            for (int r = 0; r < rendersThisFrame; r++) {
                FakeBuffer a = ring.currentBuffer();
                FakeBuffer b = ring.currentBuffer();
                assertSame(a, b);
                ring.rotate();
            }
            ring.submitFrame();
        }

        assertEquals(DynamicRingBufferLogic.INITIAL_BUFFER_COUNT, ring.buffers.length);
        assertEquals(DynamicRingBufferLogic.INITIAL_BUFFER_COUNT, ring.createdBuffers.size());
        assertTrue(ring.createdFences.stream().anyMatch(f -> f.awaitCount > 0),
            "Previous-frame fences must still be awaited normally");

        ring.close();
        assertAllClosedOnce(ring);
    }

    @Test
    void preservesFifoReuseOrderWhenGrowingMidRing() {
        Harness ring = new Harness(() -> "PostPass mixed", 130, 48);

        // Frame 1: 2 renders -> fences at slots 0 and 1, current == 2.
        FakeBuffer f1r0 = ring.currentBuffer();
        ring.rotate();
        FakeBuffer f1r1 = ring.currentBuffer();
        ring.rotate();
        ring.submitFrame();
        assertEquals(3, ring.buffers.length);

        // Frame 2: 5 renders -> reuses slot 2, 0, 1, then grows twice at current == 2.
        List<FakeBuffer> frame2Order = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            frame2Order.add(ring.currentBuffer());
            ring.rotate();
        }
        assertEquals(5, ring.buffers.length);
        assertSame(f1r0, frame2Order.get(1));
        assertSame(f1r1, frame2Order.get(2));
        assertEquals(5, new HashSet<>(frame2Order).size());
        ring.submitFrame();

        // Frame 3: 5 renders -> must revisit slots in exact FIFO order without allocating.
        List<FakeBuffer> frame3Order = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            frame3Order.add(ring.currentBuffer());
            ring.rotate();
        }
        assertEquals(5, ring.buffers.length);
        assertEquals(frame2Order, frame3Order, "Inserting at current preserves exact FIFO reuse order");

        ring.close();
        assertAllClosedOnce(ring);
    }

    @Test
    void respectsSafetyCapAndNeverAllocatesBeyondMaxBufferCount() {
        Harness ring = new Harness(() -> "Runaway ring", 130, 16);

        for (int i = 0; i < DynamicRingBufferLogic.MAX_BUFFER_COUNT; i++) {
            ring.currentBuffer();
            ring.rotate();
        }
        assertEquals(DynamicRingBufferLogic.MAX_BUFFER_COUNT, ring.buffers.length);
        assertFalse(DynamicRingBufferLogic.canGrow(ring.buffers.length));

        // 33rd use in the same submit stops growing and falls through to the fence guard.
        assertThrows(IllegalStateException.class, ring::currentBuffer);
        assertEquals(DynamicRingBufferLogic.MAX_BUFFER_COUNT, ring.buffers.length);

        ring.close();
        assertAllClosedOnce(ring);
    }

    @Test
    void closeReleasesEveryDynamicallyAllocatedBufferAndFence() {
        Harness ring = new Harness(() -> "Cleanup ring", 130, 64);

        // Grow to 7 slots in frame 1, then partially reuse 2 slots in frame 2 before closing.
        for (int i = 0; i < 7; i++) {
            ring.currentBuffer();
            ring.rotate();
        }
        ring.submitFrame();
        ring.currentBuffer();
        ring.rotate();
        // Also leave current slot with a cleared fence (after currentBuffer() before rotate()).
        ring.currentBuffer();

        assertEquals(7, ring.buffers.length);
        ring.close();
        assertAllClosedOnce(ring);
    }

    @Test
    void minecraftClassesMatchMixinContract() throws Exception {
        ClassNode ringNode = readClassNode("net/minecraft/client/renderer/MappableRingBuffer.class");
        Map<String, String> ringFields = new HashMap<>();
        for (FieldNode f : ringNode.fields) {
            ringFields.put(f.name, f.desc);
        }
        assertEquals("[Lcom/mojang/renderpearl/api/buffers/GpuBuffer;", ringFields.get("buffers"));
        assertEquals("[Lcom/mojang/renderpearl/api/commands/GpuFence;", ringFields.get("fences"));
        assertEquals("I", ringFields.get("size"));
        assertEquals("I", ringFields.get("current"));

        Set<String> ringMethods = new HashSet<>();
        for (MethodNode m : ringNode.methods) {
            ringMethods.add(m.name + m.desc);
        }
        assertTrue(ringMethods.contains("<init>(Ljava/util/function/Supplier;II)V"));
        assertTrue(ringMethods.contains("currentBuffer()Lcom/mojang/renderpearl/api/buffers/GpuBuffer;"));
        assertTrue(ringMethods.contains("rotate()V"));
        assertTrue(ringMethods.contains("close()V"));

        ClassNode encoderNode = readClassNode("com/mojang/renderpearl/frontend/FrontendCommandEncoder.class");
        Set<String> encoderMethods = new HashSet<>();
        for (MethodNode m : encoderNode.methods) {
            encoderMethods.add(m.name + m.desc);
        }
        assertTrue(encoderMethods.contains("submit()V"));

        try (InputStream in = DynamicRingBufferTest.class.getClassLoader().getResourceAsStream("imm_ptl.mixins.json")) {
            assertNotNull(in, "imm_ptl.mixins.json must be on classpath");
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"client.render.MixinMappableRingBuffer\""));
            assertTrue(json.contains("\"client.render.MixinCommandEncoder\""));
        }
    }

    private static ClassNode readClassNode(String resourcePath) throws Exception {
        try (InputStream in = DynamicRingBufferTest.class.getClassLoader().getResourceAsStream(resourcePath)) {
            assertNotNull(in, "Missing class resource: " + resourcePath);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_CODE);
            return node;
        }
    }

    private static void assertAllClosedOnce(Harness ring) {
        for (FakeBuffer buffer : ring.createdBuffers) {
            assertEquals(1, buffer.closeCount, "Buffer should be closed exactly once: " + buffer.label);
        }
        for (FakeFence fence : ring.createdFences) {
            assertEquals(1, fence.closeCount, "Fence should be closed exactly once");
        }
    }
}
