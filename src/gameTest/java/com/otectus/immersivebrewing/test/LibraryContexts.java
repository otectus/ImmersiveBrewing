package com.otectus.immersivebrewing.test;

import com.pockyl.diegesis.api.state.StationState;
import com.pockyl.diegesis.api.station.StationContext;
import com.pockyl.diegesis.api.station.StationType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collection;
import java.util.List;

/** Minimal Diegesis station contexts for calling a station's logic directly in GameTests (only what Brewing's logic reads). */
final class LibraryContexts {
    record Context(StationType type, BlockEntity be, List<Player> players, StationState stationState) implements StationContext {
        Context(StationType type, BlockEntity be, List<Player> players) {
            this(type, be, players, new StationState(type.schema()));
        }

        @Override
        public Level level() {
            return be.getLevel();
        }

        @Override
        public BlockPos pos() {
            return be.getBlockPos();
        }

        @Override
        public BlockState blockState() {
            return be.getBlockState();
        }

        @Override
        public Direction facing() {
            return Direction.NORTH;
        }

        @Override
        public StationState state() {
            return stationState;
        }

        @Override
        public Collection<? extends Player> users() {
            return players;
        }

        @Override
        public void effect(ResourceLocation effect, String node, CompoundTag data) {}
    }

    private LibraryContexts() {}
}
