package com.example.aureon.client;

import com.example.aureon.Aureon;
import com.example.aureon.Hero;
import com.example.aureon.Net;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import com.example.aureon.SyringeItem;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import java.util.HashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = Aureon.ID, value = Dist.CLIENT)
public class ClientEvents {
    static final int[] DEFAULTS = {GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_C, GLFW.GLFW_KEY_V,
            GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_N, GLFW.GLFW_KEY_O};
    static final KeyMapping[] KEYS = new KeyMapping[7];
    static {
        for (int i = 0; i < 7; i++)
            KEYS[i] = new KeyMapping("key.aureon." + i, KeyConflictContext.IN_GAME,
                    InputConstants.Type.KEYSYM, DEFAULTS[i], "key.categories.aureon");
    }
    private static final boolean[] held = new boolean[6];
    static final Map<Integer, Integer> FORMS = new HashMap<>();
    static final Map<Integer, Net.Sync> STATES = new HashMap<>();

    public static void anim(Net.Anim a) {
        Anims.start(a);
        var mc = Minecraft.getInstance();
        if (mc.level == null || a.ticks() < 5 || a.kind() == com.example.aureon.Fx.A_TUMBLE
                || !(mc.level.getEntity(a.id()) instanceof net.minecraft.world.entity.player.Player p)) return;
        Net.Sync s = STATES.get(a.id());
        int color = s != null && s.form() == Hero.ECLIPSE ? 0x8030FF : 0xFFD840;
        WorldFx.add(new Net.Effect(com.example.aureon.Fx.SHOCK, p.position(), p.position(), 2.6f, color, 10));
        if (p == mc.player && mc.options.getCameraType().isFirstPerson()) return;
        var hands = p.getEyePosition().add(p.getLookAngle().scale(0.9)).add(0, -0.3, 0);
        WorldFx.add(new Net.Effect(com.example.aureon.Fx.STAR, hands, hands, 0.9f, color, 7));
    }

    public static void effect(Net.Effect e) { WorldFx.add(e); }
    static Net.Sync me;
    private static float shake, flash, fovKick;
    /** Altezza dello schermo a cui disegnare la barra della vita, -1 se non va mostrata. */
    static int hpY = -1;

    static {
        SyringeItem.clientCheck = give -> give ? me == null : me != null && me.form() != Hero.ECLIPSE;
    }

    static float kick(float partial) { return fovKick; }
    private static int flashColor;

    public static void sync(Net.Sync s) {
        if (s.hero()) { FORMS.put(s.id(), s.form()); STATES.put(s.id(), s); }
        else { FORMS.remove(s.id()); STATES.remove(s.id()); }
        var p = Minecraft.getInstance().player;
        if (p != null && p.getId() == s.id()) me = s.hero() ? s : null;
    }

    public static void screen(Net.Screen s) {
        shake = Math.max(shake, s.shake());
        if (s.shake() > 1) fovKick = Math.max(fovKick, Math.min(10, s.shake() * 3.5f));
        if (s.color() != 0) { flashColor = s.color(); flash = 1; }
    }

    public static void config(Net.ConfigData d) { Minecraft.getInstance().setScreen(new ConfigScreen(d)); }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) { me = null; FORMS.clear(); STATES.clear(); Anims.clear(); WorldFx.clear(); return; }
        if (!Minecraft.getInstance().isPaused()) { Anims.tick(); WorldFx.tick(); Hud.tick(me); LaserSound.update(); ChargeSound.update(); }
        shake *= 0.84f;
        flash *= 0.86f;
        fovKick *= 0.72f;
        while (KEYS[6].consumeClick()) Net.CHANNEL.sendToServer(new Net.ConfigRequest());
        for (int i = 0; i < 6; i++) {
            boolean down = KEYS[i].isDown();
            if (down != held[i]) { held[i] = down; if (me != null) Net.CHANNEL.sendToServer(new Net.Key(i, down)); }
        }
        // volo supersonico: il movimento del giocatore si calcola sul client
        if (me != null && p.getAbilities().flying && p.isSprinting() && p.input.forwardImpulse > 0) {
            double speed = Anims.flightSpeed(me.form());
            p.setDeltaMovement(p.getDeltaMovement().lerp(p.getLookAngle().scale(speed), 0.3));
        }
    }

    @SubscribeEvent
    public static void arm(RenderArmEvent e) { if (AuraLayer.firstPerson(e)) e.setCanceled(true); }

    /** M1 lancia chi è sospeso dalla telecinesi, invece di attaccare. */
    @SubscribeEvent
    public static void attack(InputEvent.InteractionKeyMappingTriggered e) {
        if (me == null || !me.grip() || !e.isAttack()) return;
        e.setCanceled(true);
        e.setSwingHand(false);
        Net.CHANNEL.sendToServer(new Net.Key(6, true));
    }

    /**
     * Evita che la trasformazione lasci la visuale inclinata come in una morte.
     */
    @SubscribeEvent
    public static void noDrainShake(TickEvent.RenderTickEvent e) {
        var p = Minecraft.getInstance().player;
        if (e.phase != TickEvent.Phase.START || p == null || me == null || me.form() != Hero.ECLIPSE || p.getHealth() <= 0) return;
        p.deathTime = 0;
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        var p = Minecraft.getInstance().player;
        if (shake < 0.05f || p == null) return;
        // scossa a onde sovrapposte: forte ma senza scatti casuali
        double t = p.tickCount + e.getPartialTick();
        e.setPitch(e.getPitch() + (float) (Math.sin(t * 2.7) * 0.75 + Math.sin(t * 5.3) * 0.35) * shake);
        e.setYaw(e.getYaw() + (float) (Math.sin(t * 3.4 + 1.3) * 0.7 + Math.sin(t * 6.1) * 0.3) * shake);
        e.setRoll(e.getRoll() + (float) Math.sin(t * 2.2 + 2) * shake * 1.5f);
    }

    @SubscribeEvent
    public static void hideHearts(RenderGuiOverlayEvent.Pre e) {
        if (me == null || e.getOverlay() != VanillaGuiOverlay.PLAYER_HEALTH.type()) return;
        e.setCanceled(true);
        Minecraft mc = Minecraft.getInstance();
        hpY = -1;
        // lo spazio riservato tiene l'armatura sopra la nostra barra
        if (mc.gui instanceof ForgeGui gui && mc.gameMode != null && mc.gameMode.canHurtPlayer()) {
            hpY = mc.getWindow().getGuiScaledHeight() - gui.leftHeight;
            gui.leftHeight += 11;
        }
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        GuiGraphics g = e.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        if (flash > 0.02f) g.fill(0, 0, w, h, (int) (flash * 190) << 24 | flashColor);
        if (me != null && !mc.options.hideGui) Hud.draw(g, mc.font, mc.player, me, w, h);
    }

    @Mod.EventBusSubscriber(modid = Aureon.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class ModBus {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) { for (KeyMapping k : KEYS) e.register(k); }

        @SubscribeEvent
        public static void layers(EntityRenderersEvent.AddLayers e) {
            for (String skin : e.getSkins()) {
                PlayerRenderer r = e.getSkin(skin);
                if (r != null) r.addLayer(new AuraLayer(r));
            }
        }
    }
}
