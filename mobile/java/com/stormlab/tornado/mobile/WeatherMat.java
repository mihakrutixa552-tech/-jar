package com.stormlab.tornado.mobile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

@Mod.EventBusSubscriber(modid = "tornadomod", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WeatherMat extends Block implements EntityBlock {
    public static final ResourceLocation ID = new ResourceLocation("tornadomod", "weather_mat");
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);
    private static WeatherMat block;
    private static BlockItem item;
    static BlockEntityType<Panel> type;

    private WeatherMat() {
        super(BlockBehaviour.Properties.of().strength(0.3F).noOcclusion().sound(SoundType.WOOL));
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.BLOCK, ID, () -> block = new WeatherMat());
        event.register(Registries.ITEM, ID, () -> item = new BlockItem(block, new Item.Properties()));
        event.register(Registries.BLOCK_ENTITY_TYPE, ID, () ->
            type = BlockEntityType.Builder.of(Panel::new, block).build(null));
    }

    @SubscribeEvent
    public static void tab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) event.accept(item);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Panel(pos, state);
    }

    // The panel owns only its anchor. No adjacent blocks are replaced or ticked.
    public static final class Panel extends BlockEntity {
        public Panel(BlockPos pos, BlockState state) { super(WeatherMat.type, pos, state); }
        @Override public AABB getRenderBoundingBox() {
            return new AABB(getBlockPos()).inflate(2, 0, 2);
        }
    }
}
