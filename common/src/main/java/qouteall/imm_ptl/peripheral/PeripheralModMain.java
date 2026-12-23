package qouteall.imm_ptl.peripheral;

import qouteall.imm_ptl.core.IPRegistryHelper;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkGenerator;
import qouteall.dimlib.api.DimensionAPI;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.peripheral.alternate_dimension.AlternateDimensions;
import qouteall.imm_ptl.peripheral.alternate_dimension.ChaosBiomeSource;
import qouteall.imm_ptl.peripheral.alternate_dimension.ErrorTerrainGenerator;
import qouteall.imm_ptl.peripheral.alternate_dimension.FormulaGenerator;
import qouteall.imm_ptl.peripheral.alternate_dimension.NormalSkylandGenerator;
import qouteall.imm_ptl.peripheral.dim_stack.DimStackManagement;
import qouteall.imm_ptl.peripheral.portal_generation.IntrinsicPortalGeneration;
import qouteall.imm_ptl.peripheral.wand.ClientPortalWandPortalDrag;
import qouteall.imm_ptl.peripheral.wand.PortalWandInteraction;
import qouteall.imm_ptl.peripheral.wand.PortalWandItem;

import java.util.function.BiConsumer;

public class PeripheralModMain {
    
    public static Block portalHelperBlock;
    
    public static BlockItem portalHelperBlockItem;
    
    public static CreativeModeTab TAB;
    
    public static void initClient() {
        IPOuterClientMisc.initClient();
        
        PortalWandItem.initClient();
        
        ClientPortalWandPortalDrag.init();
    }
    
    public static void init() {
        FormulaGenerator.init();
        
        IntrinsicPortalGeneration.init();
        
        DimStackManagement.init();
        
        AlternateDimensions.init();
        
        DimensionAPI.suppressExperimentalWarningForNamespace("immersive_portals");
        
        PortalWandItem.init();
        
        CommandStickItem.init();
        
        PortalWandInteraction.init();
        
        CommandStickItem.registerCommandStickTypes();
        
    }
    
    public static void registerItems(BiConsumer<Identifier, Item> regFunc) {
        if (portalHelperBlock == null) {
            throw new IllegalStateException("PeripheralModMain.registerBlocks must run before registerItems");
        }
        if (portalHelperBlockItem == null) {
            portalHelperBlockItem = new PortalHelperItem(
                portalHelperBlock,
                IPRegistryHelper.itemProps("portal_helper").useBlockDescriptionPrefix()
            );
        }
        regFunc.accept(
            McHelper.newResourceLocation("immersive_portals", "portal_helper"),
            portalHelperBlockItem
        );
        
        regFunc.accept(
            McHelper.newResourceLocation("immersive_portals:command_stick"),
            CommandStickItem.initInstance()
        );
        
        regFunc.accept(
            McHelper.newResourceLocation("immersive_portals:portal_wand"),
            PortalWandItem.initInstance()
        );
    }
    
    public static void registerBlocks(BiConsumer<Identifier, Block> regFunc) {
        if (portalHelperBlock == null) {
            portalHelperBlock = new Block(
                IPRegistryHelper.blockProps("portal_helper").noOcclusion().isRedstoneConductor((a, b, c) -> false)
            );
        }
        regFunc.accept(
            McHelper.newResourceLocation("immersive_portals", "portal_helper"),
            portalHelperBlock
        );
    }
    
    public static void registerChunkGenerators(
        BiConsumer<Identifier, MapCodec<? extends ChunkGenerator>> regFunc
    ) {
        regFunc.accept(
            McHelper.newResourceLocation("immersive_portals:error_terrain_generator"),
            ErrorTerrainGenerator.MAP_CODEC
        );
        regFunc.accept(
            McHelper.newResourceLocation("immersive_portals:normal_skyland_generator"),
            NormalSkylandGenerator.MAP_CODEC
        );
    }
    
    public static void registerBiomeSources(
        BiConsumer<Identifier, MapCodec<? extends BiomeSource>> regFunc
    ) {
        regFunc.accept(
            McHelper.newResourceLocation("immersive_portals:chaos_biome_source"),
            ChaosBiomeSource.MAP_CODEC
        );
    }
    
    public static void registerDataComponentTypes(
        BiConsumer<Identifier, DataComponentType<?>> regFunc
    ) {
        regFunc.accept(
            McHelper.newResourceLocation("iportal:command_stick_data"),
            CommandStickItem.COMPONENT_TYPE
        );
        regFunc.accept(
            McHelper.newResourceLocation("iportal:portal_wand_data"),
            PortalWandItem.COMPONENT_TYPE
        );
    }

    public static void registerCreativeTabs(
        BiConsumer<Identifier, CreativeModeTab> regFunc
    ) {
        if (TAB == null) {
            TAB = CreativeModeTab.builder(CreativeModeTab.Row.TOP, 0)
                .icon(() -> new ItemStack(PortalWandItem.instance))
                .title(Component.translatable("imm_ptl.item_group"))
                .displayItems((enabledFeatures, entries) -> {
                    PortalWandItem.addIntoCreativeTag(entries);
                    
                    CommandStickItem.addIntoCreativeTag(entries);
                    
                    entries.accept(PeripheralModMain.portalHelperBlockItem);
                })
                .build();
        }
        regFunc.accept(
            McHelper.newResourceLocation("immersive_portals", "general"),
            TAB
        );
    }
}
