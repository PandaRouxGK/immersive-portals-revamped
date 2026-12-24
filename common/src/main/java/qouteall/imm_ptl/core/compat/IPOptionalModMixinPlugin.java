/*
 * Immersive Portals Revamped, 2026 (PolyForm Shield License 1.0.0). See NOTICE and LICENSE.
 * Fabric port: mod checks through EarlyPlatformCheck; no NeoForge loading API.
 */
package qouteall.imm_ptl.core.compat;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import qouteall.imm_ptl.core.compat.sable_physics.IPSableBackendVersion;
import qouteall.imm_ptl.core.platform_specific.EarlyPlatformCheck;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Skips compat mixins whose optional mod is not installed. */
public class IPOptionalModMixinPlugin implements IMixinConfigPlugin {
    private static final Map<String, String> MOD_BY_PACKAGE = Map.ofEntries(
        Map.entry("net.irisshaders.", "iris"),
        Map.entry("net.caffeinemc.mods.sodium.", "sodium"),
        Map.entry("dev.ryanhcode.sable.", "sable"),
        Map.entry("dev.simulated_team.simulated.", "simulated"),
        Map.entry("dev.eriksonn.aeronautics.", "aeronautics"),
        Map.entry("dev.ryanhcode.offroad.", "offroad"),
        Map.entry("com.simibubi.create.", "create"),
        Map.entry("net.createmod.", "create")
    );

    private static final Map<String, String> MOD_BY_MIXIN_PACKAGE = Map.of(
        "qouteall.imm_ptl.core.compat.mixin_sable.", "sable",
        "qouteall.imm_ptl.core.compat.mixin_create.", "create"
    );

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        for (Map.Entry<String, String> entry : MOD_BY_MIXIN_PACKAGE.entrySet()) {
            if (mixinClassName.startsWith(entry.getKey()) && !isLoaded(entry.getValue())) {
                return false;
            }
        }
        // Our mixins on Sable's Rapier classes target natives of one exact Sable version (JNI matches names, not
        // signatures): skip them for any other Sable, so Sable's own library runs untouched.
        if (mixinClassName.startsWith("qouteall.imm_ptl.core.compat.mixin_sable.MixinSableRapier")
            && !IPSableBackendVersion.isSupported()) {
            return false;
        }
        if (mixinClassName.startsWith("qouteall.imm_ptl.core.compat.mixin_sable.MixinSablePhysicsSystem_FusedStep")
            || mixinClassName.startsWith("qouteall.imm_ptl.core.compat.mixin_sable.MixinSableServerContainer_FusedTick")
            || mixinClassName.startsWith("qouteall.imm_ptl.core.compat.mixin_sable.MixinSableRapierBakery_LevelBound")) {
            if (!IPSableBackendVersion.isSupported()) {
                return false;
            }
        }
        for (Map.Entry<String, String> entry : MOD_BY_PACKAGE.entrySet()) {
            if (targetClassName.startsWith(entry.getKey())) {
                return isLoaded(entry.getValue());
            }
        }
        return true;
    }

    private static boolean isLoaded(String modIds) {
        for (String modId : modIds.split("\\|")) {
            if (EarlyPlatformCheck.isModLoaded(modId)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
