package qouteall.imm_ptl.core;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import qouteall.imm_ptl.core.portal.BreakableMirror;
import qouteall.imm_ptl.core.portal.EndPortalEntity;
import qouteall.imm_ptl.core.portal.LoadingIndicatorEntity;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalPlaceholderBlock;
import qouteall.imm_ptl.core.portal.global_portals.GlobalTrackedPortal;
import qouteall.imm_ptl.core.portal.global_portals.VerticalConnectingPortal;
import qouteall.imm_ptl.core.portal.global_portals.WorldWrappingPortal;
import qouteall.imm_ptl.core.portal.nether_portal.GeneralBreakablePortal;
import qouteall.imm_ptl.core.portal.nether_portal.NetherPortalEntity;
import qouteall.imm_ptl.peripheral.CommandStickItem;
import qouteall.imm_ptl.peripheral.PeripheralModMain;
import qouteall.imm_ptl.peripheral.wand.PortalWandItem;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Regression test for NeoForge/Forge {@code IllegalStateException: Registry is already frozen}
 * during mod construction: guarantees no {@code Block}, {@code Item}, {@code EntityType}, or
 * {@code CreativeModeTab} is eagerly constructed inside {@code <clinit>} before {@code RegisterEvent}.
 */
class DeferredRegistryInitTest {

    private static final Set<String> FORBIDDEN_CLINIT_TYPES = Set.of(
        "net/minecraft/world/level/block/Block",
        "qouteall/imm_ptl/core/portal/PortalPlaceholderBlock",
        "qouteall/imm_ptl/peripheral/PortalHelperItem",
        "qouteall/imm_ptl/peripheral/CommandStickItem",
        "qouteall/imm_ptl/peripheral/wand/PortalWandItem"
    );

    @Test
    void registryHolderFieldsAreDeferredAndNotEagerlyConstructedInClinit() throws Exception {
        record FieldSpec(Class<?> owner, String fieldName) {}

        List<FieldSpec> specs = List.of(
            new FieldSpec(PortalPlaceholderBlock.class, "instance"),
            new FieldSpec(PeripheralModMain.class, "portalHelperBlock"),
            new FieldSpec(PeripheralModMain.class, "portalHelperBlockItem"),
            new FieldSpec(PeripheralModMain.class, "TAB"),
            new FieldSpec(CommandStickItem.class, "instance"),
            new FieldSpec(PortalWandItem.class, "instance"),
            new FieldSpec(Portal.class, "ENTITY_TYPE"),
            new FieldSpec(NetherPortalEntity.class, "ENTITY_TYPE"),
            new FieldSpec(EndPortalEntity.class, "ENTITY_TYPE"),
            new FieldSpec(Mirror.class, "ENTITY_TYPE"),
            new FieldSpec(BreakableMirror.class, "ENTITY_TYPE"),
            new FieldSpec(GlobalTrackedPortal.class, "ENTITY_TYPE"),
            new FieldSpec(WorldWrappingPortal.class, "ENTITY_TYPE"),
            new FieldSpec(VerticalConnectingPortal.class, "ENTITY_TYPE"),
            new FieldSpec(GeneralBreakablePortal.class, "ENTITY_TYPE"),
            new FieldSpec(LoadingIndicatorEntity.class, "entityType")
        );

        for (FieldSpec spec : specs) {
            Field f = spec.owner().getDeclaredField(spec.fieldName());
            assertFalse(
                Modifier.isFinal(f.getModifiers()),
                spec.owner().getSimpleName() + "." + spec.fieldName() + " must not be final (must be deferred to RegisterEvent)"
            );
            assertNoEagerRegistryConstructionInClinit(spec.owner());
        }
    }

    private static void assertNoEagerRegistryConstructionInClinit(Class<?> cls) throws IOException {
        String resource = "/" + cls.getName().replace('.', '/') + ".class";
        try (InputStream is = cls.getResourceAsStream(resource)) {
            assertNotNull(is, "Missing class bytecode for " + cls.getName());
            ClassNode cn = new ClassNode();
            new ClassReader(is).accept(cn, 0);
            for (MethodNode m : cn.methods) {
                if (!"<clinit>".equals(m.name)) {
                    continue;
                }
                for (AbstractInsnNode insn : m.instructions) {
                    if (insn instanceof TypeInsnNode ti && FORBIDDEN_CLINIT_TYPES.contains(ti.desc)) {
                        fail(cls.getSimpleName() + ".<clinit> eagerly instantiates " + ti.desc);
                    }
                    if (insn instanceof MethodInsnNode mi) {
                        if ("createPortalEntityType".equals(mi.name)
                            || ("net/minecraft/world/entity/EntityType$Builder".equals(mi.owner) && "build".equals(mi.name))
                            || ("net/minecraft/world/item/CreativeModeTab".equals(mi.owner) && "builder".equals(mi.name))) {
                            fail(cls.getSimpleName() + ".<clinit> eagerly constructs registry object via " + mi.owner + "." + mi.name);
                        }
                    }
                }
            }
        }
    }
}
