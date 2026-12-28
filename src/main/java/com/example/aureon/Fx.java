package com.example.aureon;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

public class Fx {
    public static final ParticleOptions GOLD = new DustParticleOptions(new Vector3f(1f, 0.78f, 0.15f), 1.8f);
    public static final ParticleOptions BLACK = new DustParticleOptions(new Vector3f(0.04f, 0f, 0.07f), 2.2f);

    // effetti 3D disegnati dal client
    public static final int SHOCK = 0, DOME = 1, PILLAR = 2, BOLT = 3, TENDRIL = 4, ORB = 5, LINK = 6, STAR = 7, SILHOUETTE = 8, FLOOD = 9, IMPACT = 10, LANCE = 11, BLADE = 12,
            CRESCENT = 13, HAND = 14, CHAIN = 15, FLOOD_END = 16, SUN = 17;
    // animazioni del corpo
    public static final int A_PUNCH = 1, A_SPREAD = 2, A_GRIP = 3, A_SLAM = 4, A_ULT = 5, A_THROW = 6, A_CLAW = 7, A_POINT = 8, A_PALM = 9, A_RAISE = 10, A_JAB_L = 11, A_UPPER = 12, A_HAMMER = 13, A_TUMBLE = 14, A_NOVA = 15, A_LANCE = 16, A_SKY = 17, A_DASH = 18, A_LIFT = 19;

    public static void effect(ServerLevel l, int kind, Vec3 a, Vec3 b, float size, int color, int life) {
        Net.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(a.x, a.y, a.z, 128, l.dimension())),
                new Net.Effect(kind, a, b, size, color, life));
    }

    public static void anim(ServerPlayer p, int kind, int ticks) {
        Net.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new Net.Anim(p.getId(), kind, ticks));
    }

    public static void anim(net.minecraft.world.entity.LivingEntity e, int kind, int ticks) {
        Net.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), new Net.Anim(e.getId(), kind, ticks));
    }

    /** Onda nel terreno: schegge del blocco vero che saltano in anelli sempre più larghi. */
    static void groundWave(ServerLevel l, Vec3 c, double max) {
        double[] r = {1};
        Abilities.schedule(() -> {
            int n = (int) Math.min(48, r[0] * 5);
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * i / n;
                BlockPos pos = BlockPos.containing(c.x + Math.cos(a) * r[0], c.y + 2, c.z + Math.sin(a) * r[0]);
                for (int down = 0; down < 6; down++, pos = pos.below()) {
                    var s = l.getBlockState(pos);
                    if (s.isAir() || !s.getFluidState().isEmpty()) continue;
                    p(l, new BlockParticleOption(ParticleTypes.BLOCK, s), Vec3.atCenterOf(pos).add(0, 0.8, 0), 6, 0.3, 0.2);
                    break;
                }
            }
            r[0] += 1.4;
            return r[0] > max;
        });
    }

    public static void p(ServerLevel l, ParticleOptions o, Vec3 at, int n, double spread, double speed) {
        for (ServerPlayer s : l.players())
            if (s.distanceToSqr(at) < 128 * 128) l.sendParticles(s, o, true, at.x, at.y, at.z, n, spread, spread, spread, speed);
    }

    /** Come p(), ma non lo manda al giocatore indicato (così non gli copre la visuale). */
    public static void pOthers(ServerLevel l, ParticleOptions o, Vec3 at, int n, double spread, double speed, ServerPlayer skip) {
        for (ServerPlayer s : l.players())
            if (s != skip && s.distanceToSqr(at) < 128 * 128) l.sendParticles(s, o, true, at.x, at.y, at.z, n, spread, spread, spread, speed);
    }

    public static void ring(ServerLevel l, ParticleOptions o, Vec3 c, double r) {
        int n = (int) Math.min(120, 12 + r * 8);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            p(l, o, c.add(Math.cos(a) * r, 0.2, Math.sin(a) * r), 1, 0, 0);
        }
    }

    public static void line(ServerLevel l, ParticleOptions o, Vec3 a, Vec3 b, double wobble) {
        double len = a.distanceTo(b);
        Vec3 dir = b.subtract(a).normalize();
        for (double d = 0; d < len; d += 0.5)
            p(l, o, a.add(dir.scale(d)).add(0, Math.sin(d + l.getGameTime() * 0.5) * wobble, 0), 2, 0.08, 0);
    }

    public static void sound(ServerLevel l, Vec3 at, SoundEvent s, float vol, float pitch) {
        l.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, vol, pitch);
    }

    /** Scossa e lampo per i giocatori vicini. color = 0xRRGGBB, 0 = nessun lampo. */
    public static void screen(ServerLevel l, Vec3 at, float shake, int color) {
        Net.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(at.x, at.y, at.z, 64, l.dimension())),
                new Net.Screen(shake, color));
    }

    public static void boom(ServerLevel l, Vec3 at, float size) {
        p(l, ParticleTypes.CAMPFIRE_COSY_SMOKE, at, (int) (size * 3), size * 0.5, 0.02);
        effect(l, IMPACT, at, at, size, 0xFFC030, 60);
        if (size >= 4) {
            effect(l, DOME, at, at, size, 0xFFB020, 16);
            for (int i = 0; i < 6; i++)
                effect(l, BOLT, at, at.add((l.random.nextDouble() - 0.5) * size * 3, l.random.nextDouble() * size * 1.5,
                        (l.random.nextDouble() - 0.5) * size * 3), 0.15f, 0xFFE860, 9);
        }
        if (size >= 7) effect(l, PILLAR, at, at, size * 0.3f, 0xFFD850, 28);
        groundWave(l, at, size * 2.2);
        sound(l, at, Aureon.BOOM.get(), 2f + size / 3, Math.max(0.5f, 1.2f - size * 0.06f));
        screen(l, at, Math.min(3f, size * 0.3f), size > 5 ? 0xFFE070 : 0);
    }
}
