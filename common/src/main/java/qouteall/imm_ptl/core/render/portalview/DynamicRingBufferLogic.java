package qouteall.imm_ptl.core.render.portalview;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Backend-agnostic state and growth logic for {@code net.minecraft.client.renderer.MappableRingBuffer}.
 * <p>
 * In MC 26.2, both {@code GlCommandEncoder} and {@code VulkanCommandEncoder} track a monotonic
 * {@code currentSubmitIndex} incremented once per {@code CommandEncoder.submit()} and throw
 * {@code IllegalStateException("Cannot wait on a fence for the current submit")} whenever a fence
 * created during the current unsubmitted frame is awaited with a non-zero timeout.
 * <p>
 * Vanilla {@code MappableRingBuffer} uses a hardcoded 3-slot ring ({@code BUFFER_COUNT = 3}).
 * Shared passes such as {@code PostPass.infoUbo} (used by the vanilla {@code transparency} and
 * {@code entity_outline} post chains) rotate once per {@code LevelRenderer.render()} call. When 3+
 * portal views plus the main world render inside the same GPU submit, a 3-slot ring wraps back onto
 * a slot fenced in the current submit and crashes.
 * <p>
 * Tracking the submit epoch on every {@code CommandEncoder.submit()} lets {@code MappableRingBuffer}
 * dynamically insert a fresh slot at {@code current} only when the current slot's fence belongs to
 * the active unsubmitted frame, preserving exact FIFO reuse order across frames with zero extra
 * allocations once sized for the scene.
 */
public final class DynamicRingBufferLogic {
    public static final int INITIAL_BUFFER_COUNT = 3;
    public static final int MAX_BUFFER_COUNT = 32;
    public static final long NO_FENCE_FRAME = Long.MIN_VALUE;

    private static final AtomicLong SUBMIT_EPOCH = new AtomicLong(1L);

    private DynamicRingBufferLogic() {
    }

    public static long currentSubmitEpoch() {
        return SUBMIT_EPOCH.get();
    }

    public static long onGpuSubmit() {
        return SUBMIT_EPOCH.incrementAndGet();
    }

    static void resetSubmitEpochForTest(long value) {
        SUBMIT_EPOCH.set(value);
    }

    public static long[] createInitialFenceFrames(int count) {
        long[] frames = new long[count];
        Arrays.fill(frames, NO_FENCE_FRAME);
        return frames;
    }

    public static boolean isCurrentSubmitFence(long fenceFrame, long currentEpoch) {
        return fenceFrame != NO_FENCE_FRAME && fenceFrame == currentEpoch;
    }

    public static boolean canGrow(int currentLength) {
        return currentLength < MAX_BUFFER_COUNT;
    }

    public static int nextSlot(int current, int length) {
        if (length <= 0) {
            throw new IllegalArgumentException("Ring buffer length must be positive: " + length);
        }
        return (current + 1) % length;
    }

    public static <T> T[] insertAt(T[] array, int index, T value) {
        if (index < 0 || index > array.length) {
            throw new IndexOutOfBoundsException("Index " + index + " out of bounds for length " + array.length);
        }
        T[] grown = Arrays.copyOf(array, array.length + 1);
        System.arraycopy(array, index, grown, index + 1, array.length - index);
        grown[index] = value;
        return grown;
    }

    public static long[] insertAt(long[] array, int index, long value) {
        if (index < 0 || index > array.length) {
            throw new IndexOutOfBoundsException("Index " + index + " out of bounds for length " + array.length);
        }
        long[] grown = Arrays.copyOf(array, array.length + 1);
        System.arraycopy(array, index, grown, index + 1, array.length - index);
        grown[index] = value;
        return grown;
    }
}
