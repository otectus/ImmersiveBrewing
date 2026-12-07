package com.otectus.immersivebrewing.block;

import com.mojang.serialization.MapCodec;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Copper still and onion head, cooling coil condenser with plumbed gate valve, and glass receiver (1.5.0 visual overhaul). */
public class AlembicBlock extends StationBlock {
    public static final MapCodec<AlembicBlock> CODEC = simpleCodec(AlembicBlock::new);
    private static final StationShape SHAPE = new StationShape(
            new double[] {1.0, 0.0, 1.0, 15.0, 2.0, 15.0},   // shared 14x14 slate plinth & chamfer
            new double[] {0.8, 2.0, 0.8, 7.0, 3.4, 4.6},     // front-right oiled walnut input tray
            new double[] {1.4, 2.0, 4.2, 8.6, 9.6, 11.4},    // iron firebox cradle & chamfered cucurbit
            new double[] {1.8, 9.4, 5.6, 8.0, 14.6, 11.0},   // 3-tier onion head, clamp & charge funnel
            new double[] {5.4, 12.0, 7.8, 12.8, 15.4, 12.4}, // swan neck & vapour bridge
            new double[] {10.0, 2.0, 9.8, 15.4, 14.2, 14.6}, // condenser jacket, trestles & left coolant valve column
            new double[] {11.6, 2.0, 3.5, 15.0, 7.6, 8.8},   // walnut stand, receiver flask & diverter manifold
            new double[] {7.2, 1.0, 0.8, 14.0, 5.2, 8.8});   // burner console, fuel bay & waste crock

    @Override
    public int getLightEmission(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        if (!state.getValue(LIT)) return 0;
        if (level.getBlockEntity(pos) instanceof AlembicBlockEntity alembic) {
            return switch (alembic.currentBurnerStep()) {
                case 0 -> 0;
                case 1 -> 6;
                case 2 -> 8;
                case 3 -> 10;
                default -> 11;
            };
        }
        return 8;
    }

    public AlembicBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected StationShape shape() {
        return SHAPE;
    }

    @Override
    protected BlockEntityType<?> blockEntityType() {
        return ModBlockEntities.ALEMBIC.get();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AlembicBlockEntity(pos, state);
    }
}
