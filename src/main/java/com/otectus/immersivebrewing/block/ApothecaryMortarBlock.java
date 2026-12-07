package com.otectus.immersivebrewing.block;

import com.mojang.serialization.MapCodec;
import com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity;
import com.otectus.immersivebrewing.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Stone bowl on a small wooden base; the pestle lives in it (spec 4). */
public class ApothecaryMortarBlock extends StationBlock {
    public static final MapCodec<ApothecaryMortarBlock> CODEC = simpleCodec(ApothecaryMortarBlock::new);
    private static final StationShape SHAPE = new StationShape(
            new double[] {3, 0, 3, 13, 3, 13},          // wooden base
            new double[] {2.3, 3, 2.3, 13.7, 9.4, 13.7}, // flat-rimmed stone bowl
            new double[] {11.6, 0, 0, 16, 0.8, 2},      // dose cup ledge
            new double[] {0, 0, 11.2, 5.4, 0.8, 16});   // kit shelf

    public ApothecaryMortarBlock(Properties properties) {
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
        return ModBlockEntities.APOTHECARY_MORTAR.get();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ApothecaryMortarBlockEntity(pos, state);
    }
}
