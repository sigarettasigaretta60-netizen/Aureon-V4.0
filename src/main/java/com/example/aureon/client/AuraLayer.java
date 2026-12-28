package com.example.aureon.client;

import com.example.aureon.Aureon;
import com.example.aureon.Hero;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Velo dorato luminoso (ultimate) o corpo d'ombra (Eclissi). */
public class AuraLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation WHITE = new ResourceLocation(Aureon.ID, "textures/white.png");

    public AuraLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) { super(parent); }

    private static final ResourceLocation EYES = new ResourceLocation(Aureon.ID, "textures/eyes.png");

    private static final ResourceLocation SUIT = new ResourceLocation(Aureon.ID, "textures/suit.png");
    private static boolean drawingArm;

    /** La tuta compare quando hai i poteri, tranne nell'Eclissi. */
    static boolean suited(AbstractClientPlayer p) {
        var s = ClientEvents.STATES.get(p.getId());
        return s != null && s.form() != Hero.ECLIPSE;
    }

    /** Disegna un pezzo un filo più grande, così copre anche il secondo strato della skin. */
    private static void part(net.minecraft.client.model.geom.ModelPart part, PoseStack pose, VertexConsumer v, int light,
                             float wide, float deep) {
        part.xScale = wide; part.yScale = 1.03f; part.zScale = deep;
        part.render(pose, v, light, OverlayTexture.NO_OVERLAY);
        part.xScale = 1; part.yScale = 1; part.zScale = 1;
    }

    private static void suit(PlayerModel<AbstractClientPlayer> m, PoseStack pose, MultiBufferSource buffers, int light) {
        VertexConsumer v = buffers.getBuffer(RenderType.entityCutoutNoCull(SUIT));
        part(m.body, pose, v, light, 1.07f, 1.16f);
        part(m.rightArm, pose, v, light, 1.15f, 1.15f);
        part(m.leftArm, pose, v, light, 1.15f, 1.15f);
        part(m.rightLeg, pose, v, light, 1.14f, 1.14f);
        part(m.leftLeg, pose, v, light, 1.14f, 1.14f);
    }

    private static float charge(AbstractClientPlayer p) {
        var s = ClientEvents.STATES.get(p.getId());
        if (s == null || s.charge() < 0 || s.form() != Hero.NORMAL) return 0;
        return Math.max(0.05f, Math.min(1, s.charge() / Hud.chargeTicks(Hero.NORMAL)));
    }

    /** Il braccio destro si accende di giallo man mano che il pugno si carica. */
    static void glowArm(PlayerModel<AbstractClientPlayer> model, PoseStack pose, MultiBufferSource buffers, int light, float c) {
        for (int pass = 0; pass < 2; pass++) {
            float scale = pass == 0 ? 1.06f : 1.12f + 0.1f * c;
            VertexConsumer v = buffers.getBuffer(pass == 0 ? RenderType.entityTranslucentEmissive(WHITE) : RenderType.eyes(WHITE));
            var arm = model.rightArm;
            arm.xScale = scale; arm.yScale = 1.02f; arm.zScale = scale;
            if (pass == 0) arm.render(pose, v, light, OverlayTexture.NO_OVERLAY, 1f, 0.85f, 0.1f, 0.85f * c);
            else arm.render(pose, v, light, OverlayTexture.NO_OVERLAY, 0.7f * c, 0.5f * c, 0.05f * c, 1f);
            arm.xScale = 1; arm.yScale = 1; arm.zScale = 1;
        }
    }

    /** In prima persona: manica della tuta (o ombra nell'Eclissi) e bagliore di carica. */
    static boolean firstPerson(net.minecraftforge.client.event.RenderArmEvent e) {
        if (drawingArm) return false; // il disegno del braccio rilancia lo stesso evento
        AbstractClientPlayer p = e.getPlayer();
        var s = ClientEvents.STATES.get(p.getId());
        if (s == null) return false;
        boolean right = e.getArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        var renderer = (net.minecraft.client.renderer.entity.player.PlayerRenderer)
                net.minecraft.client.Minecraft.getInstance().getEntityRenderDispatcher().<AbstractClientPlayer>getRenderer(p);
        var pose = e.getPoseStack();
        var buffers = e.getMultiBufferSource();
        int light = e.getPackedLight();
        drawingArm = true;
        try {
            if (right) renderer.renderRightHand(pose, buffers, light, p);
            else renderer.renderLeftHand(pose, buffers, light, p);
        } finally { drawingArm = false; }
        var model = renderer.getModel();
        var arm = right ? model.rightArm : model.leftArm;
        if (s.form() == Hero.ECLIPSE) {
            arm.xScale = 1.16f; arm.zScale = 1.16f;
            arm.render(pose, buffers.getBuffer(RenderType.entityTranslucent(WHITE)), light, OverlayTexture.NO_OVERLAY,
                    0.02f, 0f, 0.05f, 0.9f);
            arm.xScale = 1; arm.zScale = 1;
        } else part(arm, pose, buffers.getBuffer(RenderType.entityCutoutNoCull(SUIT)), light, 1.15f, 1.15f);
        float c = charge(p);
        if (c > 0 && right) glowArm(model, pose, buffers, light, c);
        return true;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer p, float swing,
                       float amount, float partial, float age, float yaw, float pitch) {
        int form = ClientEvents.FORMS.getOrDefault(p.getId(), 0);
        if (p.isInvisible()) return;
        if (suited(p)) suit(getParentModel(), pose, buffers, light);
        if (form == Hero.NORMAL) {
            float charge = charge(p);
            if (charge > 0) glowArm(getParentModel(), pose, buffers, light, charge);
            return;
        }
        boolean dark = form == Hero.ECLIPSE;
        VertexConsumer v = buffers.getBuffer(dark ? RenderType.entityTranslucent(WHITE) : RenderType.entityTranslucentEmissive(WHITE));
        pose.pushPose();
        pose.scale(1.03f, 1.02f, 1.03f);
        getParentModel().renderToBuffer(pose, v, light, OverlayTexture.NO_OVERLAY,
                dark ? 0.02f : 1f, dark ? 0f : 0.97f, dark ? 0.05f : 0.9f, dark ? 0.88f : 0.14f);
        pose.popPose();
        float pulse = 0.85f + 0.15f * (float) Math.sin(age * 0.25f);
        if (!dark) { // alone chiaro attorno al corpo
            pose.pushPose();
            pose.scale(1.1f, 1.05f, 1.1f);
            getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(WHITE)), light, OverlayTexture.NO_OVERLAY,
                    0.16f * pulse, 0.15f * pulse, 0.11f * pulse, 1f);
            pose.popPose();
        }
        pose.pushPose();
        pose.scale(1.045f, 1.025f, 1.045f);
        getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(EYES)), light, OverlayTexture.NO_OVERLAY,
                dark ? 0.75f : 1f, dark ? 0.35f : 0.95f, dark ? 1f : 0.7f, 1f);
        pose.popPose();
    }
}