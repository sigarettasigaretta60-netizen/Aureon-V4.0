package com.example.aureon.client;

import com.example.aureon.Aureon;
import com.example.aureon.Hero;
import com.example.aureon.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import java.util.HashSet;
import java.util.Set;

/** Suono mentre il pugno si carica: si ferma appena lo rilasci. */
public class ChargeSound extends AbstractTickableSoundInstance {
    private static final Set<Integer> PLAYING = new HashSet<>();
    private final Entity owner;

    private ChargeSound(Entity owner, boolean ult) {
        super((ult ? Aureon.POWERUP_ULT : Aureon.POWERUP).get(), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.owner = owner;
        this.volume = 1.5f;
        follow();
    }

    private void follow() { x = owner.getX(); y = owner.getY(); z = owner.getZ(); }

    private static boolean charging(int id) {
        Net.Sync s = ClientEvents.STATES.get(id);
        return s != null && s.charge() >= 0;
    }

    @Override
    public void tick() {
        if (owner.isRemoved() || !charging(owner.getId())) stop();
        else follow();
    }

    static void update() {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        PLAYING.removeIf(id -> !charging(id));
        for (var p : mc.level.players())
            if (charging(p.getId()) && PLAYING.add(p.getId()))
                mc.getSoundManager().play(new ChargeSound(p, ClientEvents.STATES.get(p.getId()).form() == Hero.ULTIMATE));
    }
}
