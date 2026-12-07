package com.otectus.immersivebrewing.block;

import com.mojang.serialization.MapCodec;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * An open copper cauldron with a flat, level rim over a wrought-iron firebox on a slate base (1.5.0 visual overhaul):
 * a bracketed walnut bottle rail in front, the spout carriage along the near rail, dose tray and 22.5-degree walnut
 * lectern on the left, paddle hook and iron by-product drawer on the right.
 */
public class BrewersKettleBlock extends StationBlock {
    public static final MapCodec<BrewersKettleBlock> CODEC = simpleCodec(BrewersKettleBlock::new);
    private static final StationShape SHAPE = new StationShape(
            new double[] {1.0, 0.0, 1.0, 15.0, 2.0, 15.0},   // shared 14x14 slate base & chamfer
            new double[] {1.0, 2.0, 1.0, 15.0, 4.5, 14.0},   // wrought-iron firebox
            new double[] {2.0, 4.0, 3.0, 12.0, 12.0, 15.0},  // chamfered copper vessel
            new double[] {0.5, 4.5, 1.0, 15.5, 10.0, 2.0},   // spout rail & posts
            new double[] {12.0, 3.5, 4.0, 16.0, 9.2, 15.5},  // dose tray & walnut lectern
            new double[] {0.0, 4.5, 11.0, 2.0, 7.5, 15.0});  // by-product drawer

    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        if (!state.getValue(LIT)) return 0;
        if (level.getBlockEntity(pos) instanceof BrewersKettleBlockEntity kettle) {
            int step = kettle.currentBurnerStep();
            return switch (step) {
                case 0 -> 0;
                case 1 -> 7;
                case 2 -> 9;
                case 3 -> 11;
                default -> 12;
            };
        }
        return 9;
    }

    public BrewersKettleBlock(Properties properties) {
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
        return ModBlockEntities.BREWERS_KETTLE.get();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BrewersKettleBlockEntity(pos, state);
    }
}
