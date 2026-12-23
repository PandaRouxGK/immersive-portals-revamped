package qouteall.imm_ptl.core.mixin.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.GpuFence;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.render.portalview.DynamicRingBufferLogic;

import java.util.function.Supplier;

/**
 * Allows {@link MappableRingBuffer} to dynamically grow beyond its hardcoded 3-slot ring when
 * rotated 4+ times within a single GPU submit (for example {@code PostPass.infoUbo} during
 * multi-portal rendering with vanilla shader transparency / Fabulous graphics).
 */
@Mixin(MappableRingBuffer.class)
public abstract class MixinMappableRingBuffer {
    @Unique
    private static final Logger IP_LOGGER = LoggerFactory.getLogger(MixinMappableRingBuffer.class);

    @Mutable
    @Shadow
    @Final
    private GpuBuffer[] buffers;

    @Mutable
    @Shadow
    @Final
    private GpuFence[] fences;

    @Shadow
    @Final
    private int size;

    @Shadow
    private int current;

    @Unique
    private Supplier<String> ip_name;

    @Unique
    private int ip_usage;

    @Unique
    private long[] ip_fenceFrames;

    @Unique
    private boolean ip_capWarned;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ip_onInit(Supplier<String> name, int usage, int size, CallbackInfo ci) {
        this.ip_name = name;
        this.ip_usage = usage;
        this.ip_fenceFrames = DynamicRingBufferLogic.createInitialFenceFrames(this.buffers.length);
    }

    @Inject(method = "currentBuffer", at = @At("HEAD"))
    private void ip_growIfCurrentSubmitFence(CallbackInfoReturnable<GpuBuffer> cir) {
        int slot = this.current;
        if (this.fences[slot] == null || this.ip_fenceFrames == null) {
            return;
        }
        long currentEpoch = DynamicRingBufferLogic.currentSubmitEpoch();
        if (!DynamicRingBufferLogic.isCurrentSubmitFence(this.ip_fenceFrames[slot], currentEpoch)) {
            return;
        }
        if (!DynamicRingBufferLogic.canGrow(this.buffers.length)) {
            if (!this.ip_capWarned) {
                this.ip_capWarned = true;
                String label = this.ip_name != null ? this.ip_name.get() : "MappableRingBuffer";
                IP_LOGGER.error(
                    "MappableRingBuffer '{}' reached safety cap of {} slots within a single GPU submit",
                    label, DynamicRingBufferLogic.MAX_BUFFER_COUNT
                );
            }
            return;
        }

        int newIndex = this.buffers.length;
        Supplier<String> labelSupplier = this.ip_name;
        GpuBuffer freshBuffer = RenderSystem.getDevice().createBuffer(
            () -> (labelSupplier != null ? labelSupplier.get() : "MappableRingBuffer") + " #" + newIndex,
            this.ip_usage,
            this.size
        );
        this.buffers = DynamicRingBufferLogic.insertAt(this.buffers, slot, freshBuffer);
        this.fences = DynamicRingBufferLogic.insertAt(this.fences, slot, null);
        this.ip_fenceFrames = DynamicRingBufferLogic.insertAt(
            this.ip_fenceFrames, slot, DynamicRingBufferLogic.NO_FENCE_FRAME
        );
    }

    @Inject(method = "currentBuffer", at = @At("RETURN"))
    private void ip_clearAwaitedFenceFrame(CallbackInfoReturnable<GpuBuffer> cir) {
        if (this.ip_fenceFrames != null && this.current < this.ip_fenceFrames.length) {
            this.ip_fenceFrames[this.current] = DynamicRingBufferLogic.NO_FENCE_FRAME;
        }
    }

    @Inject(method = "rotate", at = @At("HEAD"), cancellable = true)
    private void ip_rotateDynamic(CallbackInfo ci) {
        if (this.fences[this.current] != null) {
            this.fences[this.current].close();
        }
        this.fences[this.current] = RenderSystem.getDevice().createCommandEncoder().createFence();
        if (this.ip_fenceFrames != null && this.current < this.ip_fenceFrames.length) {
            this.ip_fenceFrames[this.current] = DynamicRingBufferLogic.currentSubmitEpoch();
        }
        this.current = DynamicRingBufferLogic.nextSlot(this.current, this.buffers.length);
        ci.cancel();
    }

    @Inject(method = "close", at = @At("HEAD"), cancellable = true)
    private void ip_closeDynamic(CallbackInfo ci) {
        for (int i = 0; i < this.buffers.length; i++) {
            if (this.buffers[i] != null) {
                this.buffers[i].close();
            }
            if (this.fences[i] != null) {
                this.fences[i].close();
                this.fences[i] = null;
            }
            if (this.ip_fenceFrames != null && i < this.ip_fenceFrames.length) {
                this.ip_fenceFrames[i] = DynamicRingBufferLogic.NO_FENCE_FRAME;
            }
        }
        ci.cancel();
    }
}
