package com.example.aureon;

import com.example.aureon.client.ClientEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

public class Net {
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(Aureon.ID, "main"), () -> "4", "4"::equals, "4"::equals);

    public record Key(int slot, boolean down) {}
    public record Sync(int id, boolean hero, int form, float meter, int charge, boolean beam, boolean grip, int[] cd) {}
    public record Screen(float shake, int color) {}
    public record ConfigRequest() {}
    public record ConfigData(Map<String, Double> values, boolean canEdit) {}
    public record ConfigSet(String name, double value) {}
    public record Anim(int id, int kind, int ticks) {}
    public record Effect(int kind, Vec3 a, Vec3 b, float size, int color, int life) {}

    public static void register() {
        registerVisuals();
        CHANNEL.registerMessage(0, Key.class,
                (m, b) -> { b.writeByte(m.slot); b.writeBoolean(m.down); },
                b -> new Key(b.readByte(), b.readBoolean()),
                (m, c) -> server(c, p -> Abilities.key(p, m.slot, m.down)));
        CHANNEL.registerMessage(1, Sync.class,
                (m, b) -> { b.writeInt(m.id); b.writeBoolean(m.hero); b.writeByte(m.form); b.writeFloat(m.meter);
                    b.writeInt(m.charge); b.writeBoolean(m.beam); b.writeBoolean(m.grip); b.writeVarIntArray(m.cd); },
                b -> new Sync(b.readInt(), b.readBoolean(), b.readByte(), b.readFloat(), b.readInt(), b.readBoolean(), b.readBoolean(), b.readVarIntArray()),
                (m, c) -> client(c, () -> ClientEvents.sync(m)));
        CHANNEL.registerMessage(2, Screen.class,
                (m, b) -> { b.writeFloat(m.shake); b.writeInt(m.color); },
                b -> new Screen(b.readFloat(), b.readInt()),
                (m, c) -> client(c, () -> ClientEvents.screen(m)));
        CHANNEL.registerMessage(3, ConfigRequest.class, (m, b) -> {}, b -> new ConfigRequest(),
                (m, c) -> server(c, Net::sendConfig));
        CHANNEL.registerMessage(4, ConfigData.class,
                (m, b) -> { b.writeMap(m.values, FriendlyByteBuf::writeUtf, FriendlyByteBuf::writeDouble); b.writeBoolean(m.canEdit); },
                b -> new ConfigData(b.readMap(LinkedHashMap::new, FriendlyByteBuf::readUtf, FriendlyByteBuf::readDouble), b.readBoolean()),
                (m, c) -> client(c, () -> ClientEvents.config(m)));
        CHANNEL.registerMessage(5, ConfigSet.class,
                (m, b) -> { b.writeUtf(m.name); b.writeDouble(m.value); },
                b -> new ConfigSet(b.readUtf(64), b.readDouble()),
                (m, c) -> server(c, p -> {
                    if (p.hasPermissions(2)) {
                        Cfg.set(m.name, m.value);
                        for (ServerPlayer o : p.server.getPlayerList().getPlayers())
                            if (Hero.isHero(o)) Hero.of(o).applyHealth(o);
                    }
                }));
    }

    private static void vec(FriendlyByteBuf b, Vec3 v) { b.writeDouble(v.x); b.writeDouble(v.y); b.writeDouble(v.z); }

    private static Vec3 vec(FriendlyByteBuf b) { return new Vec3(b.readDouble(), b.readDouble(), b.readDouble()); }

    private static void registerVisuals() {
        CHANNEL.registerMessage(6, Anim.class,
                (m, b) -> { b.writeInt(m.id); b.writeByte(m.kind); b.writeInt(m.ticks); },
                b -> new Anim(b.readInt(), b.readByte(), b.readInt()),
                (m, c) -> client(c, () -> ClientEvents.anim(m)));
        CHANNEL.registerMessage(7, Effect.class,
                (m, b) -> { b.writeByte(m.kind); vec(b, m.a); vec(b, m.b); b.writeFloat(m.size); b.writeInt(m.color); b.writeInt(m.life); },
                b -> new Effect(b.readByte(), vec(b), vec(b), b.readFloat(), b.readInt(), b.readInt()),
                (m, c) -> client(c, () -> ClientEvents.effect(m)));
    }

    private static void sendConfig(ServerPlayer p) {
        Map<String, Double> v = new LinkedHashMap<>();
        Cfg.VALUES.forEach((k, c) -> v.put(k, c.get()));
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new ConfigData(v, p.hasPermissions(2)));
    }

    private static void server(Supplier<NetworkEvent.Context> c, java.util.function.Consumer<ServerPlayer> r) {
        c.get().enqueueWork(() -> { ServerPlayer p = c.get().getSender(); if (p != null) r.accept(p); });
        c.get().setPacketHandled(true);
    }

    private static void client(Supplier<NetworkEvent.Context> c, Runnable r) {
        c.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> r.run()));
        c.get().setPacketHandled(true);
    }
}
