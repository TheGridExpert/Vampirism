package de.teamlapen.vampirism.common.world.entity.ai.navigation;

import de.teamlapen.vampirism.misc.mixin.accessor.TrapDoorBlockAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class Passages {

    public static final double HAND_REACH = 4.5D;
    private static final double EPSILON = 1.0E-4D;

    private Passages() {
    }

    public static boolean isPassage(BlockState state) {
        Block block = state.getBlock();
        return block instanceof TrapDoorBlock || block instanceof DoorBlock || block instanceof FenceGateBlock;
    }

    public static boolean isFlippable(BlockState state) {
        return isPassage(state) && BlockProfiles.of(state).openable();
    }

    public static boolean isOpen(BlockState state) {
        return state.getValue(BlockStateProperties.OPEN);
    }

    public static BlockState withOpen(BlockState state, boolean open) {
        return state.setValue(BlockStateProperties.OPEN, open);
    }

    public static BlockPos anchor(BlockPos pos, BlockState state) {
        return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    public static boolean isInHandReach(Vec3 eye, BlockPos pos, BlockState state, double reach) {
        AABB box = state.getBlock() instanceof DoorBlock ? new AABB(pos).expandTowards(0.0D, 1.0D, 0.0D) : new AABB(pos);
        return box.distanceToSqr(eye) <= reach * reach;
    }

    public static boolean isInSight(BlockGetter level, Vec3 eye, BlockPos pos, BlockState state, CollisionContext context) {
        BlockHitResult hit = level.clip(new ClipContext(eye, Vec3.atCenterOf(pos), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, context));
        if (hit.getType() == HitResult.Type.MISS) return true;
        BlockPos hitPos = hit.getBlockPos();
        return anchor(hitPos, level.getBlockState(hitPos)).equals(anchor(pos, state));
    }

    public static boolean obstructs(BlockState state, BlockGetter level, BlockPos pos, AABB local) {
        for (AABB box : state.getCollisionShape(level, pos).toAabbs()) {
            if (box.minX < local.maxX - EPSILON && box.maxX > local.minX + EPSILON
                    && box.minY < local.maxY - EPSILON && box.maxY > local.minY + EPSILON
                    && box.minZ < local.maxZ - EPSILON && box.maxZ > local.minZ + EPSILON) return true;
        }
        return false;
    }

    public static void setOpen(ServerLevel level, LivingEntity entity, BlockPos pos, BlockState state, boolean open) {
        if (!isPassage(state) || isOpen(state) == open) return;
        Block block = state.getBlock();
        if (block instanceof DoorBlock door) {
            door.setOpen(entity, level, state, pos, open);
            return;
        }
        if (block instanceof TrapDoorBlock trapdoor) {
            BlockState updated = withOpen(state, open);
            level.setBlock(pos, updated, Block.UPDATE_CLIENTS);
            if (updated.getValue(TrapDoorBlock.WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
            BlockSetType type = ((TrapDoorBlockAccessor) trapdoor).invokeGetType();
            level.playSound(entity, pos, open ? type.trapdoorOpen() : type.trapdoorClose(), SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F);
            level.gameEvent(entity, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
            return;
        }
        FenceGateBlock gate = (FenceGateBlock) block;
        BlockState updated = withOpen(state, open);
        Direction direction = entity.getDirection();
        if (open && state.getValue(FenceGateBlock.FACING) == direction.getOpposite()) updated = updated.setValue(FenceGateBlock.FACING, direction);
        level.setBlock(pos, updated, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        level.playSound(entity, pos, open ? gate.openSound : gate.closeSound, SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F);
        level.gameEvent(entity, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
    }
}
