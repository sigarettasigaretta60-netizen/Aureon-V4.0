package com.example.aureon.client;

import com.example.aureon.Aureon;
import com.example.aureon.Fx;
import com.example.aureon.Hero;
import com.example.aureon.Net;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Motore degli effetti: bagliori, onde d'urto, crepe, laser, aure e particelle,
 * tutto con geometria texturizzata disegnata dal client.
 */
@Mod.EventBusSubscriber(modid = Aureon.ID, value = Dist.CLIENT)
public class WorldFx {
    private static ResourceLocation tex(String name) { return new ResourceLocation(Aureon.ID, "textures/fx/" + name + ".png"); }

    private static final ResourceLocation FLAT = tex("flat"), GLOW = tex("glow"), RING = tex("ring"),
            BEAM = tex("beam"), FLARE = tex("flare"), CRACK = tex("crack"), SMOKE = tex("smoke");
    private static final ResourceLocation[] TEXTURES = {FLAT, GLOW, RING, BEAM, FLARE, CRACK, SMOKE};

    private static final class Live {
        final Net.Effect e;
        final int seed;
        int age;
        Live(Net.Effect e, int seed) { this.e = e; this.seed = seed; }
    }

    /** Una particella: scintilla, brace, sbuffo di polvere o di fumo. */
    private static final class Bit {
        Vec3 pos, prev, vel;
        double gravity, drag = 0.93;
        float size, grow;
        int color, life, age;
        ResourceLocation tex = GLOW;
        boolean stretch;
    }

    private static final List<Live> LIVE = new ArrayList<>();
    private static final List<Bit> BITS = new ArrayList<>();
    private static final Map<Integer, Float> BEAM_START = new HashMap<>();
    private static final Random RND = new Random();

    static void add(Net.Effect e) {
        if (e.kind() == Fx.FLOOD_END) { // l'oscurità svanisce prima del tempo
            LIVE.removeIf(l -> l.e.kind() == Fx.FLOOD && l.e.a().distanceToSqr(e.a()) < 4);
            return;
        }
        if (LIVE.size() >= 700) return;
        LIVE.add(new Live(e, RND.nextInt()));
        onSpawn(e);
    }

    static void clear() { LIVE.clear(); BITS.clear(); BEAM_START.clear(); }

    // ================= particelle =================

    private static Bit bit(Vec3 pos, Vec3 vel, float size, int color, int life) {
        Bit b = new Bit();
        b.pos = b.prev = pos; b.vel = vel; b.size = size; b.color = color; b.life = Math.max(2, life);
        if (BITS.size() < 2500) BITS.add(b);
        return b;
    }

    private static double gauss() { return RND.nextGaussian(); }

    private static void sparks(Vec3 at, int n, double speed, int color, boolean upward) {
        for (int i = 0; i < n; i++) {
            Vec3 dir = new Vec3(gauss(), upward ? Math.abs(gauss()) * 0.9 : gauss(), gauss()).normalize();
            Bit b = bit(at, dir.scale(speed * (0.35 + RND.nextDouble())), 0.05f + RND.nextFloat() * 0.07f,
                    RND.nextInt(3) == 0 ? 0xFFF4C0 : color, 14 + RND.nextInt(20));
            b.gravity = 0.04; b.stretch = true;
        }
    }

    private static void embers(Vec3 at, int n, double spread, double rise, int color) {
        for (int i = 0; i < n; i++) {
            Vec3 p = at.add(gauss() * spread, gauss() * spread * 0.6, gauss() * spread);
            Bit b = bit(p, new Vec3(gauss() * 0.01, rise * (0.4 + RND.nextDouble()), gauss() * 0.01),
                    0.05f + RND.nextFloat() * 0.1f, color, 16 + RND.nextInt(20));
            b.drag = 0.99;
        }
    }

    private static void smoke(Vec3 at, Vec3 vel, float size, int color, int life) {
        Bit b = bit(at, vel, size, color, life);
        b.tex = SMOKE; b.drag = 0.88; b.grow = size * 0.04f;
    }

    // ================= eventi =================

    private static void onSpawn(Net.Effect e) {
        float s = e.size();
        if (e.kind() == Fx.IMPACT) {
            sparks(e.a(), (int) Math.min(110, 16 + s * 9), 0.25 + s * 0.065, e.color(), true);
            embers(e.a(), (int) Math.min(60, s * 6), s * 0.35, 0.09, 0xFFC040);
            int puffs = (int) Math.min(44, 8 + s * 4);
            for (int i = 0; i < puffs; i++) {
                double a = Math.PI * 2 * i / puffs + RND.nextDouble() * 0.3;
                double out = 0.08 + s * 0.035 * (0.5 + RND.nextDouble());
                smoke(e.a().add(0, 0.3, 0), new Vec3(Math.cos(a) * out, 0.02 + RND.nextDouble() * 0.06, Math.sin(a) * out),
                        0.5f + Math.min(2.4f, s * 0.22f), RND.nextBoolean() ? 0x9A8A74 : 0x6E6558, 26 + RND.nextInt(24));
            }
        } else if (e.kind() == Fx.STAR) {
            sparks(e.a(), (int) Math.min(30, 6 + s * 5), 0.12 + s * 0.06, e.color(), false);
        }
    }

    static void tick() {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        for (Live l : LIVE) {
            l.age++;
            Net.Effect e = l.e;
            if (e.kind() == Fx.PILLAR) {
                boolean dark = dark(e.color());
                if (dark) smoke(e.a().add(gauss() * e.size(), RND.nextDouble() * 3, gauss() * e.size()), new Vec3(0, 0.15, 0), 1.2f, 0x14081E, 30);
                else embers(e.a().add(0, RND.nextDouble() * 2, 0), 5, e.size() * 0.8, 0.45, e.color());
            } else if (e.kind() == Fx.FLOOD && l.age % 2 == 0) {
                double r = e.size() * Math.min(1, l.age / Math.max(1.0, e.b().x - e.a().x));
                for (int i = 0; i < 6; i++) {
                    double a = RND.nextDouble() * Math.PI * 2;
                    smoke(e.a().add(Math.cos(a) * r, 0.4, Math.sin(a) * r), new Vec3(0, 0.04, 0), 1.6f, 0x0A0410, 34);
                }
            }
        }
        LIVE.removeIf(l -> l.age >= l.e.life());
        for (Bit b : BITS) {
            b.age++;
            b.prev = b.pos;
            b.pos = b.pos.add(b.vel);
            b.vel = b.vel.scale(b.drag).add(0, -b.gravity, 0);
            b.size += b.grow;
        }
        BITS.removeIf(b -> b.age >= b.life);
        for (Player p : mc.level.players()) {
            Net.Sync s = ClientEvents.STATES.get(p.getId());
            if (s != null && !p.isInvisible()) heroParticles(p, s);
        }
    }

    /** Particelle continue degli eroi. L'aura non si vede mai sulla propria visuale in prima persona. */
    private static void heroParticles(Player p, Net.Sync s) {
        var mc = Minecraft.getInstance();
        boolean own = p == mc.player && mc.options.getCameraType().isFirstPerson();
        boolean dark = s.form() == Hero.ECLIPSE, ult = s.form() == Hero.ULTIMATE;
        Vec3 pos = p.position(), mid = pos.add(0, 1, 0);
        if (s.beam()) {
            Vec3 end = aim(p, 1);
            sparks(end, 10, 0.65, 0xFFD040, true);
            embers(end.add(0, 0.5, 0), 6, 1.4, 0.35, 0xFFE070);
            smoke(end, new Vec3(gauss() * 0.09, 0.08, gauss() * 0.09), 1.1f, 0x6E6050, 30);
        }
        if (s.charge() >= 0 && ult && !own) {
            Vec3 fist = p.getEyePosition().add(p.getLookAngle().scale(0.8)).add(0, -0.4, 0);
            for (int i = 0; i < 3; i++) {
                Vec3 from = fist.add(gauss() * 0.8, gauss() * 0.8, gauss() * 0.8);
                Bit b = bit(from, fist.subtract(from).scale(0.18), 0.07f, 0xFFD850, 6);
                b.stretch = true; b.drag = 1;
            }
        }
        if (own) return;
        if (ult) embers(mid, 3, 0.55, 0.09, 0xFFC840);
        if (dark) {
            for (int i = 0; i < 2; i++)
                smoke(pos.add(gauss() * 0.3, RND.nextDouble() * 1.8, gauss() * 0.3), new Vec3(0, 0.025, 0), 0.45f, 0x0C0414, 22);
            embers(mid, 1, 0.5, 0.05, 0x8030E0);
        }
        if (Anims.supersonic(p)) {
            if (dark) smoke(mid, Vec3.ZERO, 0.8f, 0x0C0414, 26);
            else embers(mid, ult ? 14 : 7, 0.25, 0.005, ult ? 0xFFE070 : 0xFFC030);
        }
    }

    // ================= primitive di disegno =================

    private static MultiBufferSource.BufferSource buffers;
    private static Matrix4f matrix;
    private static Vec3 camera, camLeft, camUp;

    private static boolean dark(int color) { return (color >> 16 & 255) + (color >> 8 & 255) + (color & 255) < 200; }

    private static RenderType type(ResourceLocation texture, boolean additive) {
        return additive ? RenderType.eyes(texture) : RenderType.entityTranslucentEmissive(texture);
    }

    /** I colori chiari brillano (additivi), quelli scuri e il fumo coprono lo sfondo. */
    private static void quad(ResourceLocation texture, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, float alpha) {
        if (alpha <= 0.004f) return;
        alpha = Math.min(1, alpha);
        boolean additive = !dark(color) && texture != SMOKE;
        float k = additive ? alpha : 1;
        int r = (int) ((color >> 16 & 255) * k), g = (int) ((color >> 8 & 255) * k), bl = (int) ((color & 255) * k);
        int al = additive ? 255 : (int) (alpha * 255);
        VertexConsumer v = buffers.getBuffer(type(texture, additive));
        Vec3[] q = {a, b, c, d};
        float[] u = {0, 1, 1, 0}, w = {0, 0, 1, 1};
        for (int side = 0; side < (additive ? 2 : 1); side++)
            for (int i = 0; i < 4; i++) {
                int n = side == 0 ? i : 3 - i;
                v.vertex(matrix, (float) q[n].x, (float) q[n].y, (float) q[n].z).color(r, g, bl, al).uv(u[n], w[n])
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF000F0).normal(0, 1, 0).endVertex();
            }
    }

    /** Immagine sempre rivolta verso la telecamera. */
    private static void billboard(ResourceLocation texture, Vec3 p, double size, int color, float alpha, double roll) {
        double c = Math.cos(roll), s = Math.sin(roll);
        Vec3 x = camLeft.scale(-c * size).add(camUp.scale(s * size)), y = camUp.scale(c * size).add(camLeft.scale(s * size));
        quad(texture, p.subtract(x).add(y), p.add(x).add(y), p.add(x).subtract(y), p.subtract(x).subtract(y), color, alpha);
    }

    /** Immagine stesa per terra. */
    private static void flat(ResourceLocation texture, Vec3 p, double radius, double turn, int color, float alpha) {
        Vec3 x = new Vec3(Math.cos(turn) * radius, 0, Math.sin(turn) * radius), z = new Vec3(-x.z, 0, x.x);
        quad(texture, p.subtract(x).subtract(z), p.add(x).subtract(z), p.add(x).add(z), p.subtract(x).add(z), color, alpha);
    }

    /** Immagine perpendicolare a una direzione (anelli lungo il laser). */
    private static void disc(ResourceLocation texture, Vec3 p, Vec3 dir, double radius, int color, float alpha) {
        Vec3 x = dir.cross(new Vec3(0, 1, 0));
        x = x.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : x.normalize();
        Vec3 y = dir.cross(x).normalize().scale(radius);
        x = x.scale(radius);
        quad(texture, p.subtract(x).subtract(y), p.add(x).subtract(y), p.add(x).add(y), p.subtract(x).add(y), color, alpha);
    }

    /** Nastro sfumato tra due punti. */
    private static void ribbon(Vec3 a, Vec3 b, double width, int color, float alpha) {
        Vec3 side = b.subtract(a).cross(camera.subtract(a)).normalize().scale(width);
        quad(BEAM, a.add(side), b.add(side), b.subtract(side), a.subtract(side), color, alpha);
    }

    private static void glowLine(Vec3 a, Vec3 b, double width, int color, float alpha) {
        ribbon(a, b, width * 3.2, color, alpha * 0.4f);
        ribbon(a, b, width * 1.5, color, alpha);
        if (!dark(color)) ribbon(a, b, width * 0.6, 0xFFFFF0, alpha);
    }

    private static void path(Vec3 a, Vec3 b, int parts, double jitter, double width, int color, float alpha, Random rnd) {
        Vec3 last = a;
        for (int i = 1; i <= parts; i++) {
            Vec3 next = a.lerp(b, (double) i / parts);
            if (i < parts) next = next.add((rnd.nextDouble() - 0.5) * jitter, (rnd.nextDouble() - 0.5) * jitter, (rnd.nextDouble() - 0.5) * jitter);
            glowLine(last, next, width, color, alpha);
            last = next;
        }
    }

    private static Vec3 sphere(Vec3 c, double r, double lon, double lat) {
        return c.add(Math.cos(lon) * Math.cos(lat) * r, Math.sin(lat) * r, Math.sin(lon) * Math.cos(lat) * r);
    }

    private static void dome(Vec3 c, double r, int color, float alpha, boolean full) {
        int cols = 28, rows = full ? 12 : 7;
        double low = full ? -Math.PI / 2 : 0, step = (Math.PI / 2 - low) / rows;
        for (int i = 0; i < cols; i++)
            for (int j = 0; j < rows; j++) {
                double a = Math.PI * 2 * i / cols, b = Math.PI * 2 * (i + 1) / cols, u = low + j * step;
                quad(FLAT, sphere(c, r, a, u), sphere(c, r, b, u), sphere(c, r, b, u + step), sphere(c, r, a, u + step),
                        color, alpha * (1 - 0.7f * j / rows));
            }
    }

    private static Vec3 around(Vec3 c, double r, double a, double y) { return c.add(Math.cos(a) * r, y, Math.sin(a) * r); }

    private static void band(Vec3 c, double inner, double outer, double y1, double y2, int color, float alpha) {
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * 2 * i / 48, b = Math.PI * 2 * (i + 1) / 48;
            quad(FLAT, around(c, inner, a, y1), around(c, inner, b, y1), around(c, outer, b, y2), around(c, outer, a, y2), color, alpha);
        }
    }

    // ================= effetti =================

    /** Catena di anelli tra due punti. */
    private static void chain(Vec3 a, Vec3 b, double width, float time) {
        double len = a.distanceTo(b);
        if (len < 0.5) return;
        Vec3 dir = b.subtract(a).normalize(), s = dir.cross(new Vec3(0, 1, 0)).normalize(), u = s.cross(dir).normalize();
        int links = (int) Math.min(22, len / 0.55);
        for (int i = 0; i < links; i++) {
            Vec3 c = a.lerp(b, (i + (time * 0.12) % 1) / links), across = i % 2 == 0 ? s : u, last = null;
            for (int k = 0; k <= 8; k++) {
                double ang = k * Math.PI / 4;
                Vec3 pt = c.add(dir.scale(Math.cos(ang) * 0.36)).add(across.scale(Math.sin(ang) * width));
                if (last != null) {
                    ribbon(last, pt, 0.09, 0x05000A, 1f);
                    ribbon(last, pt, 0.025, 0x9040FF, 0.9f);
                }
                last = pt;
            }
        }
    }

    /** Falce d'ombra: una mezzaluna che avanza. */
    private static void crescent(Vec3 front, Vec3 dir, double width, float alpha) {
        Vec3 side = dir.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 lastOut = null, lastIn = null;
        for (int i = 0; i <= 24; i++) {
            double s = -1 + i / 12.0, thick = width * 0.34 * (1 - s * s) + 0.05;
            Vec3 mid = front.add(side.scale(s * width)).subtract(dir.scale(s * s * width * 0.75)).add(0, s * width * 0.16, 0);
            Vec3 out = mid.add(dir.scale(thick * 0.4)), in = mid.subtract(dir.scale(thick));
            if (lastOut != null) {
                quad(FLAT, lastOut, out, in, lastIn, 0x030008, alpha);
                ribbon(lastOut, out, 0.14, 0x9040FF, alpha);
                ribbon(lastIn, in, 0.3, 0x040008, alpha * 0.8f);
            }
            lastOut = out;
            lastIn = in;
        }
    }

    private static void draw(Live live, float partial) {
        Net.Effect e = live.e;
        float time = live.age + partial, t = Math.min(1, time / e.life()), fade = 1 - t * t;
        float out = Math.max(0, Math.min(1, (e.life() - time) / 8));
        double grow = 1 - Math.pow(1 - Math.min(1, time / 9), 3), size = e.size();
        Vec3 a = e.a(), b = e.b();
        int color = e.color();
        Random rnd = new Random(live.seed + live.age / 2 * 31L);
        boolean dk = dark(color);
        switch (e.kind()) {
            case Fx.SHOCK -> {
                double r = size * (1 - Math.pow(1 - t, 3));
                flat(RING, a.add(0, 0.12, 0), r * 1.15, 0, color, fade);
                flat(RING, a.add(0, 0.2, 0), r * 0.82, 0, dk ? color : 0xFFF8D0, fade * 0.55f);
                flat(GLOW, a.add(0, 0.1, 0), r, 0, color, fade * fade * 0.35f);
                band(a, r * 0.98, r * 1.02, 0.1, 0.1 + fade * Math.min(2.5, size * 0.18), color, fade * 0.3f);
            }
            case Fx.DOME -> {
                double r = size * grow;
                dome(a, r, color, (dk ? 0.5f : 0.16f) * out, false);
                dome(a, r * 0.97, color, (dk ? 0.25f : 0.09f) * out, false);
                flat(RING, a.add(0, 0.15, 0), r * 1.16, 0, dk ? 0x7020C0 : color, out);
                if (time < 7 && !dk) billboard(GLOW, a.add(0, 1, 0), size * 0.9, color, (7 - time) / 7, 0);
            }
            case Fx.PILLAR -> {
                float al = out * Math.min(1, time / 4);
                double w = size * grow * (1 + 0.08 * Math.sin(time * 1.7));
                Vec3 top = a.add(0, 60, 0);
                ribbon(a, top, w * 2.6, color, al * 0.5f);
                ribbon(a, top, w * 1.3, color, al * 0.85f);
                if (!dk) ribbon(a, top, w * 0.55, 0xFFFFF4, al);
                flat(GLOW, a.add(0, 0.12, 0), w * 4.5, 0, color, al * 0.8f);
                for (int i = 0; i < 4; i++) {
                    double k = (time * 0.045 + i * 0.25) % 1;
                    flat(RING, a.add(0, k * 14, 0), w * (1.4 + k * 2), time * 0.1, color, al * (float) (1 - k));
                }
            }
            case Fx.BOLT -> {
                path(a, b, 11, a.distanceTo(b) * 0.2, size * 0.45, color, fade, rnd);
                billboard(GLOW, b, size * 4, color, fade * 0.7f, 0);
            }
            case Fx.TENDRIL -> { // saetta nera spezzata
                Vec3 mid = a.lerp(b, grow);
                path(a, mid, 9, a.distanceTo(b) * 0.14, size * 0.9, 0x06000C, Math.min(1, fade * 2), rnd);
                path(a, mid, 9, a.distanceTo(b) * 0.1, size * 0.16, 0x9040FF, fade, rnd);
                billboard(GLOW, mid, size * 5, 0x7A28E0, fade, 0);
            }
            case Fx.LANCE -> {
                Vec3 dir = a.subtract(b).normalize();
                ribbon(b, a, size * 3.4, color, 0.45f);
                ribbon(b, a, size * 1.5, color, 0.95f);
                ribbon(b, a, size * 0.6, 0xFFFFF4, 1f);
                Vec3 s = dir.cross(new Vec3(0, 1, 0)).normalize(), u = s.cross(dir).normalize();
                for (Vec3 n : new Vec3[]{s, s.scale(-1), u, u.scale(-1)})
                    ribbon(a, a.subtract(dir.scale(1.1)).add(n.scale(0.42)), 0.09, color, 0.9f);
                billboard(FLARE, a, 1.3, 0xFFF4C0, 1f, time);
                billboard(GLOW, a, 1.1, color, 0.8f, 0);
            }
            case Fx.BLADE -> {
                double spin = (live.seed % 10) + Minecraft.getInstance().level.getGameTime() * 0.9 + partial;
                flat(RING, a, size, spin, color, 1f);
                for (int i = 0; i < 3; i++) {
                    double an = spin + i * Math.PI * 2 / 3;
                    Vec3 tipOut = around(a, size * 1.5, an, 0), trail = around(a, size * 0.5, an - 1.1, 0);
                    glowLine(tipOut, trail, 0.055, color, 1f);
                }
                billboard(GLOW, a, size * 1.6, color, 0.75f, 0);
                billboard(FLARE, a, size, 0xFFFFF0, 0.9f, spin);
            }
            case Fx.CRESCENT -> crescent(a, b.subtract(a).normalize(), size, Math.min(1, fade * 2));
            case Fx.HAND -> hand(a, b, size, time, out, live.seed % 7);
            case Fx.CHAIN -> chain(a, b, size, Minecraft.getInstance().level.getGameTime() + partial);
            case Fx.SUN -> {
                double spin = Minecraft.getInstance().level.getGameTime() + partial;
                billboard(GLOW, a, size * 3.2, 0xFF5A00, 0.7f, 0);
                billboard(GLOW, a, size * 1.9, color, 1f, 0);
                billboard(GLOW, a, size * 1.0, 0xFFFFF0, 1f, 0);
                billboard(FLARE, a, size * 3, color, 0.85f, spin * 0.09);
                billboard(FLARE, a, size * 2.1, 0xFFF4C0, 0.8f, -spin * 0.13);
                dome(a, size * 0.8, color, 0.22f, true);
                flat(RING, a, size * 1.7, spin * 0.2, color, 0.9f);
                disc(RING, a, new Vec3(Math.cos(spin * 0.11), 0.4, Math.sin(spin * 0.11)).normalize(), size * 2.1, 0xFFE070, 0.75f);
            }
            case Fx.ORB -> {
                double pulse = 1 + 0.08 * Math.sin(time * 1.3);
                if (dk) {
                    billboard(SMOKE, a, size * 1.8 * pulse, color, 0.75f, time * 0.12);
                    billboard(SMOKE, a, size * 1.3 * pulse, color, 0.8f, -time * 0.17);
                } else {
                    billboard(GLOW, a, size * 2 * pulse, color, 0.65f, 0);
                    billboard(GLOW, a, size * 0.8 * pulse, 0xFFF4C8, 0.35f, 0);
                }
                for (int i = 0; i < 2; i++) {
                    double y = Math.sin(time * 0.55 + i * 3) * size * 0.55;
                    flat(RING, a.add(0, y, 0), size * 1.35, time * 0.3, dk ? 0x8030E0 : color, 0.9f);
                }
            }
            case Fx.LINK -> {
                path(a, b, 7, 0.28, size, color, Math.min(1, fade * 2), rnd);
                billboard(GLOW, b, size * 6, color, fade * 0.6f, 0);
            }
            case Fx.STAR -> {
                billboard(FLARE, a, size * (1 + 1.3 * t), color, fade, live.seed % 7 + time * 0.05);
                billboard(GLOW, a, size * 1.5 * fade, color, fade * 0.8f, 0);
                billboard(FLARE, a, size * 0.8 * fade, 0xFFFFFF, fade, -time * 0.1);
            }
            case Fx.IMPACT -> {
                Vec3 ground = a.add(0, 0.08, 0);
                if (time < 8) {
                    float k = 1 - time / 8;
                    billboard(GLOW, a.add(0, 0.6, 0), size * (1.1 + time * 0.22), color, k, 0);
                    billboard(FLARE, a.add(0, 0.8, 0), size * (1.4 + time * 0.3), 0xFFF4C0, k, live.seed % 5);
                    ribbon(a, a.add(0, size * 2.2 + time, 0), size * 0.3 * k, 0xFFF0B0, k);
                }
                float cool = Math.max(0, 1 - time / e.life());
                flat(CRACK, ground, size * 1.35 * Math.min(1, time / 3), live.seed % 7, 0xFF8A10, cool);
                flat(CRACK, ground.add(0, 0.02, 0), size * 0.8, live.seed % 7, 0xFFF0A0, cool * cool * cool);
                if (time < 16) {
                    double k = 1 - Math.pow(1 - time / 16, 3);
                    flat(RING, ground.add(0, 0.25, 0), size * 2.6 * k, 0, color, 1 - time / 16);
                }
                if (time > 4 && time < 24) {
                    double k = (time - 4) / 20;
                    flat(RING, ground.add(0, 0.45, 0), size * 3.4 * k, 1, 0xFFE9A0, (float) (1 - k) * 0.6f);
                }
            }
            case Fx.SILHOUETTE -> silhouette(a, b.subtract(a), Math.min(1, fade * 3));
            case Fx.FLOOD -> {
                double spread = Math.max(1, b.x - a.x), r = size * Math.min(1, time / spread);
                float alpha = Math.max(0, Math.min(0.92f, (e.life() - time) / 30));
                band(a, 0, r, 0.07, 0.07, 0x000000, alpha);
                band(a, r, r * 1.02, 0.07, 2.5, 0x0A0012, alpha * 0.8f);
                flat(RING, a.add(0, 0.14, 0), r * 1.16, 0, 0x8030E0, alpha);
                dome(a, r, 0x05000A, alpha * 0.22f, false);
                for (int i = 0; i < 36; i++) { // fili d'ombra che salgono dal terreno
                    double ang = i * 2.4, d = r * ((i * 0.37) % 1), h = 1 + Math.sin(time * 0.15 + i) * 0.8;
                    Vec3 base = around(a, d, ang, 0);
                    ribbon(base, base.add(Math.sin(time * 0.1 + i) * 0.4, h * 2.2, 0), 0.24, 0x000000, alpha);
                }
            }
            default -> {}
        }
    }

    /** Sagoma umana piatta a terra, allungata come un'ombra. */
    private static void silhouette(Vec3 at, Vec3 forward, float alpha) {
        Vec3 f = forward.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : forward.normalize();
        Vec3 s = new Vec3(-f.z, 0, f.x), o = at.add(0, 0.09, 0);
        double[][] parts = {{-0.18, 0, -0.14, 1.0, 0.2}, {0.18, 0, 0.14, 1.0, 0.2}, {0, 1.0, 0, 1.9, 0.55},
                {-0.3, 1.8, -0.85, 0.9, 0.17}, {0.3, 1.8, 0.85, 0.9, 0.17}, {0, 1.95, 0, 2.45, 0.42}};
        for (double[] q : parts) {
            Vec3 a = o.add(s.scale(q[0])).add(f.scale(q[1])), b = o.add(s.scale(q[2])).add(f.scale(q[3]));
            Vec3 w = b.subtract(a).normalize().cross(new Vec3(0, 1, 0)).scale(q[4] / 2);
            quad(FLAT, a.add(w), b.add(w), b.subtract(w), a.subtract(w), 0x000000, alpha);
        }
        flat(SMOKE, o.add(f.scale(1.2)).add(0, 0.02, 0), 1.6, 0, 0x05000A, alpha * 0.6f);
    }

    // ================= eroi =================

    private static void hero(Player p, Net.Sync s, float partial) {
        Minecraft mc = Minecraft.getInstance();
        boolean own = p == mc.player && mc.options.getCameraType().isFirstPerson();
        Vec3 eye = p.getEyePosition(partial), look = p.getViewVector(partial);
        Vec3 right = look.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 hands = eye.add(look.scale(0.9)).add(0, -0.35, 0);
        float time = p.tickCount + partial;
        Random rnd = new Random(p.getId() * 77L + p.tickCount);
        if (s.charge() >= 0 && !own) {
            float c = Math.min(1, s.charge() / Hud.chargeTicks(s.form()));
            Vec3 fist = hands.add(right.scale(0.45));
            billboard(GLOW, fist, 0.3 + 0.6 * c, 0xFFC020, 0.4f + 0.6f * c, 0);
            billboard(FLARE, fist, 0.2 + 0.9 * c, 0xFFF0A0, c, time * 0.2);
            if (s.form() == Hero.ULTIMATE)
                for (int i = 0; i < 2 + c * 6; i++)
                    path(fist, fist.add(rnd.nextGaussian() * 0.45 * (c + 0.3), rnd.nextGaussian() * 0.45 * (c + 0.3),
                            rnd.nextGaussian() * 0.45 * (c + 0.3)), 4, 0.17, 0.01, 0xFFE060, 0.9f, rnd);
        }
        if (s.beam()) sunPillar(p, hands, partial, time, rnd);
        else BEAM_START.remove(p.getId());
        if (own) return;
        if (Anims.supersonic(p)) flight(p, s, partial, time);
        if (s.form() == Hero.ULTIMATE) solarAura(p, partial, time);
        if (s.form() == Hero.ECLIPSE) eclipseAura(p, partial, time, rnd);
    }

    /** Scie e onde sonore del volo supersonico. */
    private static void flight(Player p, Net.Sync s, float partial, float time) {
        Vec3 mid = p.getPosition(partial).add(0, 1, 0);
        Vec3 v = p.position().subtract(new Vec3(p.xOld, p.yOld, p.zOld));
        if (v.lengthSqr() < 0.1) return;
        Vec3 dir = v.normalize(), side = dir.cross(new Vec3(0, 1, 0)).normalize(), up = side.cross(dir).normalize();
        int color = s.form() == Hero.ECLIPSE ? 0x7A28E0 : 0xFFC830;
        double len = Math.min(14, 3 + v.length() * 2.5);
        glowLine(mid, mid.subtract(dir.scale(len)), 0.16, color, 0.75f);
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + time * 0.25;
            Vec3 o = side.scale(Math.cos(a) * 0.65).add(up.scale(Math.sin(a) * 0.65));
            ribbon(mid.add(o), mid.add(o.scale(1.7)).subtract(dir.scale(len * 0.6)), 0.035, 0xFFFFF0, 0.55f);
        }
        for (int i = 0; i < 2; i++) {
            double k = (time * 0.09 + i * 0.5) % 1;
            disc(RING, mid.subtract(dir.scale(k * len * 0.7)), dir, 0.8 + k * 2.2, color, (float) (1 - k) * 0.8f);
        }
    }

    /** Frammento a rombo sospeso, usato nelle aure. */
    private static void shard(Vec3 c, Vec3 side, double h, double w, int color, float alpha) {
        Vec3 up = new Vec3(0, h, 0), x = side.scale(w);
        quad(FLAT, c.add(up), c.add(x), c.subtract(up), c.subtract(x), color, alpha);
    }

    private static void eclipseAura(Player p, float partial, float time, Random rnd) {
        Vec3 base = p.getPosition(partial);
        Vec3 look = p.getViewVector(partial).multiply(1, 0, 1).normalize();
        Vec3 side = new Vec3(-look.z, 0, look.x);
        for (int i = 0; i < 9; i++) { // schegge di buio in orbita
            double a = i * Math.PI * 2 / 9 - time * 0.07, r = 1.15 + 0.2 * Math.sin(i * 2.1);
            Vec3 c = around(base, r, a, 1.0 + 0.75 * Math.sin(time * 0.09 + i * 1.9));
            Vec3 t = new Vec3(-Math.sin(a), 0, Math.cos(a));
            shard(c, t, 0.34, 0.12, 0x040008, 0.95f);
            ribbon(c.add(0, 0.36, 0), c.add(t.scale(0.13)), 0.02, 0x9040FF, 0.9f);
            ribbon(c.add(t.scale(0.13)), c.add(0, -0.36, 0), 0.02, 0x9040FF, 0.9f);
        }
        Vec3 head = base.add(0, 1.75, 0).subtract(look.scale(0.35)); // mezzaluna nera dietro la testa
        Vec3 last = null, lastIn = null;
        for (int i = 0; i <= 20; i++) {
            double a = -0.55 + i * (Math.PI + 1.1) / 20, thick = 0.2 * Math.sin(Math.PI * i / 20.0) + 0.02;
            Vec3 dir = side.scale(Math.cos(a)).add(0, Math.sin(a), 0);
            Vec3 out = head.add(dir.scale(0.72)), in = head.add(dir.scale(0.72 - thick));
            if (last != null) {
                quad(FLAT, last, out, in, lastIn, 0x030006, 0.95f);
                ribbon(last, out, 0.025, 0x9040FF, 1f);
            }
            last = out;
            lastIn = in;
        }
        flat(SMOKE, base.add(0, 0.06, 0), 2.3, time * 0.02, 0x05000A, 0.85f);
        flat(SMOKE, base.add(0, 0.08, 0), 1.6, -time * 0.035, 0x05000A, 0.8f);
        for (int i = 0; i < 5; i++) { // anello spezzato
            for (int k = 0; k < 6; k++) {
                double a = i * Math.PI * 2 / 5 + time * 0.04 + k * 0.13;
                ribbon(around(base, 1.75, a, 0.12), around(base, 1.75, a + 0.13, 0.12), 0.05, 0x8030E0, 0.85f);
            }
        }
    }

    /** Aura solare: aureola a raggi, schegge di luce in orbita e sigillo a terra. */
    private static void solarAura(Player p, float partial, float time) {
        Vec3 base = p.getPosition(partial);
        Vec3 look = p.getViewVector(partial).multiply(1, 0, 1).normalize();
        Vec3 side = new Vec3(-look.z, 0, look.x);
        Vec3 up = new Vec3(0, 1, 0);
        billboard(GLOW, base.add(0, 1.1, 0).subtract(look.scale(0.5)), 2.1 + 0.12 * Math.sin(time * 0.3), 0xFFB030, 0.28f, 0);
        Vec3 halo = base.add(0, 1.85, 0).subtract(look.scale(0.4));
        disc(RING, halo, look, 0.78, 0xFFD850, 1f);
        disc(RING, halo, look, 0.55, 0xFFFFF0, 0.7f);
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8 + time * 0.025, len = i % 2 == 0 ? 0.75 : 0.42;
            Vec3 dir = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            glowLine(halo.add(dir.scale(0.72)), halo.add(dir.scale(0.72 + len + 0.08 * Math.sin(time * 0.4 + i))), 0.025, 0xFFD040, 0.85f);
        }
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI / 5 + time * 0.085, r = 1.25 + 0.18 * Math.sin(i * 1.7);
            Vec3 c = around(base, r, a, 1.05 + 0.8 * Math.sin(time * 0.11 + i * 2.3));
            Vec3 t = new Vec3(-Math.sin(a), 0, Math.cos(a));
            shard(c, t, 0.3, 0.1, 0xFFC830, 0.95f);
            shard(c, t, 0.17, 0.05, 0xFFFFF0, 1f);
            billboard(GLOW, c, 0.35, 0xFFB020, 0.6f, 0);
        }
        flat(GLOW, base.add(0, 0.07, 0), 2.6, 0, 0xFFA820, 0.5f);
        flat(RING, base.add(0, 0.10, 0), 2.1, time * 0.03, 0xFFD040, 0.9f);
        flat(RING, base.add(0, 0.12, 0), 1.45, -time * 0.05, 0xFFF4C0, 0.8f);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4 - time * 0.04;
            glowLine(around(base, 1.3, a, 0.12), around(base, 2.15, a, 0.12), 0.03, 0xFFD040, 0.8f);
        }
    }

    /** Punto a terra che il giocatore sta mirando (per la colonna di sole). */
    static Vec3 aim(Player p, float partial) {
        Vec3 eye = p.getEyePosition(partial), far = eye.add(p.getViewVector(partial).scale(48));
        var hit = p.level().clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.MISS) return hit.getLocation();
        var down = p.level().clip(new ClipContext(far, far.add(0, -64, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return down.getType() == HitResult.Type.MISS ? far : down.getLocation();
    }

    /** Ultimate X: colonna di sole che cade dal cielo sul punto mirato. */
    private static void sunPillar(Player p, Vec3 hand, float partial, float time, Random rnd) {
        Vec3 end = aim(p, partial), top = end.add(0, 70, 0);
        float age = time - BEAM_START.computeIfAbsent(p.getId(), id -> time);
        double ramp = Math.min(1, Math.max(0.1, age / 8)), pulse = ramp * (1 + 0.14 * Math.sin(time * 2.4));
        glowLine(p.getPosition(partial).add(0, 2.6, 0), p.getPosition(partial).add(0, 24, 0), 0.07, 0xFFC830, 0.7f);
        ribbon(end, top, 6.5 * pulse, 0xFF4A00, 0.28f);
        ribbon(end, top, 3.8 * pulse, 0xFF8C00, 0.5f);
        ribbon(end, top, 2.3 * pulse, 0xFFC400, 0.8f);
        ribbon(end, top, 1.3 * pulse, 0xFFF060, 1f);
        ribbon(end, top, 0.6 * pulse, 0xFFFFFF, 1f);
        for (int i = 0; i < 6; i++) { // anelli che scendono lungo la colonna
            double y = 34 - (time * 1.1 + i * 6) % 34;
            flat(RING, end.add(0, y, 0), 2.3 * pulse, time * 0.1 + i, 0xFFD820, 0.85f);
        }
        for (int i = 0; i < 5; i++) {
            Vec3 a = end.add(rnd.nextGaussian() * 1.6, rnd.nextDouble() * 14, rnd.nextGaussian() * 1.6);
            path(a, a.add(rnd.nextGaussian() * 1.2, -3 - rnd.nextDouble() * 3, rnd.nextGaussian() * 1.2), 6, 1.4, 0.03, 0xFFF080, 0.9f, rnd);
        }
        Vec3 ground = end.add(0, 0.15, 0);
        flat(GLOW, ground, 8 * pulse, 0, 0xFF9800, 0.9f);
        flat(RING, ground.add(0, 0.05, 0), 4.6 * pulse, time * 0.12, 0xFFD000, 1f);
        flat(RING, ground.add(0, 0.1, 0), 3.0 * pulse, -time * 0.2, 0xFFF4C0, 0.9f);
        flat(FLARE, ground.add(0, 0.2, 0), 7 * pulse, time * 0.08, 0xFFE060, 0.9f);
        billboard(GLOW, end.add(0, 1, 0), 4.2 * pulse, 0xFFB020, 0.85f, 0);
        billboard(FLARE, end.add(0, 1.2, 0), 5 * pulse, 0xFFF4C0, 0.8f, time * 0.15);
        for (int i = 0; i < 16; i++) {
            Vec3 ray = new Vec3(rnd.nextGaussian(), Math.abs(rnd.nextGaussian()) * 0.7, rnd.nextGaussian()).normalize();
            ribbon(end, end.add(ray.scale(2.5 + rnd.nextDouble() * 4)), 0.16, 0xFFE860, 0.85f);
        }
    }

    /** Mano gigante d'ombra: palmo e cinque dita che si chiudono. */
    private static void hand(Vec3 base, Vec3 toward, double height, float time, float alpha, int seed) {
        Vec3 face = toward.subtract(base).multiply(1, 0, 1);
        face = face.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : face.normalize();
        Vec3 side = new Vec3(-face.z, 0, face.x), up = new Vec3(0, 1, 0);
        double rise = Math.min(1, time / 8), curl = Math.max(0, Math.min(1, (time - 10) / 22));
        Vec3 wrist = base.subtract(face.scale(0.9)).add(0, height * 0.55 * rise - height * 0.55, 0);
        Vec3 palm = wrist.add(0, height * 0.62, 0);
        double w = height * 0.26;
        quad(FLAT, palm.subtract(side.scale(w)), palm.add(side.scale(w)), wrist.add(side.scale(w * 0.55)), wrist.subtract(side.scale(w * 0.55)), 0x020005, alpha);
        flat(SMOKE, base.add(0, 0.1, 0), height * 0.8, seed, 0x0A0414, alpha);
        for (int f = 0; f < 5; f++) {
            boolean thumb = f == 4;
            double spread = thumb ? 1.35 : -0.75 + f * 0.5;
            Vec3 joint = thumb ? wrist.add(0, height * 0.22, 0).add(side.scale(w * 0.8)) : palm.add(side.scale((f - 1.5) * w * 0.6));
            double bend = 0.15;
            for (int k = 0; k < 3; k++) {
                double len = height * (thumb ? 0.17 : f == 0 || f == 3 ? 0.19 : 0.23) * (1 - k * 0.14);
                bend += curl * 0.85;
                Vec3 dir = up.scale(Math.cos(bend)).add(face.scale(Math.sin(bend))).add(side.scale(spread * 0.22 * (1 - curl))).normalize();
                Vec3 next = joint.add(dir.scale(len));
                double thick = w * (0.27 - k * 0.055);
                Vec3 x = dir.cross(camera.subtract(joint)).normalize().scale(thick);
                quad(FLAT, joint.add(x), next.add(x.scale(k == 2 ? 0.1 : 0.85)), next.subtract(x.scale(k == 2 ? 0.1 : 0.85)), joint.subtract(x), 0x020005, alpha);
                ribbon(joint.add(x), next.add(x.scale(0.6)), 0.035, 0x8030E0, alpha);
                ribbon(joint.subtract(x), next.subtract(x.scale(0.6)), 0.035, 0x8030E0, alpha);
                joint = next;
            }
        }
    }

    /** Quadrato 5x5 (7x7 in ultimate) dove la telecinesi prenderebbe il terreno. */
    private static void slabPreview(Minecraft mc, float partial) {
        Net.Sync me = ClientEvents.me;
        var p = mc.player;
        if (me == null || p == null || me.form() == Hero.ECLIPSE || me.grip() || me.cd()[3] > 0 || mc.options.hideGui) return;
        var r = p.pick(16, partial, false);
        if (!(r instanceof BlockHitResult b) || r.getType() != HitResult.Type.BLOCK || b.getDirection() != net.minecraft.core.Direction.UP) return;
        Vec3 eye = p.getEyePosition(partial), look = p.getViewVector(partial);
        for (var e : mc.level.entitiesForRendering())
            if (e != p && e instanceof LivingEntity && e.distanceToSqr(p) < 17 * 17
                    && e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > 0.96) return;
        int half = me.form() == Hero.ULTIMATE ? 3 : 2;
        double x1 = b.getBlockPos().getX() - half, z1 = b.getBlockPos().getZ() - half, side = half * 2 + 1;
        double y = b.getBlockPos().getY() + 1.03;
        Vec3 a = new Vec3(x1, y, z1), c = new Vec3(x1 + side, y, z1 + side);
        Vec3 d = new Vec3(x1 + side, y, z1), f = new Vec3(x1, y, z1 + side);
        float pulse = 0.75f + 0.25f * (float) Math.sin((p.tickCount + partial) * 0.3);
        quad(FLAT, a, d, c, f, 0xFFC020, 0.12f * pulse);
        glowLine(a, d, 0.05, 0xFFD840, pulse);
        glowLine(d, c, 0.05, 0xFFD840, pulse);
        glowLine(c, f, 0.05, 0xFFD840, pulse);
        glowLine(f, a, 0.05, 0xFFD840, pulse);
    }

    private static void drawBits(float partial) {
        for (Bit b : BITS) {
            Vec3 pos = b.prev.lerp(b.pos, partial);
            float t = (b.age + partial) / b.life, fade = Math.max(0, 1 - t * t);
            if (b.stretch) ribbon(pos, pos.subtract(b.vel.scale(2.2)), b.size, b.color, fade);
            else if (b.tex == SMOKE) billboard(SMOKE, pos, b.size, b.color, fade * 0.7f * Math.min(1, (b.age + partial) / 3), b.size * 3);
            else billboard(b.tex, pos, b.size * 2, b.color, fade, 0);
        }
    }

    // un buffer separato per ogni texture: poche chiamate di disegno anche con molti effetti
    private static MultiBufferSource.BufferSource createBuffers() {
        // mappa ordinata di fastutil: prima le trasparenze scure, poi i bagliori
        var map = new Object2ObjectLinkedOpenHashMap<RenderType, BufferBuilder>();
        for (ResourceLocation t : TEXTURES) map.put(type(t, false), new BufferBuilder(1536));
        for (ResourceLocation t : TEXTURES) map.put(type(t, true), new BufferBuilder(1536));
        return MultiBufferSource.immediateWithBuffers(map, new BufferBuilder(256));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (buffers == null) buffers = createBuffers();
        Camera cam = e.getCamera();
        camera = cam.getPosition();
        Vector3f l = cam.getLeftVector(), u = cam.getUpVector();
        camLeft = new Vec3(l.x(), l.y(), l.z());
        camUp = new Vec3(u.x(), u.y(), u.z());
        var pose = e.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        matrix = pose.last().pose();
        float partial = e.getPartialTick();
        slabPreview(mc, partial);
        for (Live live : LIVE) draw(live, partial);
        drawBits(partial);
        for (Player p : mc.level.players()) {
            Net.Sync s = ClientEvents.STATES.get(p.getId());
            if (s != null && !p.isInvisible()) hero(p, s, partial);
        }
        buffers.endBatch();
        pose.popPose();
    }
}
