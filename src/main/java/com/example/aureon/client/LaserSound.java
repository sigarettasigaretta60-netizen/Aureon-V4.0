package com.example.aureon.client;

import com.example.aureon.Aureon;
import com.example.aureon.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import java.util.HashMap;
import java.util.Map;

/** Suono del laser: segue il giocatore e si ferma quando il raggio si spegne. */
public class LaserSound extends AbstractTickableSoundInstance {
    private static final Map<Integer, LaserSound> PLAYING = new HashMap<>();
    private final Entity owner;

    private LaserSound(Entity owner) {
        super(Aureon.LASER.get(), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.owner = owner;
        this.volume = 2f;
        follow();
    }

    private void follow() { x = owner.getX(); y = owner.getY(); z = owner.getZ(); }

    private static boolean beaming(int id) {
        Net.Sync s = ClientEvents.STATES.get(id);
        return s != null && s.beam();
    }

    @Override
    public void tick() {
        if (owner.isRemoved() || !beaming(owner.getId())) stop();
        else follow();
    }

    static void update() {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        PLAYING.keySet().removeIf(id -> !beaming(id));
        for (var p : mc.level.players())
            if (beaming(p.getId()) && !PLAYING.containsKey(p.getId())) {
                LaserSound sound = new LaserSound(p);
                PLAYING.put(p.getId(), sound);
                mc.getSoundManager().play(sound);
            }
    }
}
