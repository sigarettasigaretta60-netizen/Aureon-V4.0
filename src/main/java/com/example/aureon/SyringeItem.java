package com.example.aureon;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.function.Predicate;

/** Siringa solare (dà i poteri) e siringa di annullamento (li toglie). Tieni premuto il tasto destro. */
public class SyringeItem extends Item {
    /** Sul client dice se ha senso iniziare l'iniezione (lo imposta il client). */
    public static Predicate<Boolean> clientCheck = give -> true;
    private final boolean give;

    public SyringeItem(boolean give) {
        super(new Item.Properties().stacksTo(1).rarity(give ? Rarity.EPIC : Rarity.RARE));
        this.give = give;
    }

    /** Null se l'iniezione è permessa, altrimenti il messaggio da mostrare. */
    private String refusal(ServerPlayer p) {
        if (give) return Hero.isHero(p) ? "msg.aureon.already" : null;
        if (!Hero.isHero(p)) return "msg.aureon.nopowers";
        return Hero.of(p).form == Hero.ECLIPSE ? "msg.aureon.voidonly" : null;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer p) {
            String no = refusal(p);
            if (no != null) {
                p.displayClientMessage(Component.translatable(no), true);
                return InteractionResultHolder.fail(stack);
            }
        } else if (!clientCheck.test(give)) {
            return InteractionResultHolder.pass(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack) { return 40; }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BOW; }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (!(user instanceof ServerPlayer p)) return;
        if (left >= 39) Fx.sound(p.serverLevel(), p.position(), Aureon.SYRINGE.get(), 2f, give ? 1f : 0.7f);
        if (left % 4 != 0) return;
        double a = left * 0.35, y = (40 - left) / 20.0;
        for (int i = 0; i < 2; i++) {
            Vec3 at = p.position().add(Math.cos(a + i * Math.PI), y, Math.sin(a + i * Math.PI));
            Fx.effect(p.serverLevel(), Fx.ORB, at, at, 0.22f, give ? 0xFFD030 : 0x9060FF, 8);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!(user instanceof ServerPlayer p) || refusal(p) != null) return stack;
        var l = p.serverLevel();
        Vec3 at = p.position();
        if (give) {
            Hero.enable(p, true);
            Fx.anim(p, Fx.A_ULT, 40);
            Fx.effect(l, Fx.PILLAR, at, at, 1.8f, 0xFFD030, 40);
            Fx.effect(l, Fx.DOME, at, at, 7f, 0xFFD030, 24);
            Fx.boom(l, at.add(0, 0.5, 0), 6);
            Fx.sound(l, at, Aureon.ASCEND.get(), 3f, 1f);
        } else {
            Hero.enable(p, false);
            Fx.anim(p, Fx.A_SPREAD, 24);
            Fx.effect(l, Fx.SHOCK, at, at, 6f, 0x9060FF, 24);
            Fx.effect(l, Fx.STAR, at.add(0, 1, 0), at, 3f, 0xC0A0FF, 14);
            Fx.sound(l, at, Aureon.SHADOW.get(), 2f, 1.6f);
            p.displayClientMessage(Component.translatable("msg.aureon.removed"), true);
        }
        if (!p.isCreative()) stack.shrink(1);
        return stack;
    }
}
