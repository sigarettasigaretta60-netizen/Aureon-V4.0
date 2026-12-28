package com.example.aureon;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import java.util.*;
import java.util.function.BooleanSupplier;

public class Abilities {
    /** Un task gira ogni tick finché restituisce false. */
    private static final List<BooleanSupplier> TASKS = new ArrayList<>();

    public static void tickTasks() {
        for (BooleanSupplier t : new ArrayList<>(TASKS)) if (t.getAsBoolean()) TASKS.remove(t);
    }

    public static void schedule(BooleanSupplier task) { TASKS.add(task); }

    public static double chargeSeconds(int form) { return Cfg.get(form == Hero.ULTIMATE ? "supernovaChargeSeconds" : "punchChargeSeconds"); }

    public static void clear() { TASKS.clear(); SHADOWED.clear(); CASTING.clear(); DARK_ACTIVE.clear(); }

    // ---------- input ----------
    public static void key(ServerPlayer p, int slot, boolean down) {
        if (!Hero.isHero(p) || !p.isAlive() || p.isSpectator() || slot < 0 || slot > 6) return;
        Hero h = Hero.of(p);
        if (slot == 6) { // M1: lancia chi stai tenendo
            if (down && h.grip != null) throwGrip(p, h, false);
            if (down && h.slab != null) h.slab.thrown = true;
            return;
        }
        if (!down) {
            if (slot == 0 && h.charge >= 0) punch(p, h);
            if (slot == 1 && h.beam) stopBeam(h);
            if (slot == 2) h.novaHeld = false;
            if (slot == 3 && h.grip != null && h.grip.ult) throwGrip(p, h, false);
            if (slot == 3 && h.slab != null) h.slab.thrown = true;
            h.sync(p);
            return;
        }
        if (slot == 5) { ultimate(p, h); return; }
        if (h.cd[slot] > 0 || CASTING.contains(p.getUUID())) return;
        boolean ult = h.form == Hero.ULTIMATE, dark = h.form == Hero.ECLIPSE;
        boolean used = true;
        switch (slot) {
            case 0 -> { if (dark) used = castPoint(p); else if (p.isShiftKeyDown()) { used = false; combo(p, h); }
                else { h.charge = 0; used = false; } }
            case 1 -> {
                if (dark) {
                    if (DARK_ACTIVE.contains(p.getUUID())) { say(p, "msg.aureon.darkness"); used = false; }
                    else speakThen(p, Aureon.DARKNESS_VOICE.get(), 68, () -> darkness(p));
                } else if (ult) { h.beam = true; h.beamTime = 0; h.nextShock = 0; used = false; }
                else sunLance(p);
            }
            case 2 -> {
                if (dark) used = shadowHands(p);
                else if (p.isShiftKeyDown()) { used = false; cataclysm(p, h); }
                else if (ult) starfall(p);
                else haloBlades(p);
            }
            case 3 -> {
                if (dark) used = castChains(p);
                else { if (h.grip == null && h.slab == null && !liftBlocks(p, h, ult)) startGrip(p, h, ult); used = false; }
            }
            case 4 -> { if (dark) eclipseWave(p); else if (ult) miniSun(p); else cometDash(p); }
        }
        if (used) startCooldown(h, slot);
        h.sync(p);
    }

    private static void stopBeam(Hero h) {
        h.beam = false;
        h.cd[1] = (int) (Cfg.get("cooldownX") * 20);
    }

    private static void startCooldown(Hero h, int slot) {
        String k = (h.form == Hero.ECLIPSE ? "darkCooldown" : "cooldown") + "ZXCVB".charAt(slot);
        h.cd[slot] = (int) (Cfg.get(k) * 20);
    }

    private static void ultimate(ServerPlayer p, Hero h) {
        if (h.form != Hero.NORMAL || h.meter < 100) return;
        float before = p.getMaxHealth();
        h.form = Hero.ULTIMATE;
        h.applyHealth(p);
        p.heal(p.getMaxHealth() - before);
        ServerLevel l = p.serverLevel();
        Fx.sound(l, p.position(), Aureon.VOICE.get(), 4f, 1f);
        Fx.sound(l, p.position(), Aureon.ASCEND.get(), 4f, 1f);
        Fx.anim(p, Fx.A_ULT, 40);
        Fx.effect(l, Fx.PILLAR, p.position(), p.position(), 3f, 0xFFE040, 60);
        Fx.effect(l, Fx.DOME, p.position(), p.position(), 12f, 0xFFD020, 30);
        Fx.screen(l, p.position(), 2.5f, 0xFFF26B);
        Fx.boom(l, p.position().add(0, 1, 0), 7);
        for (LivingEntity e : around(p, p.position(), 9)) knock(e, e.position().subtract(p.position()), 1.8, 0.6);
        h.sync(p);
    }

    // ---------- utilità ----------
    static boolean valid(ServerPlayer p, Entity e) {
        if (e == p || !(e instanceof LivingEntity le) || !le.isAlive() || e instanceof ArmorStand) return false;
        if (e instanceof TamableAnimal t && p.getUUID().equals(t.getOwnerUUID())) return false;
        if (e instanceof Player o) return !o.isCreative() && !o.isSpectator() && p.canHarmPlayer(o);
        return true;
    }

    private static List<LivingEntity> around(ServerPlayer p, Vec3 c, double r) {
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r),
                e -> valid(p, e) && e.distanceToSqr(c) <= r * r);
    }

    /** Nemici entro range e dentro un cono davanti al giocatore, il più vicino per primo. */
    private static List<LivingEntity> cone(ServerPlayer p, double range, double minDot) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        List<LivingEntity> list = new ArrayList<>(around(p, eye, range + 1));
        list.removeIf(e -> {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            boolean close = e.getBoundingBox().inflate(0.4).clip(eye, eye.add(look.scale(range))).isPresent();
            return !close && to.normalize().dot(look) < minDot || !p.hasLineOfSight(e);
        });
        list.sort(Comparator.comparingDouble(p::distanceToSqr));
        return list;
    }

    private static void hurt(ServerPlayer p, LivingEntity e, double dmg) {
        if (dmg <= 0 || !valid(p, e)) return;
        e.invulnerableTime = 0;
        e.hurt(p.damageSources().playerAttack(p), (float) dmg);
    }

    private static void knock(Entity e, Vec3 dir, double power, double up) {
        Vec3 v = new Vec3(dir.x, 0, dir.z).normalize().scale(power);
        e.setDeltaMovement(v.x, up, v.z);
        e.hurtMarked = true;
    }

    private static void effect(LivingEntity e, net.minecraft.world.effect.MobEffect m, int ticks, int amp) {
        e.addEffect(new MobEffectInstance(m, ticks, amp));
    }

    private static HitResult look(ServerPlayer p, double range) {
        Vec3 a = p.getEyePosition();
        return p.level().clip(new ClipContext(a, a.add(p.getLookAngle().scale(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
    }

    private static boolean gone(ServerPlayer p, Entity e) {
        return !p.isAlive() || p.hasDisconnected() || !e.isAlive() || e.level() != p.level();
    }

    private static boolean boss(Entity e) { return e.getType().is(Tags.EntityTypes.BOSSES); }

    private static void hold(Entity e, Vec3 at) {
        e.teleportTo(at.x, at.y, at.z);
        e.setDeltaMovement(Vec3.ZERO);
        e.fallDistance = 0;
        e.hurtMarked = true;
        // evita che il server espella per "volo" un giocatore sospeso
        if (e instanceof ServerPlayer o) o.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 10, 0, false, false));
    }

    /** Guida l'eroe con la velocità invece del teletrasporto: movimento fluido e visuale libera. */
    private static void steer(ServerPlayer p, Vec3 goal) {
        Vec3 v = goal.subtract(p.position()).scale(0.5);
        if (v.length() > 2) v = v.normalize().scale(2);
        p.setDeltaMovement(v);
        p.hurtMarked = true;
        p.fallDistance = 0;
    }

    /** Sposta solo se il punto è libero, così nessuno finisce dentro i blocchi. */
    private static void holdIfFree(Entity e, Vec3 at) {
        boolean free = e.level().noCollision(e, e.getBoundingBox().move(at.subtract(e.position())));
        hold(e, free ? at : e.position());
    }

    // ---------- forma solare ----------
    private static void punch(ServerPlayer p, Hero h) {
        float c = (float) Math.min(1, h.charge / (chargeSeconds(h.form) * 20));
        h.charge = -1;
        startCooldown(h, 0);
        boolean ult = h.form == Hero.ULTIMATE;
        ServerLevel l = p.serverLevel();
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        Fx.anim(p, Fx.A_PUNCH, 10);
        Vec3 front = p.getEyePosition().add(p.getLookAngle().scale(2));
        Fx.effect(l, Fx.STAR, front, front, 1.5f + c * 2, 0xFFF0A0, 6);
        Fx.sound(l, p.position(), Aureon.BURST.get(), 2f, 0.6f + c * 0.4f);
        List<LivingEntity> hit = cone(p, 4.5, 0.75);
        double radius = (0.35 + 0.65 * c) * Cfg.get(ult ? "supernovaRadius" : "punchRadius");
        if (hit.isEmpty()) {
            HitResult r = look(p, 5);
            if (r.getType() == HitResult.Type.BLOCK) impact(p, r.getLocation(), radius, c, ult);
            return;
        }
        LivingEntity e = hit.get(0);
        hurt(p, e, Cfg.get(ult ? "supernovaDamage" : "punchDamage") * (0.3 + 0.7 * c));
        Fx.screen(l, p.position(), 0.5f + c, ult ? 0xFFE070 : 0);
        // pugno al 100%: distruzione subito, anche se colpisce un mob o un giocatore
        if (c >= 1) impact(p, e.position().add(0, 0.5, 0), radius * 0.85, c, ult);
        if (boss(e)) return;
        double power = (ult ? 2.0 : 1.0) * (0.8 + 2.7 * c); // al 30% è già un bel volo
        Vec3 dir = p.getLookAngle();
        knock(e, dir, power, Math.max(0.35, dir.y * power + 0.25));
        launched(p, e, radius, c, ult);
    }

    /** Segue il bersaglio lanciato: scia, solco nel terreno ed esplosione allo schianto. */
    private static void launched(ServerPlayer p, LivingEntity e, double radius, float charge, boolean ult) {
        Vec3[] last = {e.position()};
        int[] age = {0};
        TASKS.add(() -> {
            if (gone(p, e) && !(age[0] == 0)) return true;
            ServerLevel l = (ServerLevel) e.level();
            Vec3 v = e.position().subtract(last[0]);
            if (age[0] == 0) v = e.getDeltaMovement();
            last[0] = e.position();
            Fx.p(l, Fx.GOLD, e.position().add(0, 1, 0), 6, 0.3, 0);
            Fx.p(l, ParticleTypes.CLOUD, e.position(), 3, 0.4, 0.02);
            Vec3 ahead = v.multiply(1, 0, 1);
            boolean wall = ahead.lengthSqr() > 0.04
                    && !l.noCollision(e, e.getBoundingBox().move(ahead.normalize().scale(ahead.length() + 0.4)).move(0, 0.2, 0));
            if (age[0] > 1 && (wall || e.horizontalCollision || e.onGround())) {
                impact(p, e.position().add(ahead), radius, charge, ult);
                return true;
            }
            // solco: se vola basso e veloce strappa il terreno sotto di sé
            if (charge > 0.5f && v.lengthSqr() > 1 && !l.noCollision(e, e.getBoundingBox().move(0, -1.5, 0)))
                Destruction.crater(p, l, e.position().add(0, -0.5, 0), ult ? 3 : 1.6, 6);
            return ++age[0] > 60;
        });
    }

    private static void impact(ServerPlayer p, Vec3 at, double radius, float c, boolean ult) {
        ServerLevel l = p.serverLevel();
        Fx.boom(l, at, (float) Math.max(2, radius));
        Destruction.crater(p, l, at, radius, (int) Cfg.get("debrisAmount"));
        for (LivingEntity e : around(p, at, radius + 1)) {
            hurt(p, e, Cfg.get(ult ? "supernovaDamage" : "punchDamage") * 0.4 * c);
            if (ult && c >= 1) e.setSecondsOnFire(5);
        }
        if (ult && c >= 1) Fx.p(l, ParticleTypes.FLAME, at, 200, radius * 0.5, 0.05);
    }

    /** Dove stai puntando, portato a terra se miri in aria. */
    private static Vec3 aimGround(ServerPlayer p, double range) {
        HitResult r = look(p, range);
        Vec3 at = r.getLocation();
        if (r.getType() == HitResult.Type.MISS) {
            var down = p.level().clip(new ClipContext(at, at.add(0, -64, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (down.getType() == HitResult.Type.BLOCK) at = down.getLocation();
        }
        return at;
    }

    private static boolean touches(LivingEntity e, Vec3 a, Vec3 b, double extra) {
        AABB box = e.getBoundingBox().inflate(extra);
        return box.contains(a) || box.clip(a, b).isPresent();
    }

    /** X: lancia di luce che trapassa i nemici ed esplode sul muro. Non rompe blocchi. */
    private static void sunLance(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Fx.anim(p, Fx.A_LANCE, 12);
        Set<LivingEntity> done = new HashSet<>();
        Vec3[] tip = {null}, dir = {null};
        int[] t = {0};
        TASKS.add(() -> {
            if (!p.isAlive() || p.hasDisconnected() || p.level() != l) return true;
            int now = t[0]++;
            if (now < 4) return false; // il braccio carica il tiro
            if (tip[0] == null) {
                dir[0] = p.getLookAngle();
                tip[0] = p.getEyePosition().add(dir[0]).add(0, -0.25, 0);
                Fx.sound(l, tip[0], Aureon.BLAST.get(), 2f, 1f);
                Fx.effect(l, Fx.STAR, tip[0], tip[0], 1.2f, 0xFFF0A0, 6);
            }
            Vec3 next = tip[0].add(dir[0].scale(3));
            var wall = l.clip(new ClipContext(tip[0], next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            boolean stop = wall.getType() == HitResult.Type.BLOCK;
            if (stop) next = wall.getLocation();
            Fx.effect(l, Fx.LANCE, next, next.subtract(dir[0].scale(3.5)), 0.28f, 0xFFC830, 3);
            Fx.effect(l, Fx.LINK, tip[0], next, 0.09f, 0xFFB020, 9);
            for (LivingEntity e : around(p, tip[0], 6))
                if (touches(e, tip[0], next, 0.7) && done.add(e)) {
                    hurt(p, e, Cfg.get("lanceDamage"));
                    e.setSecondsOnFire(3);
                    knock(e, dir[0], 1.0, 0.35);
                    Vec3 mid = e.getBoundingBox().getCenter();
                    Fx.effect(l, Fx.STAR, mid, mid, 1.6f, 0xFFF4C0, 7);
                }
            tip[0] = next;
            if (!stop && t[0] < 22) return false;
            Fx.effect(l, Fx.IMPACT, next, next, 2.2f, 0xFFC830, 30);
            Fx.effect(l, Fx.DOME, next, next, 2.5f, 0xFFD860, 10);
            Fx.sound(l, next, Aureon.BOOM.get(), 1.5f, 1.6f);
            for (LivingEntity e : around(p, next, 3))
                if (done.add(e)) {
                    hurt(p, e, Cfg.get("lanceDamage") * 0.6);
                    knock(e, e.position().subtract(next), 0.9, 0.4);
                }
            return true;
        });
    }

    /** X in ultimate (tenuto): una colonna di sole cade dal cielo dove miri e ti segue. */
    public static void beamTick(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Hero h = Hero.of(p);
        if (++h.beamTime > (int) Math.round(Cfg.get("beamMaxSeconds") * 20)) {
            stopBeam(h);
            h.sync(p);
            return;
        }
        if (h.beamTime % 30 == 1) Fx.anim(p, Fx.A_SKY, 40);
        Vec3 at = aimGround(p, 48);
        for (LivingEntity e : around(p, at, 40)) {
            double dx = e.getX() - at.x, dz = e.getZ() - at.z;
            if (dx * dx + dz * dz > 12.25 || e.getY() < at.y - 3) continue;
            e.hurtMarked = true;
            hurt(p, e, Cfg.get("beamDamagePerTick"));
            effect(e, MobEffects.BLINDNESS, 30, 0);
            e.setSecondsOnFire(3);
        }
        if (h.beamTime >= h.nextShock) { // cerchio d'urto giallo ogni 0,8 secondi
            h.nextShock = h.beamTime + 16;
            Vec3 ground = at.add(0, 0.5, 0);
            Fx.effect(l, Fx.SHOCK, ground, ground, 13f, 0xFFE000, 20);
            Fx.effect(l, Fx.SHOCK, ground.add(0, 0.3, 0), ground, 8f, 0xFFF6A0, 20);
            Fx.effect(l, Fx.STAR, ground, ground, 4f, 0xFFF0A0, 10);
            Fx.groundWave(l, at, 12);
            Fx.screen(l, at, 1f, 0);
        }
        if (h.beamTime % 3 == 0) Destruction.crater(p, l, at, 2.5, 6);
    }

    /** C: sei lame di luce ti orbitano attorno e poi scattano sui nemici. */
    private static void haloBlades(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Fx.anim(p, Fx.A_SPREAD, 16);
        Fx.sound(l, p.position(), Aureon.FLARE.get(), 2f, 1.5f);
        Vec3[] pos = new Vec3[6], vel = new Vec3[6];
        LivingEntity[] target = new LivingEntity[6];
        boolean[] done = new boolean[6];
        int[] t = {0};
        TASKS.add(() -> {
            if (!p.isAlive() || p.hasDisconnected() || p.level() != l) return true;
            int now = t[0]++, alive = 0;
            Vec3 c = p.position().add(0, 1.2, 0);
            for (int i = 0; i < 6; i++) {
                if (done[i]) continue;
                alive++;
                int launch = 16 + i * 4;
                double a = Math.PI * 2 * i / 6 + now * 0.35;
                Vec3 orbit = c.add(Math.cos(a) * 2.2, Math.sin(a * 2) * 0.25, Math.sin(a) * 2.2);
                if (now < launch) {
                    pos[i] = orbit;
                } else {
                    if (now == launch) {
                        List<LivingEntity> near = around(p, c, 20);
                        near.removeIf(e -> !p.hasLineOfSight(e));
                        near.sort(Comparator.comparingDouble(p::distanceToSqr));
                        if (!near.isEmpty()) target[i] = near.get(i % near.size());
                        vel[i] = pos[i].subtract(c).normalize().scale(1.4);
                        Fx.sound(l, pos[i], Aureon.BURST.get(), 1.2f, 1.6f);
                    }
                    if (target[i] != null && target[i].isAlive()) {
                        Vec3 want = target[i].getBoundingBox().getCenter().subtract(pos[i]).normalize().scale(1.7);
                        vel[i] = vel[i].lerp(want, 0.55);
                    }
                    Vec3 next = pos[i].add(vel[i]);
                    Fx.effect(l, Fx.LINK, pos[i], next, 0.07f, 0xFFC830, 6);
                    LivingEntity hit = null;
                    for (LivingEntity e : around(p, next, 4))
                        if (touches(e, pos[i], next, 0.4)) { hit = e; break; }
                    boolean wall = !l.getBlockState(net.minecraft.core.BlockPos.containing(next))
                            .getCollisionShape(l, net.minecraft.core.BlockPos.containing(next)).isEmpty();
                    pos[i] = next;
                    if (hit != null) {
                        hurt(p, hit, Cfg.get("bladeDamage"));
                        knock(hit, vel[i], 0.8, 0.3);
                    }
                    if (hit != null || wall || now > launch + 22) {
                        Fx.effect(l, Fx.STAR, next, next, 1.5f, 0xFFF4C0, 7);
                        done[i] = true;
                        continue;
                    }
                }
                Fx.effect(l, Fx.BLADE, pos[i], pos[i], 0.6f, 0xFFD040, 2);
            }
            return alive == 0 || t[0] > 80;
        });
    }

    /** C in ultimate: pioggia di stelle sul punto che miri, con una stella gigante alla fine. */
    private static void starfall(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Vec3 center = aimGround(p, 48);
        Fx.anim(p, Fx.A_SKY, 70);
        Fx.sound(l, p.position(), Aureon.ASCEND.get(), 3f, 1.4f);
        Fx.effect(l, Fx.SHOCK, center.add(0, 0.3, 0), center, 11f, 0xFFE060, 30);
        int[] t = {0};
        TASKS.add(() -> {
            if (!p.isAlive() || p.hasDisconnected() || p.level() != l) return true;
            int now = t[0]++;
            if (now >= 10 && now < 58 && now % 2 == 0) {
                double a = l.random.nextDouble() * Math.PI * 2, r = Math.sqrt(l.random.nextDouble()) * 10;
                meteor(p, l, center.add(Math.cos(a) * r, 0, Math.sin(a) * r), false);
            }
            if (now == 64) meteor(p, l, center, true);
            return now >= 64;
        });
    }

    private static void meteor(ServerPlayer p, ServerLevel l, Vec3 target, boolean big) {
        Vec3 from = target.add(big ? 0 : 7, big ? 44 : 30, big ? 0 : -5);
        Vec3 step = target.subtract(from).scale(big ? 1.0 / 14 : 1.0 / 9);
        Vec3[] at = {from};
        int[] t = {0};
        TASKS.add(() -> {
            if (p.level() != l) return true;
            Vec3 next = at[0].add(step);
            Fx.effect(l, Fx.LINK, at[0], next, big ? 0.9f : 0.22f, 0xFFB020, 7);
            Fx.effect(l, Fx.SUN, next, next, big ? 2.4f : 0.6f, 0xFFC830, 2);
            at[0] = next;
            boolean ground = !l.getBlockState(net.minecraft.core.BlockPos.containing(next))
                    .getCollisionShape(l, net.minecraft.core.BlockPos.containing(next)).isEmpty();
            if (++t[0] < (big ? 20 : 14) && !ground && next.y > target.y) return false;
            double radius = big ? 6 : Cfg.get("starRadius");
            if (big) Fx.boom(l, next, 9);
            else {
                Fx.effect(l, Fx.IMPACT, next, next, 2.8f, 0xFFC030, 30);
                Fx.sound(l, next, Aureon.BOOM.get(), 1.5f, 1.3f);
            }
            Destruction.crater(p, l, next, radius, big ? (int) Cfg.get("debrisAmount") : 8);
            for (LivingEntity e : around(p, next, radius + 1.5)) {
                hurt(p, e, Cfg.get("starDamage") * (big ? 3 : 1));
                e.setSecondsOnFire(3);
                knock(e, e.position().subtract(next), big ? 2.4 : 0.7, big ? 0.9 : 0.4);
            }
            return true;
        });
    }

    /** B: ti trasformi in una cometa e travolgi tutto quello che hai davanti. */
    private static void cometDash(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Vec3 look = p.getLookAngle();
        Vec3 dir = new Vec3(look.x, Math.max(-0.4, Math.min(0.5, look.y)), look.z).normalize();
        Fx.anim(p, Fx.A_DASH, 16);
        Fx.sound(l, p.position(), Aureon.BURST.get(), 2.5f, 0.6f);
        Fx.effect(l, Fx.SHOCK, p.position(), p.position(), 5f, 0xFFD040, 14);
        Set<LivingEntity> carried = new HashSet<>();
        int[] t = {0};
        TASKS.add(() -> {
            if (!p.isAlive() || p.hasDisconnected() || p.level() != l) return true;
            p.setDeltaMovement(dir.scale(1.9));
            p.hurtMarked = true;
            p.fallDistance = 0;
            Vec3 mid = p.position().add(0, 1, 0);
            Fx.effect(l, Fx.SUN, mid, mid, 1.3f, 0xFFC830, 2);
            Fx.effect(l, Fx.LINK, mid.subtract(dir.scale(3)), mid, 0.4f, 0xFFB020, 8);
            for (LivingEntity e : around(p, mid.add(dir.scale(1.5)), 3))
                if (carried.add(e)) hurt(p, e, Cfg.get("dashDamage"));
            for (LivingEntity e : carried) if (!gone(p, e) && !boss(e)) {
                e.setDeltaMovement(dir.scale(2.0).add(0, 0.15, 0));
                e.hurtMarked = true;
            }
            if (++t[0] < 11 && !(t[0] > 2 && p.horizontalCollision)) return false;
            p.setDeltaMovement(dir.scale(0.3));
            p.hurtMarked = true;
            Fx.effect(l, Fx.IMPACT, mid, mid, 4f, 0xFFC030, 30);
            Fx.effect(l, Fx.DOME, p.position(), p.position(), 5f, 0xFFD860, 14);
            Fx.sound(l, mid, Aureon.BOOM.get(), 2.5f, 1.1f);
            Fx.screen(l, mid, 1.3f, 0);
            for (LivingEntity e : around(p, mid, 5)) {
                hurt(p, e, Cfg.get("dashDamage") * 0.6);
                knock(e, e.position().subtract(p.position()), 2.2, 0.7);
            }
            return true;
        });
    }

    /** B in ultimate: un sole in miniatura attira tutto, si comprime ed esplode. */
    private static void miniSun(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Vec3 core = aimGround(p, 32).add(0, 5, 0);
        Fx.anim(p, Fx.A_LIFT, 70);
        Fx.sound(l, core, Aureon.ASCEND.get(), 4f, 0.7f);
        int[] t = {0};
        TASKS.add(() -> {
            if (!p.isAlive() || p.hasDisconnected() || p.level() != l) return true;
            int now = t[0]++;
            float size = now < 50 ? 0.5f + now * 0.06f : Math.max(0.4f, 3.5f - (now - 50) * 0.32f);
            Fx.effect(l, Fx.SUN, core, core, size, 0xFFC020, 2);
            if (now % 10 == 0) {
                Fx.effect(l, Fx.SHOCK, core.add(0, -4.5, 0), core, 12f, 0xFFD040, 14);
                Fx.screen(l, core, 0.5f + now * 0.02f, 0);
            }
            for (LivingEntity e : around(p, core, 16)) {
                if (boss(e)) continue;
                Vec3 pull = core.subtract(e.position());
                e.setDeltaMovement(pull.normalize().scale(Math.min(1.1, 0.25 + pull.length() * 0.06)));
                e.hurtMarked = true;
                e.fallDistance = 0;
                if (now % 10 == 0) { hurt(p, e, 3); e.setSecondsOnFire(2); }
            }
            if (now < 60) return false;
            double radius = Cfg.get("sunRadius");
            Fx.boom(l, core, 10);
            Fx.effect(l, Fx.DOME, core.add(0, -5, 0), core, 18f, 0xFFD030, 30);
            Fx.effect(l, Fx.PILLAR, core.add(0, -5, 0), core, 4f, 0xFFE860, 40);
            Fx.screen(l, core, 3f, 0xFFF0B0);
            Destruction.crater(p, l, core.add(0, -4, 0), radius, (int) Cfg.get("debrisAmount"));
            for (LivingEntity e : around(p, core, radius + 6)) {
                hurt(p, e, Cfg.get("sunDamage"));
                e.setSecondsOnFire(6);
                knock(e, e.position().subtract(core), 2.8, 1.0);
            }
            return true;
        });
    }

    /** Lastra di terreno sollevata con la telecinesi. */
    public static final class Slab {
        final List<FallingBlockEntity> blocks = new ArrayList<>();
        final List<Vec3> offsets = new ArrayList<>();
        boolean thrown;
    }

    /**
     * Guardando a terra (e non un mob o un giocatore) solleva un quadrato 5x5, 7x7 in ultimate.
     * Restituisce false se non è il caso, così resta la telecinesi sui bersagli.
     */
    private static boolean liftBlocks(ServerPlayer p, Hero h, boolean ult) {
        if (Cfg.get("enableBlockDestruction") < 0.5 || !cone(p, 16, 0.96).isEmpty()) return false;
        HitResult r = look(p, 16);
        if (!(r instanceof net.minecraft.world.phys.BlockHitResult b) || r.getType() != HitResult.Type.BLOCK
                || b.getDirection() != net.minecraft.core.Direction.UP) return false;
        ServerLevel l = p.serverLevel();
        int half = ult ? 3 : 2;
        net.minecraft.core.BlockPos c = b.getBlockPos();
        Slab slab = new Slab();
        for (int x = -half; x <= half; x++)
            for (int z = -half; z <= half; z++)
                for (int y = 1; y >= -2; y--) { // il blocco più alto della colonna, anche su terreno irregolare
                    net.minecraft.core.BlockPos pos = c.offset(x, y, z);
                    var s = l.getBlockState(pos);
                    if (s.getCollisionShape(l, pos).isEmpty()) continue;
                    float hard = s.getDestroySpeed(l, pos);
                    if (hard < 0 || hard >= 50 || s.hasBlockEntity() || !s.getFluidState().isEmpty() || !l.mayInteract(p, pos)
                            || net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(
                                    new net.minecraftforge.event.level.BlockEvent.BreakEvent(l, pos, s, p))) break;
                    FallingBlockEntity f = FallingBlockEntity.fall(l, pos, s);
                    f.setNoGravity(true);
                    f.disableDrop();
                    slab.blocks.add(f);
                    slab.offsets.add(new Vec3(x, y, z));
                    break;
                }
        if (slab.blocks.isEmpty()) return false;
        h.slab = slab;
        Vec3[] center = {Vec3.atBottomCenterOf(c)};
        Vec3[] velocity = {null};
        int[] t = {0};
        Fx.anim(p, Fx.A_GRIP, 200);
        Fx.sound(l, center[0], Aureon.GRIP.get(), 4f, 0.6f);
        Fx.effect(l, Fx.SHOCK, center[0].add(0, 1, 0), center[0], half + 3f, 0xFFD030, 16);
        Fx.screen(l, center[0], 1f, 0);
        TASKS.add(() -> {
            t[0]++;
            boolean lost = h.slab != slab || !p.isAlive() || p.hasDisconnected() || p.level() != l
                    || h.form == Hero.ECLIPSE || t[0] > 400;
            if (lost) {
                slab.blocks.forEach(Entity::discard);
                if (h.slab == slab) h.slab = null;
                return true;
            }
            if (velocity[0] == null) {
                if (slab.thrown || t[0] > 200) { // lancio
                    Vec3 dir = p.getLookAngle();
                    velocity[0] = dir.scale(ult ? 2.0 : 1.6);
                    Fx.anim(p, Fx.A_THROW, 10);
                    Fx.sound(l, center[0], Aureon.BOOM.get(), 3f, 1.4f);
                } else {
                    Vec3 goal = p.getEyePosition().add(p.getLookAngle().scale(half + 7));
                    center[0] = center[0].lerp(goal, 0.2);
                }
            } else {
                velocity[0] = velocity[0].add(0, -0.07, 0);
                center[0] = center[0].add(velocity[0]);
                Fx.p(l, Fx.GOLD, center[0], 30, half * 0.6, 0);
                Fx.effect(l, Fx.LINK, center[0].subtract(velocity[0].scale(2)), center[0], 0.5f, 0xFFC830, 8);
            }
            for (int i = 0; i < slab.blocks.size(); i++) {
                FallingBlockEntity f = slab.blocks.get(i);
                Vec3 at = center[0].add(slab.offsets.get(i));
                f.setPos(at.x, at.y, at.z);
                f.setDeltaMovement(Vec3.ZERO);
                f.hasImpulse = true;
            }
            if (velocity[0] == null) {
                if (t[0] % 4 == 0) {
                    Vec3 mid = center[0].add(0, 0.5, 0);
                    Fx.effect(l, Fx.ORB, mid, mid, half + 0.9f, 0xFFB020, 5);
                    Fx.effect(l, Fx.LINK, p.getEyePosition().add(0, -0.4, 0), mid, 0.1f, 0xFFD040, 5);
                }
                return false;
            }
            boolean hit = center[0].y < l.getMinBuildHeight() || !around(p, center[0], half + 0.5).isEmpty();
            for (FallingBlockEntity f : slab.blocks) {
                net.minecraft.core.BlockPos pos = f.blockPosition();
                if (!l.getBlockState(pos).getCollisionShape(l, pos).isEmpty()) { hit = true; break; }
            }
            if (!hit && t[0] < 400) return false;
            slab.blocks.forEach(Entity::discard);
            h.slab = null;
            slabImpact(p, center[0], ult);
            startCooldown(h, 3);
            h.sync(p);
            return true;
        });
        return true;
    }

    private static void slabImpact(ServerPlayer p, Vec3 at, boolean ult) {
        ServerLevel l = p.serverLevel();
        double radius = Cfg.get(ult ? "ultSlabCrater" : "slabCrater");
        float size = (float) Math.max(5, radius * (ult ? 1.2 : 1));
        Fx.boom(l, at, size);
        Destruction.crater(p, l, at, radius, (int) Cfg.get("debrisAmount"));
        Fx.effect(l, Fx.DOME, at, at, size * (ult ? 1.8f : 1.3f), 0xFFC020, 24);
        if (ult) {
            Fx.effect(l, Fx.PILLAR, at, at, size * 0.4f, 0xFFF080, 36);
            Fx.effect(l, Fx.SHOCK, at.add(0, 1, 0), at, size * 3f, 0xFFE000, 30);
            Fx.screen(l, at, 3f, 0xFFE070);
        }
        for (LivingEntity e : around(p, at, radius + 3)) {
            hurt(p, e, Cfg.get(ult ? "ultSlabDamage" : "slabDamage"));
            knock(e, e.position().subtract(at), ult ? 2.8 : 1.8, 0.8);
        }
    }

    /** Chi è sospeso dalla telecinesi di un giocatore. */
    public static final class Grip {
        final List<LivingEntity> held;
        final boolean ult;
        final ArrayDeque<Vec3> looks = new ArrayDeque<>();
        int age;
        Grip(List<LivingEntity> held, boolean ult) { this.held = held; this.ult = ult; }
    }

    /**
     * Normale: fino a 5 bersagli vicini presi a caso, che ti orbitano attorno.
     * Ultimate: tieni premuto, li muovi con la visuale e li lanci con un flick.
     */
    private static void startGrip(ServerPlayer p, Hero h, boolean ult) {
        List<LivingEntity> hit = around(p, p.position(), ult ? Cfg.get("crushRadius") : 12);
        hit.removeIf(Abilities::boss);
        if (hit.isEmpty()) return;
        if (ult) hit.sort(Comparator.comparingDouble(p::distanceToSqr));
        else Collections.shuffle(hit);
        int max = ult ? (int) Cfg.get("crushMaxTargets") : 5;
        Grip g = new Grip(new ArrayList<>(hit.subList(0, Math.min(max, hit.size()))), ult);
        h.grip = g;
        Fx.anim(p, Fx.A_GRIP, ult ? 165 : 85);
        Fx.sound(p.serverLevel(), p.position(), Aureon.GRIP.get(), 3f, ult ? 0.7f : 1.3f);
        TASKS.add(() -> {
            if (h.grip != g) return true;
            if (!p.isAlive() || p.hasDisconnected() || h.form == Hero.ECLIPSE) { h.grip = null; return true; }
            g.looks.addLast(p.getLookAngle());
            if (g.looks.size() > 5) g.looks.removeFirst();
            if (++g.age > (ult ? 160 : 80) || ult && h.form != Hero.ULTIMATE) {
                throwGrip(p, h, !ult);
                return true;
            }
            ServerLevel l = p.serverLevel();
            int n = g.held.size();
            for (int i = 0; i < n; i++) {
                LivingEntity e = g.held.get(i);
                if (gone(p, e)) continue;
                Vec3 goal;
                if (ult) { // grappolo davanti al mirino
                    double a = i * 2.4, r = i == 0 ? 0 : Math.sqrt(i) * 1.3;
                    Vec3 look = p.getLookAngle();
                    Vec3 side = look.cross(new Vec3(0, 1, 0)).normalize(), up = side.cross(look).normalize();
                    goal = p.getEyePosition().add(look.scale(n == 1 ? 7 : 11))
                            .add(side.scale(Math.cos(a) * r)).add(up.scale(Math.sin(a) * r)).add(0, -e.getBbHeight() / 2, 0);
                } else {
                    double a = Math.PI * 2 * i / n + g.age * 0.08;
                    goal = p.position().add(Math.cos(a) * 3.5, 2.2 + Math.sin(a * 2) * 0.4, Math.sin(a) * 3.5);
                }
                holdIfFree(e, e.position().lerp(goal, ult ? 0.45 : 0.25));
                Vec3 mid = e.position().add(0, e.getBbHeight() / 2, 0);
                if (g.age % 2 == 0) {
                    Fx.effect(l, Fx.LINK, p.getEyePosition().add(p.getLookAngle()).add(0, -0.4, 0), mid, 0.06f, 0xFFD040, 3);
                    Fx.effect(l, Fx.ORB, mid, mid, Math.max(0.9f, e.getBbHeight() * 0.65f), 0xFFA820, 3);
                }
                if (ult && g.age % 10 == 0) hurt(p, e, Cfg.get("crushDamagePerSecond") / 2);
            }
            return false;
        });
    }

    /** Lancia dove stai guardando; un movimento rapido della visuale aggiunge spinta. */
    private static void throwGrip(ServerPlayer p, Hero h, boolean random) {
        Grip g = h.grip;
        if (g == null) return;
        h.grip = null;
        ServerLevel l = p.serverLevel();
        Vec3 look = p.getLookAngle();
        Vec3 flick = g.looks.isEmpty() ? Vec3.ZERO : look.subtract(g.looks.peekFirst());
        Vec3 aim = look.add(flick.scale(1.5)).normalize();
        double power = (g.ult ? 3.0 : 2.2) + Math.min(1, flick.length());
        for (LivingEntity e : g.held) {
            if (gone(p, e)) continue;
            Vec3 dir = aim;
            if (random) {
                double a = l.random.nextDouble() * Math.PI * 2;
                dir = new Vec3(Math.cos(a), 0.35, Math.sin(a)).normalize();
            }
            hurt(p, e, Cfg.get("gripDamage") * (g.ult ? 2 : 1));
            e.setDeltaMovement(dir.scale(power).add(0, 0.2, 0));
            e.hurtMarked = true;
            Vec3 mid = e.position().add(0, e.getBbHeight() / 2, 0);
            Fx.effect(l, Fx.STAR, mid, mid, 2.5f, 0xFFF0A0, 10);
            Fx.effect(l, Fx.LINK, mid, mid.add(dir.scale(6)), 0.15f, 0xFFC830, 8);
        }
        Fx.anim(p, Fx.A_THROW, 10);
        Fx.sound(l, p.position(), Aureon.BOOM.get(), 2f, 1.5f);
        Fx.screen(l, p.position(), g.ult ? 1.5f : 0.7f, 0);
        startCooldown(h, 3);
        h.sync(p);
    }

    private static void say(ServerPlayer p, String key, Object... args) {
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable(key, args), true);
    }

    /** Shift+C tenuto in ultimate: accumula energia e poi esplode. Costa subito il 70% della barra. */
    private static void cataclysm(ServerPlayer p, Hero h) {
        int cost = (int) Cfg.get("cataclysmCost");
        if (h.form != Hero.ULTIMATE || h.meter < cost) {
            say(p, "msg.aureon.cataclysm", cost);
            return;
        }
        h.novaHeld = true;
        CASTING.add(p.getUUID());
        int total = (int) (Cfg.get("cataclysmChargeSeconds") * 20);
        Fx.anim(p, Fx.A_NOVA, total);
        Fx.sound(p.serverLevel(), p.position(), Aureon.ASCEND.get(), 5f, 0.8f);
        int[] t = {0};
        TASKS.add(() -> {
            ServerLevel l = p.serverLevel();
            // rilasciare prima, morire o restare senza energia annulla senza costi
            if (!h.novaHeld || !p.isAlive() || p.hasDisconnected() || h.form != Hero.ULTIMATE || h.meter < cost) {
                CASTING.remove(p.getUUID());
                Fx.anim(p, Fx.A_NOVA, 1);
                return true;
            }
            Vec3 c = p.position().add(0, 1, 0);
            double k = (double) ++t[0] / total;
            steer(p, p.position());
            if (t[0] % 4 == 0) {
                Fx.effect(l, Fx.ORB, c, c, (float) (1 + k * 5), 0xFFD030, 5);
                Fx.effect(l, Fx.SHOCK, p.position(), p.position(), (float) (14 - k * 8), 0xFFE060, 8);
                for (int i = 0; i < 2 + k * 5; i++) {
                    Vec3 far = c.add((l.random.nextDouble() - 0.5) * 24, (l.random.nextDouble() - 0.3) * 14, (l.random.nextDouble() - 0.5) * 24);
                    Fx.effect(l, Fx.BOLT, far, c, 0.2f, 0xFFF080, 6);
                }
                Fx.screen(l, c, (float) (0.3 + k * 1.5), 0);
            }
            if (t[0] < total) return false;
            h.meter -= cost;
            CASTING.remove(p.getUUID());
            explodeCataclysm(p, p.position());
            h.sync(p);
            return true;
        });
    }

    private static void explodeCataclysm(ServerPlayer p, Vec3 at) {
        ServerLevel l = p.serverLevel();
        double max = Cfg.get("cataclysmRadius");
        float size = (float) max;
        Fx.boom(l, at, 12);
        Destruction.crater(p, l, at, Cfg.get("cataclysmCraterRadius"), (int) Cfg.get("debrisAmount") * 2);
        Fx.effect(l, Fx.PILLAR, at, at, 14f, 0xFFF0A0, 80);
        Fx.effect(l, Fx.DOME, at, at, size, 0xFFD040, 50);
        Fx.effect(l, Fx.DOME, at, at, size * 0.55f, 0xFFF8D0, 34);
        Fx.screen(l, at, 3f, 0xFFF4C0);
        Set<LivingEntity> done = new HashSet<>();
        int[] t = {0};
        TASKS.add(() -> { // l'onda si allarga: chi viene raggiunto subisce il colpo una volta
            double r = max * Math.min(1, ++t[0] / 30.0);
            for (LivingEntity e : around(p, at, r)) {
                if (!done.add(e)) continue;
                double falloff = 1 - 0.6 * Math.sqrt(e.distanceToSqr(at)) / max;
                hurt(p, e, Cfg.get("cataclysmDamage") * falloff);
                e.setSecondsOnFire(5);
                knock(e, e.position().subtract(at), 3 * falloff, 1.0);
            }
            if (t[0] % 6 == 1) {
                Vec3 up = at.add(0, 0.8, 0);
                Fx.effect(l, Fx.SHOCK, up, up, size, 0xFFE000, 30);
                Fx.screen(l, at.add(r * 0.7, 0, 0), 1.5f, 0);
                Fx.sound(l, at, Aureon.BOOM.get(), 8f, 0.5f);
            }
            if (t[0] == 8) Fx.groundWave(l, at, 40);
            return t[0] > 36;
        });
    }

    /** Shift+Z senza ultimate: montante (5%), poi un pugno (10%) che lo spara lontano. */
    private static void quickCombo(ServerPlayer p, Hero h, LivingEntity e) {
        h.comboCd = (int) (Cfg.get("quickComboCooldown") * 20);
        CASTING.add(p.getUUID());
        double base = Cfg.get("punchDamage");
        Vec3 start = e.position();
        Vec3 stand = p.position();
        int[] t = {0};
        Fx.anim(p, Fx.A_UPPER, 12);
        TASKS.add(() -> {
            ServerLevel l = p.serverLevel();
            int now = t[0]++;
            if (!p.isAlive() || p.hasDisconnected() || !e.isAlive() || e.level() != p.level() || h.form == Hero.ECLIPSE) {
                CASTING.remove(p.getUUID());
                return true;
            }
            if (now < 4) {
                holdIfFree(e, start);
                steer(p, stand);
            } else if (now < 16) { // il bersaglio sale, Aureon lo insegue
                if (now == 4) {
                    comboHit(p, e, base * 0.05, 2f, 0.9f);
                    Fx.anim(e, Fx.A_TUMBLE, 16);
                    Fx.effect(l, Fx.SHOCK, start, start, 3.5f, 0xFFE060, 12);
                }
                holdIfFree(e, e.position().add(0, 0.6, 0));
                Vec3 face = p.getLookAngle().multiply(1, 0, 1).normalize();
                if (now > 7) steer(p, e.position().subtract(face.scale(1.5)));
                Fx.p(l, Fx.GOLD, p.position().add(0, 1, 0), 10, 0.25, 0);
            } else if (now < 20) {
                if (now == 16) Fx.anim(p, Fx.A_PUNCH, 10);
                holdIfFree(e, e.position());
                steer(p, p.position());
            } else { // il pugno finale
                comboHit(p, e, base * 0.1, 3.5f, 0.7f);
                Vec3 look = p.getLookAngle();
                Vec3 dir = new Vec3(look.x, Math.max(0.1, look.y), look.z).normalize();
                e.setOnGround(false);
                e.setDeltaMovement(dir.scale(3.5));
                e.hurtMarked = true;
                Fx.anim(e, Fx.A_TUMBLE, 40);
                Vec3 mid = e.position().add(0, 1, 0);
                Fx.effect(l, Fx.DOME, mid, mid, 3f, 0xFFF0B0, 8);
                launched(p, e, 2, 0.1f, false);
                trail(p, e);
                CASTING.remove(p.getUUID());
                return true;
            }
            return false;
        });
    }

    /** Lunga scia chiara dietro a chi è stato spedito lontano. */
    private static void trail(ServerPlayer p, LivingEntity e) {
        Vec3[] last = {e.position().add(0, 1, 0)};
        int[] age = {0};
        TASKS.add(() -> {
            if (gone(p, e)) return true;
            Vec3 now = e.position().add(0, 1, 0);
            if (now.distanceToSqr(last[0]) > 0.05) Fx.effect(p.serverLevel(), Fx.LINK, last[0], now, 0.22f, 0xFFF4C8, 24);
            last[0] = now;
            return ++age[0] > 30;
        });
    }

    /** Shift+Z: due pugni al 25%, montante al 50%, poi schiacciata a due mani dal cielo. */
    private static void combo(ServerPlayer p, Hero h) {
        if (h.comboCd > 0) {
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("msg.aureon.combo", (h.comboCd + 19) / 20), true);
            return;
        }
        List<LivingEntity> hit = cone(p, 5, 0.7);
        hit.removeIf(Abilities::boss);
        if (hit.isEmpty()) return;
        LivingEntity e = hit.get(0);
        boolean ult = h.form == Hero.ULTIMATE;
        if (!ult) { quickCombo(p, h, e); return; }
        double base = Cfg.get("supernovaDamage");
        h.comboCd = (int) (Cfg.get("comboCooldown") * 20);
        CASTING.add(p.getUUID());
        Vec3 look = p.getLookAngle();
        Vec3 face = new Vec3(look.x, 0, look.z).normalize();
        Vec3 start = e.position();
        Vec3 stand = start.subtract(face.scale(1.6));
        int[] t = {0};
        Vec3[] fall = {start};
        boolean[] dropping = {false};
        TASKS.add(() -> {
            ServerLevel l = p.serverLevel();
            int now = t[0]++;
            boolean lost = !p.isAlive() || p.hasDisconnected() || h.form == Hero.ECLIPSE || e.level() != p.level();
            if (lost || !e.isAlive() && now < 18) {
                CASTING.remove(p.getUUID());
                return true;
            }
            if (now < 18) { // due pugni
                holdIfFree(e, start);
                steer(p, stand);
                if (now == 0) Fx.anim(p, Fx.A_PUNCH, 8);
                if (now == 8) Fx.anim(p, Fx.A_JAB_L, 8);
                if (now == 3 || now == 11) comboHit(p, e, base * 0.25, 1.6f, now == 3 ? 1.0f : 1.3f);
            } else if (now == 18) { // montante
                Fx.anim(p, Fx.A_UPPER, 14);
                comboHit(p, e, base * 0.5, 3f, 0.8f);
                Fx.anim(e, Fx.A_TUMBLE, 70);
                Fx.effect(l, Fx.SHOCK, e.position(), e.position(), 5f, 0xFFD020, 14);
            } else if (now < 34) { // il bersaglio vola in cielo
                holdIfFree(e, e.position().add(0, 1.3, 0));
                Fx.effect(l, Fx.LINK, e.position(), e.position().subtract(0, 2.5, 0), 0.2f, 0xFFE060, 6);
            } else if (now < 48) { // Aureon lo raggiunge e alza le mani
                if (now == 34) {
                    Fx.anim(p, Fx.A_HAMMER, 22);
                    Fx.sound(l, p.position(), Aureon.CHARGE.get(), 3f, 1.6f);
                    Fx.effect(l, Fx.STAR, p.position(), p.position(), 3f, 0xFFF0A0, 8);
                }
                holdIfFree(e, e.position());
                Vec3 above = e.position().subtract(face.scale(1.2)).add(0, 1.4, 0);
                steer(p, above);
                Vec3 hands = p.position().add(0, 2.4, 0);
                Fx.effect(l, Fx.ORB, hands, hands, 0.35f + (now - 34) * 0.04f, 0xFFD020, 3);
            } else {
                if (!dropping[0]) { // il colpo a due mani
                    dropping[0] = true;
                    fall[0] = e.position();
                    comboHit(p, e, 0, 3f, 0.6f);
                    Fx.effect(l, Fx.SHOCK, e.position(), e.position(), 7f, 0xFFF080, 12);
                }
                Vec3 next = fall[0].add(0, -2.6, 0);
                Vec3 move = next.subtract(e.position());
                boolean free = l.noCollision(e, e.getBoundingBox().move(move));
                if (free && now < 100 && next.y > l.getMinBuildHeight()) {
                    Fx.effect(l, Fx.LINK, fall[0], next, 0.45f, 0xFFD020, 8);
                    Fx.p(l, Fx.GOLD, next, 20, 0.4, 0);
                    fall[0] = next;
                    if (e.isAlive()) hold(e, next);
                    return false;
                }
                double radius = Math.min(12, Cfg.get("comboExplosionRadius") * (ult ? 1.3 : 1));
                Vec3 at = fall[0];
                comboBlast(p, l, at, radius);
                if (e.isAlive()) hurt(p, e, base);
                for (LivingEntity o : around(p, at, radius + 3)) {
                    if (o == e) continue;
                    hurt(p, o, base * 0.5);
                    knock(o, o.position().subtract(at), 1.8, 0.7);
                }
                CASTING.remove(p.getUUID());
                return true;
            }
            return false;
        });
    }

    /** Colpo della combo: non uccide, così la schiacciata finale arriva sempre. */
    private static void comboHit(ServerPlayer p, LivingEntity e, double damage, float size, float pitch) {
        ServerLevel l = p.serverLevel();
        Vec3 mid = e.position().add(0, e.getBbHeight() / 2, 0);
        hurt(p, e, Math.min(damage, e.getHealth() - 1));
        Fx.effect(l, Fx.STAR, mid, mid, size, 0xFFE860, 7);
        Fx.sound(l, mid, Aureon.BURST.get(), 2.5f, pitch);
        Fx.screen(l, mid, size * 0.4f, 0);
    }

    private static void comboBlast(ServerPlayer p, ServerLevel l, Vec3 at, double radius) {
        float r = (float) Math.max(4, radius);
        Fx.boom(l, at, r);
        Destruction.crater(p, l, at, radius, (int) Cfg.get("debrisAmount"));
        Fx.effect(l, Fx.DOME, at, at, r * 1.4f, 0xFFD000, 30);
        Fx.effect(l, Fx.PILLAR, at, at, r * 0.45f, 0xFFE040, 40);
        Fx.screen(l, at, 3f, 0xFFE860);
        int[] age = {0};
        TASKS.add(() -> { // tre onde gialle una dopo l'altra
            if (age[0] % 5 == 0) {
                Vec3 up = at.add(0, 0.6 + age[0] * 0.08, 0);
                Fx.effect(l, Fx.SHOCK, up, up, r * (2.2f + age[0] * 0.1f), 0xFFE000, 26);
            }
            return ++age[0] > 10;
        });
    }

    // ---------- Eclissi: poteri d'ombra, nessun blocco viene rotto ----------
    private static final Set<UUID> SHADOWED = new HashSet<>();
    private static long lastShadowSound;

    /**
     * Trasforma in ombra. I mob comuni spariscono per sempre (se abilitato);
     * giocatori, animali domestici e mob con nome restano intrappolati e poi tornano.
     */
    private static void shadowify(ServerPlayer p, LivingEntity e) {
        if (boss(e) || SHADOWED.contains(e.getUUID())) return;
        ServerLevel l = p.serverLevel();
        int ticks = (int) (Cfg.get("shadowTrapSeconds") * 20);
        Vec3 at = e.position();
        boolean remove = Cfg.get("shadowRemovesMobs") >= 0.5 && !(e instanceof Player) && !e.hasCustomName()
                && !(e instanceof TamableAnimal t && t.isTame());
        Fx.p(l, ParticleTypes.SQUID_INK, at.add(0, 1, 0), 30, 0.3, 0.05);
        Fx.p(l, Fx.BLACK, at.add(0, 1, 0), 60, 0.4, 0);
        // un solo suono anche se molti diventano ombre nello stesso momento
        if (Math.abs(l.getGameTime() - lastShadowSound) > 8) {
            lastShadowSound = l.getGameTime();
            Fx.sound(l, at, Aureon.SHADOWED.get(), 3f, 1f);
        }
        // la sagoma resta impressa a terra
        Fx.effect(l, Fx.SILHOUETTE, at, at.add(p.getLookAngle().multiply(1, 0, 1).normalize()), 1f, 0x000000, remove ? 300 : ticks);
        p.heal((float) Cfg.get("lifeSteal"));
        if (remove) { e.discard(); return; }
        SHADOWED.add(e.getUUID());
        effect(e, MobEffects.INVISIBILITY, ticks, 0);
        effect(e, MobEffects.BLINDNESS, ticks, 0);
        effect(e, MobEffects.DARKNESS, ticks, 0);
        int[] age = {0};
        TASKS.add(() -> {
            if (gone(p, e) || ++age[0] >= ticks) {
                SHADOWED.remove(e.getUUID());
                e.removeEffect(MobEffects.INVISIBILITY);
                return true;
            }
            hold(e, at);
            if (age[0] % 20 == 0) hurt(p, e, Cfg.get("nightmareDamage") / 2);
            return false;
        });
    }

    /** Durata delle battute in tick: l'attacco parte quando la frase è finita. */
    private static final int POINT_LINE = 72, POINT_LINE_2 = 85;
    private static final Set<UUID> CASTING = new HashSet<>();

    /** Alza la mano, pronuncia la battuta e solo dopo esegue l'attacco. */
    private static void speakThen(ServerPlayer p, net.minecraft.sounds.SoundEvent line, int ticks, Runnable attack) {
        CASTING.add(p.getUUID());
        Fx.anim(p, Fx.A_RAISE, ticks + 4);
        Fx.sound(p.serverLevel(), p.position(), line, 4f, 1f);
        int[] age = {0};
        TASKS.add(() -> {
            boolean cancel = !p.isAlive() || p.hasDisconnected() || Hero.of(p).form != Hero.ECLIPSE;
            if (!cancel && ++age[0] < ticks) {
                return false;
            }
            CASTING.remove(p.getUUID());
            if (!cancel) attack.run();
            return true;
        });
    }

    private static boolean castPoint(ServerPlayer p) {
        List<LivingEntity> hit = cone(p, 32, 0.98);
        hit.removeIf(e -> boss(e) || SHADOWED.contains(e.getUUID()));
        if (hit.isEmpty()) return false;
        LivingEntity first = hit.get(0);
        // se alla fine non stai puntando nessun altro, colpisce il bersaglio iniziale
        // ogni volta una delle due battute, a caso
        boolean other = p.getRandom().nextBoolean();
        speakThen(p, other ? Aureon.POINT_VOICE_2.get() : Aureon.POINT_VOICE.get(), other ? POINT_LINE_2 : POINT_LINE, () -> {
            if (!shadowPoint(p) && !gone(p, first) && p.distanceToSqr(first) < 48 * 48) {
                Fx.anim(p, Fx.A_POINT, 16);
                shadowify(p, first);
            }
        });
        return true;
    }

    /** Z: punta la mano e il bersaglio diventa un'ombra. */
    private static boolean shadowPoint(ServerPlayer p) {
        List<LivingEntity> hit = cone(p, 32, 0.98);
        hit.removeIf(e -> boss(e) || SHADOWED.contains(e.getUUID()));
        if (hit.isEmpty()) return false;
        LivingEntity e = hit.get(0);
        Fx.anim(p, Fx.A_POINT, 16);
        Fx.effect(p.serverLevel(), Fx.TENDRIL, p.getEyePosition().add(p.getLookAngle()).add(0, -0.4, 0),
                e.position().add(0, 1, 0), 0.14f, 0x05000A, 10);
        shadowify(p, e);
        return true;
    }

    private static final Set<UUID> DARK_ACTIVE = new HashSet<>();

    /** X: l'oscurità si allarga, resta per un minuto e poi svanisce. */
    private static void darkness(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Vec3 c = p.position();
        double max = Cfg.get("darknessRadius");
        int life = (int) (Cfg.get("darknessDuration") * 20), spread = Math.min(100, life / 2);
        DARK_ACTIVE.add(p.getUUID());
        Fx.anim(p, Fx.A_LIFT, 40);
        Fx.effect(l, Fx.FLOOD, c, c.add(spread, 0, 0), (float) max, 0x000000, life);
        Fx.sound(l, c, Aureon.DARK.get(), 5f, 0.5f);
        Fx.screen(l, c, 2f, 0x05000A);
        int[] age = {0};
        TASKS.add(() -> {
            boolean lost = !p.isAlive() || p.hasDisconnected() || Hero.of(p).form != Hero.ECLIPSE;
            if (lost || ++age[0] >= life) {
                if (lost) Fx.effect(l, Fx.FLOOD_END, c, c, 0, 0x000000, 2);
                DARK_ACTIVE.remove(p.getUUID());
                return true;
            }
            double r = max * Math.min(1, (double) age[0] / spread);
            if (age[0] % 10 == 0)
                for (LivingEntity e : around(p, c, r)) {
                    if (Math.abs(e.getY() - c.y) > 16) continue;
                    effect(e, MobEffects.DARKNESS, 40, 0);
                    effect(e, MobEffects.MOVEMENT_SLOWDOWN, 30, 2);
                    if (age[0] % 20 == 0) hurt(p, e, Cfg.get("darknessDamage"));
                    if (e.isAlive()) shadowify(p, e);
                }
            return false;
        });
    }

    /** C: mani giganti d'ombra escono da terra, afferrano e stritolano. */
    private static boolean shadowHands(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        List<LivingEntity> hit = around(p, p.position(), 12);
        hit.removeIf(Abilities::boss);
        if (hit.isEmpty()) return false;
        hit.sort(Comparator.comparingDouble(p::distanceToSqr));
        List<LivingEntity> held = new ArrayList<>(hit.subList(0, Math.min(8, hit.size())));
        List<Vec3> spots = held.stream().map(Entity::position).toList();
        Fx.anim(p, Fx.A_LIFT, 45);
        Fx.sound(l, p.position(), Aureon.SHADOW.get(), 3f, 0.4f);
        for (Vec3 at : spots) {
            Fx.effect(l, Fx.HAND, at, p.position(), 2.6f, 0x000000, 46);
            Fx.effect(l, Fx.SHOCK, at, at, 2.5f, 0x8030E0, 14);
        }
        int[] t = {0};
        TASKS.add(() -> {
            if (!p.isAlive() || p.hasDisconnected()) return true;
            int now = t[0]++;
            for (int i = 0; i < held.size(); i++) {
                LivingEntity e = held.get(i);
                if (gone(p, e) || now < 6) continue;
                hold(e, spots.get(i));
                if (now % 10 == 0) hurt(p, e, Cfg.get("handsDamage") / 2);
                if (now >= 40) {
                    hurt(p, e, Cfg.get("handsDamage"));
                    effect(e, MobEffects.DARKNESS, 60, 0);
                    effect(e, MobEffects.MOVEMENT_SLOWDOWN, 60, 3);
                    Fx.effect(l, Fx.IMPACT, spots.get(i), spots.get(i), 2.2f, 0x8030E0, 26);
                }
            }
            if (now < 40) return false;
            Fx.sound(l, p.position(), Aureon.BOOM.get(), 2f, 0.6f);
            return true;
        });
        return true;
    }

    /** V: dopo la battuta, catene d'ombra legano i nemici a un nucleo oscuro che poi implode. */
    private static boolean castChains(ServerPlayer p) {
        if (around(p, p.position(), 16).isEmpty()) return false;
        speakThen(p, Aureon.NIGHTMARE_VOICE.get(), 57, () -> chains(p));
        return true;
    }

    private static void chains(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        List<LivingEntity> hit = around(p, p.position(), 16);
        hit.removeIf(Abilities::boss);
        hit.sort(Comparator.comparingDouble(p::distanceToSqr));
        List<LivingEntity> held = new ArrayList<>(hit.subList(0, Math.min(8, hit.size())));
        Vec3 look = p.getLookAngle();
        Vec3 core = p.position().add(new Vec3(look.x, 0, look.z).normalize().scale(7)).add(0, 3.5, 0);
        Fx.anim(p, Fx.A_GRIP, 60);
        Fx.sound(l, core, Aureon.DARK.get(), 3f, 1.3f);
        int[] t = {0};
        TASKS.add(() -> {
            if (!p.isAlive() || p.hasDisconnected() || p.level() != l) return true;
            int now = t[0]++;
            Fx.effect(l, Fx.ORB, core, core, 0.8f + now * 0.03f, 0x08000F, 2);
            for (LivingEntity e : held) {
                if (gone(p, e)) continue;
                Vec3 mid = e.position().add(0, e.getBbHeight() / 2, 0);
                Fx.effect(l, Fx.CHAIN, core, mid, 0.16f, 0x0A0012, 2);
                Vec3 pull = core.subtract(mid);
                e.setDeltaMovement(pull.scale(Math.min(0.25, 0.04 + now * 0.005)));
                e.hurtMarked = true;
                e.fallDistance = 0;
                if (now % 15 == 0) { hurt(p, e, 3); effect(e, MobEffects.DARKNESS, 40, 0); }
            }
            if (now < 45) return false;
            Fx.effect(l, Fx.DOME, core, core, 7f, 0x0A0012, 18);
            Fx.effect(l, Fx.IMPACT, core, core, 5f, 0x8030E0, 36);
            Fx.sound(l, core, Aureon.BOOM.get(), 3f, 0.6f);
            Fx.screen(l, core, 2f, 0x10001A);
            for (LivingEntity e : held) {
                if (gone(p, e)) continue;
                hurt(p, e, Cfg.get("chainsDamage"));
                knock(e, e.position().subtract(core), 1.8, 0.6);
            }
            p.heal((float) Cfg.get("lifeSteal") * held.size() / 2);
            return true;
        });
    }

    /** B: un'enorme falce d'ombra che avanza per trenta blocchi. */
    private static void eclipseWave(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Vec3 look = p.getLookAngle();
        Vec3 dir = new Vec3(look.x, look.y * 0.5, look.z).normalize();
        Vec3 start = p.position().add(0, 1.1, 0);
        Fx.anim(p, Fx.A_CLAW, 12);
        Fx.sound(l, start, Aureon.SHADOW.get(), 3f, 0.7f);
        Set<LivingEntity> done = new HashSet<>();
        int[] t = {0};
        TASKS.add(() -> {
            if (!p.isAlive() || p.hasDisconnected() || p.level() != l) return true;
            int now = ++t[0];
            Vec3 front = start.add(dir.scale(now * 1.5));
            double width = 2.5 + now * 0.22;
            Fx.effect(l, Fx.CRESCENT, front, front.add(dir), (float) width, 0x0A0012, 3);
            for (LivingEntity e : around(p, front, width + 1)) {
                if (Math.abs(e.getY() + e.getBbHeight() / 2 - front.y) > 2.5 || !done.add(e)) continue;
                hurt(p, e, Cfg.get("waveDamage"));
                effect(e, MobEffects.WITHER, 80, 1);
                knock(e, dir, 1.6, 0.55);
                Vec3 mid = e.getBoundingBox().getCenter();
                Fx.effect(l, Fx.STAR, mid, mid, 1.8f, 0x9040FF, 8);
            }
            return now >= 20;
        });
    }
}
