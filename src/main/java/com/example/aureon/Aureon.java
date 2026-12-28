package com.example.aureon;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(Aureon.ID)
public class Aureon {
    public static final String ID = "aureon";
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ID);

    public static final RegistryObject<SoundEvent> VOICE = sound("ultimate_voice"), BOOM = sound("boom"),
            CHARGE = sound("charge"), BURST = sound("burst"), BEAM = sound("beam"), FLARE = sound("flare"),
            GRIP = sound("grip"), DARK = sound("eclipse"), SHADOW = sound("shadow");

    public static final RegistryObject<SoundEvent> ASCEND = sound("ascend"), SYRINGE = sound("syringe"), BLAST = sound("blast"), LASER = sound("laser"), SHADOWED = sound("shadowed"), POWERUP = sound("powerup"), POWERUP_ULT = sound("powerup_ult"), POINT_VOICE = sound("eclipse_point_voice"), ECLIPSE_VOICE = sound("eclipse_voice"),
            POINT_VOICE_2 = sound("eclipse_point_voice_2"),
            DARKNESS_VOICE = sound("eclipse_darkness_voice"),
            NIGHTMARE_VOICE = sound("eclipse_nightmare_voice");

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    public static final RegistryObject<Item> SOLAR_SYRINGE = ITEMS.register("solar_syringe", () -> new SyringeItem(true));
    public static final RegistryObject<Item> NULL_SYRINGE = ITEMS.register("null_syringe", () -> new SyringeItem(false));

    private static RegistryObject<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(ID, name)));
    }

    public Aureon() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        SOUNDS.register(bus);
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.COMBAT) { e.accept(SOLAR_SYRINGE); e.accept(NULL_SYRINGE); }
        });
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, Cfg.SPEC);
        Net.register();
    }
}
