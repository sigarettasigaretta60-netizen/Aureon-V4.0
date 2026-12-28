package com.example.aureon;

import com.mojang.brigadier.arguments.BoolArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Aureon.ID)
public class ServerEvents {
    private static boolean immune(DamageSource s) {
        return s.is(DamageTypeTags.IS_FIRE) || s.is(DamageTypeTags.IS_FALL) || s.is(DamageTypeTags.IS_PROJECTILE);
    }

    @SubscribeEvent
    public static void command(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("aureon").requires(s -> s.hasPermission(2))
                .then(Commands.argument("on", BoolArgumentType.bool())
                        .executes(c -> {
                            Hero.enable(c.getSource().getPlayerOrException(), BoolArgumentType.getBool(c, "on"));
                            return 1;
                        })
                        .then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                            Hero.enable(EntityArgument.getPlayer(c, "player"), BoolArgumentType.getBool(c, "on"));
                            return 1;
                        }))));
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent e) {
        if (e.phase == TickEvent.Phase.END) Abilities.tickTasks();
    }

    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p) || !Hero.isHero(p) || !p.isAlive()) return;
        Hero h = Hero.of(p);
        var l = p.serverLevel();
        Vec3 mid = p.position().add(0, 1, 0);
        if (!p.getAbilities().mayfly) { p.getAbilities().mayfly = true; p.onUpdateAbilities(); }
        p.clearFire();
        p.fallDistance = 0;
        for (int i = 0; i < 5; i++) if (h.cd[i] > 0) h.cd[i]--;
        if (h.comboCd > 0) h.comboCd--;

        if (h.charge >= 0) {
            float c = (float) Math.min(1, h.charge++ / (Abilities.chargeSeconds(h.form) * 20));
            Vec3 fist = p.getEyePosition().add(p.getLookAngle()).add(0, -0.5, 0);
            if (h.form == Hero.ULTIMATE) { // in forma normale si illumina solo il braccio
                Fx.p(l, Fx.GOLD, fist, 2 + (int) (c * 10), 0.15 + c * 0.2, 0);
                Fx.p(l, ParticleTypes.ELECTRIC_SPARK, fist, 1 + (int) (c * 8), 0.2, 0.3);
            }
        }
        if (h.form == Hero.ULTIMATE) {
            if (h.beam) Abilities.beamTick(p);
            h.meter -= (100 / Cfg.get("ultDurationSeconds") + (h.beam ? Cfg.get("beamExtraDrain") : 0)) / 20;
            h.moveLight(p);
            if (h.meter <= 0) {
                h.meter = 0; h.form = Hero.NORMAL; h.beam = false;
                h.clearLight();
                h.applyHealth(p);
            }
        }
        boolean resting = p.tickCount - h.lastHurt > Cfg.get("outOfCombatSeconds") * 20;
        boolean sun = l.isDay() && l.canSeeSky(p.blockPosition());
        if (h.form != Hero.ECLIPSE && p.tickCount % 20 == 0 && (resting || sun))
            p.heal((float) Cfg.get("regenPerSecond"));
        if (p.tickCount % 2 == 0) h.sync(p);
        if (p.tickCount % 20 == 0) h.save(p); // così "Salva ed esci" non perde forma ed energia
    }

    @SubscribeEvent
    public static void attack(LivingAttackEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Hero.isHero(p) && immune(e.getSource())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void projectile(ProjectileImpactEvent e) {
        if (e.getRayTraceResult() instanceof EntityHitResult r && r.getEntity() instanceof ServerPlayer p && Hero.isHero(p)) {
            var shot = e.getProjectile();
            // tridenti e perle non vanno distrutti (il danno è già annullato); i propri colpi nemmeno
            if (shot instanceof ThrownTrident || shot instanceof ThrownEnderpearl || shot.getOwner() == p) return;
            e.setCanceled(true);
            Fx.p(p.serverLevel(), ParticleTypes.CRIT, shot.position(), 8, 0.1, 0.2);
            shot.discard();
        }
    }

    @SubscribeEvent
    public static void hurt(LivingHurtEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Hero.isHero(p)) {
            Hero.of(p).lastHurt = p.tickCount;
            if (!e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY))
                e.setAmount(e.getAmount() * (float) (1 - Cfg.get("damageReduction")));
        }
        if (e.getSource().getEntity() instanceof ServerPlayer a && a != e.getEntity() && Hero.isHero(a)) {
            Hero h = Hero.of(a);
            h.lastHurt = a.tickCount;
            float dealt = Math.min(e.getAmount(), e.getEntity().getHealth());
            if (h.form == Hero.NORMAL) h.meter = (float) Math.min(100, h.meter + dealt * Cfg.get("meterPerDamage"));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !Hero.isHero(p)) return;
        Hero h = Hero.of(p);
        // la caduta nel vuoto uccide sempre; /kill invece risveglia l'Eclissi
        if (h.form != Hero.NORMAL || e.getSource().is(DamageTypes.FELL_OUT_OF_WORLD)) {
            h.reset(p);
            h.save(p);
            return;
        }
        e.setCanceled(true);
        h.form = Hero.ECLIPSE; h.charge = -1; h.beam = false; h.meter = 0;
        java.util.Arrays.fill(h.cd, 0);
        h.applyHealth(p);
        p.setHealth(p.getMaxHealth());
        p.removeAllEffects();
        var l = p.serverLevel();
        Fx.screen(l, p.position(), 3f, 0x05000A);
        Fx.sound(l, p.position(), Aureon.DARK.get(), 4f, 0.5f);
        Fx.sound(l, p.position(), Aureon.ECLIPSE_VOICE.get(), 4f, 1f);
        Fx.pOthers(l, Fx.BLACK, p.position().add(0, 1, 0), 500, 3, 0, p);
        Fx.anim(p, Fx.A_ULT, 40);
        Fx.effect(l, Fx.PILLAR, p.position(), p.position(), 2.5f, 0x14001F, 50);
        Fx.effect(l, Fx.DOME, p.position(), p.position(), 10f, 0x10001A, 30);
        Fx.effect(l, Fx.SHOCK, p.position(), p.position(), 18f, 0x8030FF, 24);
        for (int i = 0; i < 10; i++)
            Fx.effect(l, Fx.BOLT, p.position().add(0, 1, 0), p.position().add((l.random.nextDouble() - 0.5) * 14,
                    l.random.nextDouble() * 9, (l.random.nextDouble() - 0.5) * 14), 0.15f, 0x9040FF, 16);
        Fx.pOthers(l, ParticleTypes.LARGE_SMOKE, p.position(), 250, 3, 0.05, p);
        h.save(p);
        h.sync(p);
        p.displayClientMessage(Component.translatable("msg.aureon.eclipse"), true);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Hero.isHero(p)) {
            Hero h = Hero.of(p);
            h.reset(p);
            p.setHealth(p.getMaxHealth());
            h.sync(p);
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Hero.isHero(p)) Hero.of(p).load(p);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Hero.isHero(p)) {
            Hero h = Hero.of(p);
            h.save(p);
            h.clearLight();
            Hero.ALL.remove(p.getUUID());
        }
    }

    @SubscribeEvent
    public static void track(PlayerEvent.StartTracking e) {
        if (e.getTarget() instanceof ServerPlayer p && Hero.isHero(p)) Hero.of(p).sync(p);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Hero.isHero(p)) { Hero.of(p).applyHealth(p); Hero.of(p).sync(p); }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) { Hero.ALL.clear(); } // niente dati tra un mondo e l'altro

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        Hero.ALL.values().forEach(Hero::clearLight);
        Abilities.clear();
    }
}
