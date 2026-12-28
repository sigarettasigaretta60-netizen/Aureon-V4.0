package com.example.aureon.client;

import com.example.aureon.Aureon;
import com.example.aureon.Cfg;
import com.example.aureon.Fx;
import com.example.aureon.Hero;
import com.example.aureon.Net;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.HashMap;
import java.util.Map;

/**
 * Animazioni a fotogrammi chiave per tutto il corpo (braccia, gambe, testa, busto),
 * più le braccia in prima persona.
 */
@Mod.EventBusSubscriber(modid = Aureon.ID, value = Dist.CLIENT)
public class Anims {
    private static final class Running {
        final int kind, length;
        int age;
        Running(int kind, int length) { this.kind = kind; this.length = length; }
    }

    private static final Map<Integer, Running> ACTIVE = new HashMap<>();
    private static final int CHARGE = 30, BEAM = 31, HOVER = 32;

    // canali di una posa: braccio destro xyz, sinistro xyz, gambe, testa, busto (avanti, torsione), altezza
    private static final int RX = 0, RY = 1, RZ = 2, LX = 3, LY = 4, LZ = 5, RLEG = 6, LLEG = 7, HEAD = 8, PITCH = 9, TWIST = 10, LIFT = 11;

    private static final Map<Integer, float[][]> KEYS = new HashMap<>();

    static {
        // ogni riga: tempo(0..1), rx,ry,rz, lx,ly,lz, gambaD,gambaS, testa, inclinazione, torsione, altezza
        KEYS.put(Fx.A_PUNCH, new float[][]{
                {0f, 0.7f, -0.2f, 0.25f, -1.1f, 0.35f, -0.1f, 0.35f, -0.35f, 0, -8, -32, 0},
                {0.22f, -1.7f, 0.08f, 0f, 0.8f, 0f, -0.2f, 0.6f, -0.65f, 0.05f, 16, 36, -0.05f},
                {0.6f, -1.6f, 0.05f, 0f, 0.65f, 0f, -0.15f, 0.55f, -0.6f, 0.03f, 12, 28, -0.04f},
                {1f, -0.3f, 0f, 0.1f, -0.2f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_JAB_L, mirror(KEYS.get(Fx.A_PUNCH)));
        KEYS.put(Fx.A_UPPER, new float[][]{
                {0f, 0.9f, -0.1f, 0.2f, -0.8f, 0.4f, 0f, -0.7f, 0.5f, 0.15f, 26, -28, -0.2f},
                {0.3f, -2.7f, -0.2f, 0f, 0.5f, 0f, -0.3f, 0.3f, -0.9f, -0.25f, -16, 34, 0.35f},
                {0.7f, -3.1f, -0.1f, 0f, 0.6f, 0f, -0.3f, 0.35f, -0.7f, -0.3f, -12, 26, 0.55f},
                {1f, -0.6f, 0f, 0.1f, 0f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_HAMMER, new float[][]{
                {0f, -1.4f, -0.35f, 0f, -1.4f, 0.35f, 0f, 0.1f, 0.1f, 0, 0, 0, 0},
                {0.4f, -3.3f, -0.4f, 0f, -3.3f, 0.4f, 0f, 0.55f, 0.35f, -0.2f, -28, 0, 0.2f},
                {0.55f, -3.5f, -0.4f, 0f, -3.5f, 0.4f, 0f, 0.65f, 0.45f, -0.3f, -34, 0, 0.25f},
                {0.66f, -0.5f, -0.3f, 0f, -0.5f, 0.3f, 0f, -0.9f, -0.25f, 0.3f, 48, 0, -0.1f},
                {0.85f, -0.4f, -0.25f, 0f, -0.4f, 0.25f, 0f, -0.7f, -0.2f, 0.2f, 36, 0, -0.05f},
                {1f, 0f, 0f, 0.1f, 0f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_SLAM, new float[][]{
                {0f, -1.4f, -0.3f, 0f, -1.4f, 0.3f, 0f, 0.2f, -0.2f, 0, 8, 0, 0},
                {0.2f, -1.5f, -0.35f, 0f, -1.5f, 0.35f, 0f, 0.25f, -0.25f, 0, 10, 0, 0},
                {0.55f, -3.0f, -0.25f, 0f, -3.0f, 0.25f, 0f, 0.3f, 0.15f, -0.3f, -12, 0, 0.1f},
                {0.86f, -3.2f, -0.2f, 0f, -3.2f, 0.2f, 0f, 0.4f, 0.2f, -0.3f, -20, 0, 0.15f},
                {0.93f, -0.5f, -0.2f, 0f, -0.5f, 0.2f, 0f, -0.8f, -0.2f, 0.3f, 40, 0, -0.1f},
                {1f, 0f, 0f, 0.1f, 0f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_SPREAD, new float[][]{
                {0f, -1.4f, -0.8f, 0f, -1.4f, 0.8f, 0f, -0.3f, -0.1f, 0.3f, 20, 0, -0.1f},
                {0.22f, -0.15f, 0f, 2.2f, -0.15f, 0f, -2.2f, 0.2f, 0.3f, -0.35f, -20, 0, 0.35f},
                {0.75f, -0.2f, 0f, 2.0f, -0.2f, 0f, -2.0f, 0.15f, 0.25f, -0.25f, -15, 0, 0.3f},
                {1f, 0f, 0f, 0.2f, 0f, 0f, -0.2f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_ULT, new float[][]{
                {0f, -1.9f, -0.9f, 0f, -1.9f, 0.9f, 0f, -0.9f, -0.6f, 0.45f, 38, 0, 0},
                {0.3f, -1.9f, -1.0f, 0f, -1.9f, 1.0f, 0f, -1.0f, -0.7f, 0.55f, 46, 0, 0.3f},
                {0.45f, -0.3f, 0f, 2.45f, -0.3f, 0f, -2.45f, 0.35f, 0.15f, -0.55f, -28, 0, 1.0f},
                {0.82f, -0.35f, 0f, 2.3f, -0.35f, 0f, -2.3f, 0.3f, 0.1f, -0.45f, -22, 0, 0.9f},
                {1f, 0f, 0f, 0.2f, 0f, 0f, -0.2f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_THROW, new float[][]{
                {0f, -0.5f, -0.1f, 0.3f, -0.5f, 0.1f, -0.3f, 0.3f, -0.2f, 0, -10, 0, 0},
                {0.3f, -1.75f, -0.15f, 0f, -1.75f, 0.15f, 0f, 0.5f, -0.5f, 0.05f, 16, 0, -0.05f},
                {0.65f, -1.6f, -0.12f, 0f, -1.6f, 0.12f, 0f, 0.45f, -0.45f, 0, 10, 0, 0},
                {1f, -0.2f, 0f, 0.1f, -0.2f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_CLAW, new float[][]{
                {0f, -2.6f, -0.9f, 0.3f, -0.5f, 0.2f, -0.3f, 0.3f, -0.3f, 0, -6, -35, 0},
                {0.4f, -0.7f, 0.9f, 0f, 0.5f, 0f, -0.3f, 0.5f, -0.5f, 0.1f, 20, 35, -0.05f},
                {1f, 0f, 0f, 0.1f, 0f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_POINT, new float[][]{
                {0f, -0.8f, 0.2f, 0.2f, 0.1f, 0f, -0.1f, 0.05f, -0.05f, 0, -4, -10, 0},
                {0.18f, -1.62f, -0.05f, 0f, 0.25f, 0f, -0.15f, 0.2f, -0.25f, 0.05f, 6, 16, 0},
                {0.85f, -1.57f, -0.05f, 0f, 0.2f, 0f, -0.15f, 0.2f, -0.25f, 0.05f, 4, 14, 0},
                {1f, -0.3f, 0f, 0.1f, 0f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_PALM, new float[][]{
                {0f, -0.9f, -0.4f, 0f, 0f, 0f, -0.1f, 0f, 0f, 0, 6, -12, 0},
                {0.2f, -1.85f, 0.25f, -0.25f, 0.3f, 0f, -0.4f, 0.35f, -0.35f, -0.1f, -10, 18, 0.1f},
                {0.85f, -1.8f, 0.25f, -0.22f, 0.3f, 0f, -0.35f, 0.3f, -0.3f, -0.08f, -8, 16, 0.08f},
                {1f, -0.3f, 0f, 0.1f, 0f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_LANCE, new float[][]{
                {0f, -3.3f, 0.3f, 0.3f, -1.4f, 0.3f, -0.1f, 0.3f, -0.4f, 0, -10, -38, 0},
                {0.3f, -3.6f, 0.35f, 0.3f, -1.5f, 0.3f, -0.1f, 0.4f, -0.5f, -0.1f, -16, -45, 0.05f},
                {0.48f, -1.3f, -0.15f, 0f, 0.6f, 0f, -0.3f, 0.6f, -0.65f, 0.1f, 20, 40, -0.05f},
                {0.8f, -0.9f, -0.2f, 0f, 0.5f, 0f, -0.25f, 0.5f, -0.55f, 0.08f, 14, 30, -0.03f},
                {1f, 0f, 0f, 0.1f, 0f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_SKY, new float[][]{
                {0f, -0.6f, 0f, 0.2f, 0f, 0f, -0.1f, 0f, 0f, 0, 6, 0, 0},
                {0.12f, -3.12f, 0f, 0.12f, 0.2f, 0f, -0.55f, 0.15f, -0.1f, -0.6f, -10, 8, 0.22f},
                {0.9f, -3.08f, 0f, 0.12f, 0.2f, 0f, -0.6f, 0.15f, -0.1f, -0.55f, -9, 8, 0.28f},
                {1f, -0.3f, 0f, 0.1f, 0f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_DASH, new float[][]{
                {0f, 0.7f, 0f, 0.2f, 0.7f, 0f, -0.2f, -0.6f, 0.3f, 0, 28, 0, -0.15f},
                {0.14f, -3.05f, -0.1f, 0f, -3.05f, 0.1f, 0f, 0.05f, 0.2f, -1.1f, 82, 0, 0},
                {0.82f, -3.05f, -0.1f, 0f, -3.05f, 0.1f, 0f, 0.05f, 0.25f, -1.1f, 82, 0, 0},
                {1f, 0f, 0f, 0.2f, 0f, 0f, -0.2f, -0.3f, 0.2f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_LIFT, new float[][]{
                {0f, -0.2f, 0f, 0.7f, -0.2f, 0f, -0.7f, 0.2f, 0.2f, 0.3f, 16, 0, -0.12f},
                {0.3f, -1.5f, -0.1f, 0.8f, -1.5f, 0.1f, -0.8f, 0.25f, -0.2f, 0, 0, 0, 0.05f},
                {0.52f, -2.75f, -0.1f, 0.45f, -2.75f, 0.1f, -0.45f, 0.1f, 0.3f, -0.45f, -18, 0, 0.35f},
                {0.86f, -2.7f, -0.1f, 0.45f, -2.7f, 0.1f, -0.45f, 0.1f, 0.3f, -0.4f, -15, 0, 0.3f},
                {1f, 0f, 0f, 0.2f, 0f, 0f, -0.2f, 0f, 0f, 0, 0, 0, 0}});
        KEYS.put(Fx.A_RAISE, new float[][]{
                {0f, -0.3f, 0f, 0.15f, 0f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0},
                {0.15f, -1.95f, -0.05f, 0.1f, 0.15f, 0f, -0.25f, 0.1f, -0.1f, 0.2f, 4, 12, 0.12f},
                {0.9f, -1.9f, -0.05f, 0.1f, 0.15f, 0f, -0.3f, 0.1f, -0.1f, 0.18f, 3, 12, 0.18f},
                {1f, -0.3f, 0f, 0.1f, 0f, 0f, -0.1f, 0f, 0f, 0, 0, 0, 0}});
    }

    private static float[][] mirror(float[][] src) {
        float[][] out = new float[src.length][];
        for (int i = 0; i < src.length; i++) {
            float[] s = src[i];
            out[i] = new float[]{s[0], s[4], -s[5], -s[6], s[1], -s[2], -s[3], s[8], s[7], s[9], s[10], -s[11], s[12]};
        }
        return out;
    }

    static void start(Net.Anim a) { ACTIVE.put(a.id(), new Running(a.kind(), a.ticks())); }

    static void clear() { ACTIVE.clear(); BLEND.clear(); FLY.clear(); }

    static double flightSpeed(int form) {
        try { return Cfg.get(form == Hero.ULTIMATE ? "ultFlightSpeed" : "flightSpeed"); }
        catch (IllegalStateException e) { return 3.5; }
    }

    /** Quanto è "disteso in volo" ogni giocatore, da 0 a 1, per transizioni fluide. */
    private static final Map<Integer, float[]> FLY = new HashMap<>(); // {prima, adesso, rollio}

    static void tick() {
        ACTIVE.values().removeIf(r -> ++r.age > r.length);
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        for (Player p : level.players()) {
            if (!ClientEvents.STATES.containsKey(p.getId())) { FLY.remove(p.getId()); continue; }
            float[] f = FLY.computeIfAbsent(p.getId(), id -> new float[3]);
            f[0] = f[1];
            f[1] += ((supersonic(p) ? 1 : 0) - f[1]) * 0.22f;
            float turn = p.getYRot() - p.yRotO;
            f[2] += (Math.max(-30, Math.min(30, turn * 2.5f)) - f[2]) * 0.2f;
        }
    }

    static boolean supersonic(Player p) {
        if (!ClientEvents.STATES.containsKey(p.getId()) || p.onGround()) return false;
        double dx = p.getX() - p.xOld, dy = p.getY() - p.yOld, dz = p.getZ() - p.zOld;
        return dx * dx + dy * dy + dz * dz > 0.8;
    }

    private static int kind(Player p) {
        Net.Sync s = ClientEvents.STATES.get(p.getId());
        if (s != null && s.charge() >= 0) return CHARGE;
        if (s != null && s.beam()) return BEAM;
        Running r = ACTIVE.get(p.getId());
        if (r != null) return r.kind;
        if (s != null && s.form() != Hero.NORMAL && !p.onGround() && !p.isInWater() && !supersonic(p)) return HOVER;
        return 0;
    }

    private static float progress(Player p, float partial) {
        Running r = ACTIVE.get(p.getId());
        return r == null ? 0 : Math.min(1, (r.age + partial) / Math.max(1, r.length));
    }

    private static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }

    private static final Map<Integer, float[]> BLEND = new HashMap<>();

    /** Da 0 a 1 nei primi istanti di una nuova posa. */
    private static float fadeIn(Player p, int kind, float time) {
        float[] b = BLEND.computeIfAbsent(p.getId(), id -> new float[]{-1, 0});
        if (b[0] != kind) { b[0] = kind; b[1] = time; }
        return smooth((time - b[1]) / 3f);
    }

    /** I 12 canali della posa attuale più il peso in posizione 12; null se non c'è nessuna animazione. */
    private static float[] pose(Player p, float partial) {
        int kind = kind(p);
        if (kind == 0) { BLEND.remove(p.getId()); return null; }
        float time = p.tickCount + partial;
        float[] out = new float[13];
        float weight = fadeIn(p, kind, time);
        Net.Sync s = ClientEvents.STATES.get(p.getId());
        float sin = (float) Math.sin(time * 0.35f), fast = (float) Math.sin(time * 2.6f);
        float[][] frames = KEYS.get(kind);
        if (frames != null) {
            float t = progress(p, partial);
            int i = 1;
            while (i < frames.length - 1 && t > frames[i][0]) i++;
            float[] a = frames[i - 1], b = frames[i];
            float k = smooth((t - a[0]) / Math.max(0.001f, b[0] - a[0]));
            for (int c = 0; c < 12; c++) out[c] = mix(a[c + 1], b[c + 1], k);
            Running r = ACTIVE.get(p.getId());
            if (r != null) weight = Math.min(1, smooth((r.age + partial) / 1.5f)) * smooth((r.length - r.age - partial) / 3f + 0.15f);
            if (kind == Fx.A_RAISE) out[RZ] += sin * 0.04f;
        } else if (kind == CHARGE) {
            float c = s == null ? 0 : Math.min(1, s.charge() / Hud.chargeTicks(s.form()));
            float shake = fast * 0.07f * c;
            set(out, 0.55f + 0.6f * c + shake, -0.3f - 0.15f * c, 0.3f + 0.2f * c, -1.3f, 0.55f, -0.1f,
                    0.3f + 0.3f * c, -0.3f - 0.3f * c, 0.05f, 6 + 10 * c, -20 - 22 * c, -0.06f - 0.12f * c);
        } else if (kind == BEAM) {
            float jitter = fast * 0.03f;
            set(out, -1.6f + jitter, -0.14f, 0, -1.6f - jitter, 0.14f, 0, 0.5f, -0.4f, 0.04f, 9 + jitter * 30, 0, -0.04f);
        } else if (kind == HOVER) {
            set(out, 0.12f, 0, 0.32f + sin * 0.05f, 0.12f, 0, -0.32f - sin * 0.05f, -0.45f, 0.12f, 0, 4, 0, sin * 0.07f);
        } else if (kind == Fx.A_GRIP) {
            float tremble = fast * 0.025f, wave = (float) Math.sin(time * 0.3f) * 0.14f;
            set(out, -1.9f + wave + tremble, -0.3f, 0.15f, -1.9f - wave - tremble, 0.3f, -0.15f, 0.25f, -0.15f, -0.12f, -6, 0, 0.14f + sin * 0.05f);
        } else if (kind == Fx.A_NOVA) {
            float c = progress(p, partial), tremble = fast * 0.12f * c;
            set(out, -0.4f + tremble, 0, 0.9f + 0.8f * c, -0.4f - tremble, 0, -0.9f - 0.8f * c, 0.2f + tremble, 0.35f, -0.45f * c,
                    -10 - 20 * c, 0, 0.3f + 0.8f * c);
        } else if (kind == Fx.A_TUMBLE) {
            float flail = (float) Math.sin(time * 0.9f);
            set(out, -2.3f + flail * 0.6f, 0, 1f, -2.3f - flail * 0.6f, 0, -1f, flail * 0.8f, -flail * 0.8f, -0.2f, 0, 0, 0);
        } else {
            return null;
        }
        Running running = ACTIVE.get(p.getId());
        if (frames == null && running != null && running.kind == kind) // uscita morbida anche per le pose continue
            weight *= smooth((running.length - running.age - partial) / 4f + 0.1f);
        out[12] = Math.max(0, Math.min(1, weight));
        return out;
    }

    private static void set(float[] out, float... v) { System.arraycopy(v, 0, out, 0, v.length); }

    private static final HumanoidModel.ArmPose POSE = HumanoidModel.ArmPose.create("AUREON_ANIM", true, (model, entity, arm) -> {
        if (!(entity instanceof Player p)) return;
        float partial = Minecraft.getInstance().getFrameTime();
        var right = model.rightArm;
        var left = model.leftArm;
        float[] f = FLY.get(p.getId());
        float fly = f == null ? 0 : mix(f[0], f[1], partial);
        float[] c = pose(p, partial);
        float headX = model.head.xRot;
        if (c != null) {
            float w = c[12];
            // le mosse di mira seguono la testa
            int kind = kind(p);
            boolean aims = kind == BEAM || kind == Fx.A_PUNCH || kind == Fx.A_JAB_L || kind == Fx.A_THROW || kind == Fx.A_POINT
                    || kind == Fx.A_PALM || kind == Fx.A_GRIP;
            float aim = aims ? headX * 0.9f : 0;
            // il braccio resta puntato sul bersaglio anche quando il busto ruota
            float turn = aims ? model.head.yRot + (float) Math.toRadians(c[TWIST]) : 0;
            right.xRot = mix(right.xRot, c[RX] + aim, w);
            right.yRot = mix(right.yRot, c[RY] + turn, w);
            right.zRot = mix(right.zRot, c[RZ], w);
            left.xRot = mix(left.xRot, c[LX] + aim, w);
            left.yRot = mix(left.yRot, c[LY] + turn, w);
            left.zRot = mix(left.zRot, c[LZ], w);
            model.rightLeg.xRot = mix(model.rightLeg.xRot, c[RLEG], w);
            model.leftLeg.xRot = mix(model.leftLeg.xRot, c[LLEG], w);
            model.head.xRot = headX + c[HEAD] * w;
        }
        if (fly > 0.01f) { // volo: un braccio teso in avanti, gambe unite
            float w = c != null && KEYS.containsKey(kind(p)) ? 0 : fly;
            right.xRot = mix(right.xRot, -3.05f, w);
            right.yRot = mix(right.yRot, 0, w);
            right.zRot = mix(right.zRot, 0.05f, w);
            left.xRot = mix(left.xRot, 0.2f, w);
            left.zRot = mix(left.zRot, -0.18f, w);
            model.rightLeg.xRot = mix(model.rightLeg.xRot, 0.04f, fly);
            model.leftLeg.xRot = mix(model.leftLeg.xRot, 0.22f, fly);
            model.head.xRot = mix(model.head.xRot, -1.0f, fly);
        }
    });

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderPlayerEvent.Pre e) {
        Player p = e.getEntity();
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        float partial = e.getPartialTick();
        float[] f = FLY.get(p.getId());
        float fly = f == null ? 0 : mix(f[0], f[1], partial);
        float[] c = pose(p, partial);
        if (c == null && fly <= 0.01f) return;
        PlayerModel<AbstractClientPlayer> model = e.getRenderer().getModel();
        model.rightArmPose = POSE;
        model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        float yaw = p.getViewYRot(partial);
        int kind = kind(p);
        if (c != null) pose.translate(0, c[LIFT] * c[12], 0);
        pose.translate(0, 1, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        if (fly > 0.01f) {
            pose.mulPose(Axis.ZP.rotationDegrees((f == null ? 0 : f[2]) * fly));
            pose.mulPose(Axis.XP.rotationDegrees((90 + p.getViewXRot(partial)) * fly));
        }
        if (c != null) {
            float twist = c[TWIST];
            if (kind == Fx.A_ULT) twist += 360 * smooth((progress(p, partial) - 0.05f) / 0.5f);
            pose.mulPose(Axis.YP.rotationDegrees(twist * (kind == Fx.A_ULT ? 1 : c[12])));
            pose.mulPose(Axis.XP.rotationDegrees(c[PITCH] * c[12]));
        }
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(0, -1, 0);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void post(RenderPlayerEvent.Post e) { e.getPoseStack().popPose(); }

    /** Chi viene lanciato in aria si capovolge (giocatori e mob). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tumble(RenderLivingEvent.Pre<?, ?> e) {
        var entity = e.getEntity();
        var pose = e.getPoseStack();
        pose.pushPose();
        Running r = ACTIVE.get(entity.getId());
        if (r == null || r.kind != Fx.A_TUMBLE) return;
        float spin = (r.age + e.getPartialTick()) * 19;
        double mid = entity.getBbHeight() / 2;
        pose.translate(0, mid, 0);
        pose.mulPose(Axis.XP.rotationDegrees(spin));
        pose.mulPose(Axis.ZP.rotationDegrees(spin * 0.4f));
        pose.translate(0, -mid, 0);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tumbleEnd(RenderLivingEvent.Post<?, ?> e) { e.getPoseStack().popPose(); }

    // ---------- prima persona ----------

    private static boolean twoHands(int kind) {
        return kind == BEAM || kind == Fx.A_THROW || kind == Fx.A_HAMMER || kind == Fx.A_SLAM || kind == Fx.A_SPREAD
                || kind == Fx.A_ULT || kind == Fx.A_GRIP || kind == Fx.A_NOVA || kind == Fx.A_DASH || kind == Fx.A_LIFT;
    }

    /** A mani vuote le braccia sono disegnate qui: con le mosse a due mani si vedono entrambe. */
    @SubscribeEvent
    public static void hand(RenderHandEvent e) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (p == null || ClientEvents.me == null || p.isInvisible()) return;
        int kind = kind(p);
        if (kind == 0 || kind == HOVER || kind == Fx.A_TUMBLE) return;
        boolean main = e.getHand() == InteractionHand.MAIN_HAND;
        if (!main) { // la seconda mano la disegniamo noi insieme alla prima
            if (twoHands(kind) && e.getItemStack().isEmpty() && p.getMainHandItem().isEmpty()) e.setCanceled(true);
            return;
        }
        if (!e.getItemStack().isEmpty()) return;
        e.setCanceled(true);
        float partial = e.getPartialTick();
        HumanoidArm side = p.getMainArm();
        drawFirstPerson(e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), p, side, kind, partial);
        if (twoHands(kind) && p.getOffhandItem().isEmpty())
            drawFirstPerson(e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), p, side.getOpposite(), kind, partial);
    }

    private static void drawFirstPerson(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer p,
                                        HumanoidArm side, int kind, float partial) {
        float f = side == HumanoidArm.RIGHT ? 1 : -1;
        float t = progress(p, partial), time = p.tickCount + partial;
        float sin = (float) Math.sin(time * 0.35f), fast = (float) Math.sin(time * 2.6f);
        // spostamento (verso il centro, su, avanti) e rotazione (inclinazione, rotazione laterale)
        float in = 0, up = 0, forward = 0, tilt = 0, roll = 0;
        if (kind == CHARGE) {
            Net.Sync s = ClientEvents.STATES.get(p.getId());
            float c = s == null ? 0 : Math.min(1, s.charge() / Hud.chargeTicks(s.form()));
            in = 0.05f; up = -0.02f + 0.1f * c + fast * 0.012f * c; forward = -0.1f - 0.22f * c; roll = 14 * c;
        } else if (kind == Fx.A_PUNCH || kind == Fx.A_JAB_L) {
            float wind = t < 0.12f ? smooth(t / 0.12f) : 1 - smooth((t - 0.12f) / 0.14f);
            float hit = t < 0.12f ? 0 : t < 0.3f ? smooth((t - 0.12f) / 0.18f) : 1 - smooth((t - 0.55f) / 0.45f);
            boolean mine = kind == Fx.A_PUNCH;
            in = mine ? 0.42f * hit : 0.6f * hit; up = 0.24f * hit; forward = 0.75f * hit - 0.25f * wind; roll = -18 * hit;
        } else if (kind == BEAM || kind == Fx.A_THROW) {
            float k = kind == BEAM ? 1 : smooth(t / 0.25f) * (1 - smooth((t - 0.6f) / 0.4f));
            in = 0.22f * k; up = 0.2f * k + fast * 0.008f; forward = 0.32f * k + fast * 0.012f; tilt = -6 * k;
        } else if (kind == Fx.A_GRIP) {
            in = 0.04f; up = 0.24f + sin * 0.05f + fast * 0.006f; forward = 0.2f; roll = 22 + sin * 8;
        } else if (kind == Fx.A_HAMMER || kind == Fx.A_SLAM) {
            float top = kind == Fx.A_HAMMER ? 0.55f : 0.86f;
            float rise = smooth(t / top), slam = smooth((t - top) / 0.11f), recover = smooth((t - top - 0.2f) / 0.2f);
            up = (0.75f * rise - 1.35f * slam) * (1 - recover); in = 0.2f * (1 - recover); forward = 0.3f * slam * (1 - recover);
            tilt = 35 * rise * (1 - slam);
        } else if (kind == Fx.A_UPPER) {
            float k = smooth(t / 0.3f) * (1 - smooth((t - 0.7f) / 0.3f));
            in = 0.3f * k; up = -0.25f + 0.9f * k; forward = 0.25f * k; tilt = 30 * k;
        } else if (kind == Fx.A_SPREAD || kind == Fx.A_ULT || kind == Fx.A_NOVA) {
            float k = kind == Fx.A_NOVA ? smooth(t * 3) : smooth((t - 0.15f) / 0.2f) * (1 - smooth((t - 0.8f) / 0.2f));
            float gather = kind == Fx.A_NOVA ? 0 : (1 - smooth(t / 0.25f));
            in = -0.3f * k + 0.3f * gather; up = 0.28f * k; roll = -35 * k;
            if (kind == Fx.A_NOVA) { up += fast * 0.02f * t; in += fast * 0.015f * t; }
        } else if (kind == Fx.A_LANCE) {
            float back = smooth(t / 0.3f) * (1 - smooth((t - 0.3f) / 0.15f)), strike = smooth((t - 0.3f) / 0.18f) * (1 - smooth((t - 0.65f) / 0.35f));
            up = 0.45f * back + 0.12f * strike; forward = -0.3f * back + 0.8f * strike; in = 0.45f * strike; tilt = 40 * back - 10 * strike;
        } else if (kind == Fx.A_SKY) {
            float k = smooth(t / 0.12f) * (1 - smooth((t - 0.9f) / 0.1f));
            up = 0.85f * k; in = 0.18f * k; forward = 0.2f * k; tilt = 45 * k;
        } else if (kind == Fx.A_DASH) {
            float k = smooth(t / 0.14f) * (1 - smooth((t - 0.82f) / 0.18f));
            in = 0.3f * k; up = 0.2f * k + fast * 0.012f; forward = 0.6f * k;
        } else if (kind == Fx.A_LIFT) {
            float k = smooth(t / 0.52f) * (1 - smooth((t - 0.86f) / 0.14f));
            up = -0.25f * (1 - smooth(t / 0.3f)) + 0.7f * k; in = -0.1f * k; tilt = 30 * k; roll = -18 * k;
        } else if (kind == Fx.A_CLAW) {
            float k = (float) Math.sin(Math.min(1, t * 1.4f) * Math.PI);
            in = 0.9f * smooth(t / 0.5f) * (1 - smooth((t - 0.6f) / 0.4f)) - 0.15f; up = 0.2f * k; forward = 0.45f * k; roll = -40 * k;
        } else if (kind == Fx.A_POINT || kind == Fx.A_PALM || kind == Fx.A_RAISE) {
            float k = smooth(t / 0.18f) * (1 - smooth((t - 0.88f) / 0.12f));
            in = 0.14f * k; up = (kind == Fx.A_RAISE ? 0.32f : 0.22f) * k + sin * 0.012f; forward = 0.25f * k;
            roll = kind == Fx.A_PALM ? 25 * k : 0;
        }
        pose.pushPose();
        pose.translate(-f * in, up, -forward);
        // ruota attorno alla mano, poi applica la trasformazione standard del braccio
        pose.translate(f * 0.6f, -0.4f, -0.72f);
        pose.mulPose(Axis.XP.rotationDegrees(tilt));
        pose.mulPose(Axis.ZP.rotationDegrees(f * roll));
        pose.translate(-f * 0.6f, 0.4f, 0.72f);
        pose.translate(f * 0.64f, -0.6f, -0.72f);
        pose.mulPose(Axis.YP.rotationDegrees(f * 45));
        pose.translate(-f, 3.6f, 3.5f);
        pose.mulPose(Axis.ZP.rotationDegrees(f * 120));
        pose.mulPose(Axis.XP.rotationDegrees(200));
        pose.mulPose(Axis.YP.rotationDegrees(f * -135));
        pose.translate(f * 5.6f, 0, 0);
        PlayerRenderer renderer = (PlayerRenderer) Minecraft.getInstance().getEntityRenderDispatcher().<AbstractClientPlayer>getRenderer(p);
        if (side == HumanoidArm.RIGHT) renderer.renderRightHand(pose, buffers, light, p);
        else renderer.renderLeftHand(pose, buffers, light, p);
        pose.popPose();
    }

    private static double fovBoost;

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        Player p = Minecraft.getInstance().player;
        if (p == null) return;
        fovBoost += ((supersonic(p) ? 22 : 0) - fovBoost) * 0.08;
        if (fovBoost > 0.1) e.setFOV((float) (e.getFOV() + fovBoost));
        if (ClientEvents.me != null) e.setFOV(e.getFOV() + ClientEvents.kick((float) e.getPartialTick()));
    }
}
