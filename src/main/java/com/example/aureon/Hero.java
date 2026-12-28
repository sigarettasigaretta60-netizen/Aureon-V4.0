package com.example.aureon;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;

public class Hero {
    public static final int NORMAL = 0, ULTIMATE = 1, ECLIPSE = 2;
    private static final UUID HP_ID = UUID.fromString("6f1c9d52-1b7a-4a57-9f55-3a1e1f0b7a10");
    public static final Map<UUID, Hero> ALL = new HashMap<>();

    public int form = NORMAL, charge = -1, lastHurt = -1000;
    public float meter;
    public boolean beam;
    public Abilities.Grip grip;
    public Abilities.Slab slab;
    public int comboCd;
    public boolean novaHeld;
    public int beamTime, nextShock;
    public final int[] cd = new int[5];
    public BlockPos light;
    public net.minecraft.server.level.ServerLevel lightLevel;

    private static CompoundTag tag(Player p) {
        CompoundTag root = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, root);
        return root;
    }

    public static boolean isHero(Player p) { return tag(p).getBoolean("aureon"); }

    public static Hero of(ServerPlayer p) { return ALL.computeIfAbsent(p.getUUID(), u -> new Hero()); }

    public static void enable(ServerPlayer p, boolean on) {
        tag(p).putBoolean("aureon", on);
        Hero h = of(p);
        h.reset(p);
        if (on) { p.setHealth(p.getMaxHealth()); }
        else {
            p.getAttribute(Attributes.MAX_HEALTH).removeModifier(HP_ID);
            p.setHealth(Math.min(p.getHealth(), p.getMaxHealth()));
            if (!p.isCreative() && !p.isSpectator()) { p.getAbilities().mayfly = false; p.getAbilities().flying = false; }
            p.onUpdateAbilities();
        }
        h.sync(p);
    }

    public void reset(ServerPlayer p) {
        form = NORMAL; meter = 0; charge = -1; beam = false; grip = null; slab = null; Arrays.fill(cd, 0); comboCd = 0;
        clearLight();
        if (isHero(p)) applyHealth(p);
    }

    public void applyHealth(ServerPlayer p) {
        double hp = Cfg.get(form == ULTIMATE ? "hpUltimate" : form == ECLIPSE ? "hpEclipse" : "hpNormal");
        var a = p.getAttribute(Attributes.MAX_HEALTH);
        a.removeModifier(HP_ID);
        a.addTransientModifier(new AttributeModifier(HP_ID, "aureon_hp", hp - a.getBaseValue(), AttributeModifier.Operation.ADDITION));
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    public void save(ServerPlayer p) {
        CompoundTag t = tag(p);
        t.putInt("aureonForm", form); t.putFloat("aureonMeter", meter); t.putFloat("aureonHp", p.getHealth());
    }

    public void load(ServerPlayer p) {
        CompoundTag t = tag(p);
        form = t.getInt("aureonForm"); meter = t.getFloat("aureonMeter");
        applyHealth(p);
        if (t.contains("aureonHp") && p.getHealth() > 0) p.setHealth(Math.max(1, Math.min(t.getFloat("aureonHp"), p.getMaxHealth())));
        sync(p);
    }

    /** Blocco di luce temporaneo che segue il giocatore durante l'ultimate. */
    public void moveLight(ServerPlayer p) {
        BlockPos pos = p.blockPosition().above();
        if (pos.equals(light) && lightLevel == p.serverLevel()) return;
        clearLight();
        if (p.serverLevel().getBlockState(pos).isAir()) {
            p.serverLevel().setBlock(pos, Blocks.LIGHT.defaultBlockState(), 3);
            light = pos; lightLevel = p.serverLevel();
        }
    }

    public void clearLight() {
        if (light != null && lightLevel.getBlockState(light).is(Blocks.LIGHT)) lightLevel.removeBlock(light, false);
        light = null;
    }

    public void sync(ServerPlayer p) {
        Net.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p),
                new Net.Sync(p.getId(), isHero(p), form, meter, charge, beam, grip != null || slab != null, cd.clone()));
    }
}
