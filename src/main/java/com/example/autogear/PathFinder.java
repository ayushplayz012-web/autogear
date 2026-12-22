package com.example.autogear;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Finds a walking route around walls to a block. No doors or ladders. */
final class PathFinder {
    private PathFinder() {}

    /** Returns points to walk through, an empty list if already in reach, or null if no way. */
    static List<Vec3> find(Minecraft mc, BlockPos target) {
        BlockPos start = mc.player.blockPosition();
        Vec3 goal = Vec3.atCenterOf(target);
        if (mc.player.getEyePosition().distanceTo(goal) <= 3.6) return new ArrayList<>();
        Map<BlockPos, BlockPos> from = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        from.put(start, start);
        queue.add(start);
        while (!queue.isEmpty() && from.size() < 60000) {
            BlockPos here = queue.poll();
            Vec3 eye = new Vec3(here.getX() + 0.5, here.getY() + 1.62, here.getZ() + 0.5);
            if (eye.distanceTo(goal) <= 3.4) {
                List<Vec3> path = new ArrayList<>();
                for (BlockPos p = here; !p.equals(start); p = from.get(p)) {
                    path.add(new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5));
                }
                Collections.reverse(path);
                return path;
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int dy = 1; dy >= -1; dy--) {
                    BlockPos next = here.relative(side).above(dy);
                    if (from.containsKey(next) || next.distSqr(start) > 60 * 60 || !standable(mc, next)) continue;
                    if (dy == 1 && height(mc, here.above(2)) > 0) continue; // no head room to jump
                    if (dy == -1 && height(mc, next.above(2)) > 0) continue;
                    from.put(next, here);
                    queue.add(next);
                    break;
                }
            }
        }
        return null;
    }

    private static double height(Minecraft mc, BlockPos p) {
        VoxelShape shape = mc.level.getBlockState(p).getCollisionShape(mc.level, p);
        return shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
    }

    private static boolean standable(Minecraft mc, BlockPos p) {
        BlockState feet = mc.level.getBlockState(p);
        if (!feet.getFluidState().isEmpty() || height(mc, p) > 0.5 || height(mc, p.above()) > 0) return false;
        double floor = height(mc, p.below());
        return height(mc, p) > 0 || (floor > 0 && floor <= 1.0);
    }
}
