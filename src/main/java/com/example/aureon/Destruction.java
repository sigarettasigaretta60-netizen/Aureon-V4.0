package com.example.aureon;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;

public class Destruction {
    /** Cratere irregolare; parte dei blocchi vola via come detriti che poi spariscono. */
    public static void crater(ServerPlayer owner, ServerLevel level, Vec3 center, double radius, int debris) {
        if (Cfg.get("enableBlockDestruction") < 0.5 || radius <= 0) return;
        RandomSource rnd = level.random;
        BlockPos c = BlockPos.containing(center);
        int r = (int) Math.ceil(radius);
        double chance = Math.min(1, debris / Math.max(1.0, radius * radius * radius));
        java.util.List<BlockPos> all = new java.util.ArrayList<>();
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r)))
            if (q.distSqr(c) <= radius * radius) all.add(q.immutable());
        all.sort(java.util.Comparator.comparingDouble(q -> q.distSqr(c)));
        int perTick = radius <= 2.5 ? all.size() : Math.max(1, Math.min(2500, all.size() / 7));
        int[] next = {0}, left = {debris};
        // il cratere si apre a ondate dal centro verso l'esterno
        java.util.function.BooleanSupplier wave = () -> {
            int end = Math.min(all.size(), next[0] + perTick);
        for (; next[0] < end; next[0]++) {
            BlockPos m = all.get(next[0]);
            double dist = Math.sqrt(m.distSqr(c));
            if (dist > radius - rnd.nextDouble() * 1.2) continue;
            BlockState s = level.getBlockState(m);
            float hard = s.getDestroySpeed(level, m);
            // salta aria, bedrock, ossidiana, casse, liquidi e zone protette
            if (s.isAir() || hard < 0 || hard >= 50 || s.hasBlockEntity() || !s.getFluidState().isEmpty()
                    || !level.mayInteract(owner, m)) continue;
            BlockPos pos = m.immutable();
            if (MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, s, owner))) continue;
            if (left[0] > 0 && rnd.nextDouble() < chance) {
                left[0]--;
                FallingBlockEntity f = FallingBlockEntity.fall(level, pos, s);
                Vec3 out = Vec3.atCenterOf(pos).subtract(center).normalize();
                f.setDeltaMovement(out.x * 0.6, 0.5 + rnd.nextDouble() * 0.7, out.z * 0.6);
                f.disableDrop();
                f.hurtMarked = true;
            } else {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            if (rnd.nextInt(14) == 0) Fx.p(level, net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE, Vec3.atCenterOf(pos), 1, 0.4, 0.03);
        }
            return next[0] >= all.size();
        };
        if (!wave.getAsBoolean()) Abilities.schedule(wave);
    }
}
