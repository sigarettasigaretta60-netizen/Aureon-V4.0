package com.example.aureon;

import net.minecraftforge.common.ForgeConfigSpec;
import java.util.LinkedHashMap;
import java.util.Map;

/** Tutti i valori stanno in una mappa, così il menu in gioco li elenca da solo. */
public class Cfg {
    public static final ForgeConfigSpec SPEC;
    public static final Map<String, ForgeConfigSpec.DoubleValue> VALUES = new LinkedHashMap<>();
    private static final ForgeConfigSpec.Builder B = new ForgeConfigSpec.Builder();

    static {
        def("enableBlockDestruction", 1, 0, 1);
        def("hpNormal", 230, 20, 1024); def("hpUltimate", 325, 20, 1024); def("hpEclipse", 400, 20, 1024);
        def("damageReduction", 0.35, 0, 0.9);
        def("regenPerSecond", 3, 0, 100); def("outOfCombatSeconds", 5, 0, 120);
        def("punchChargeSeconds", 3.5, 0.5, 20);
        def("meterPerDamage", 0.5, 0, 20); def("ultDurationSeconds", 160, 10, 600); def("beamExtraDrain", 0, 0, 100);
        def("beamMaxSeconds", 7.44, 1, 60);
        def("supernovaChargeSeconds", 1.5, 0.5, 20); def("flightSpeed", 3.5, 0.5, 6); def("ultFlightSpeed", 5, 0.5, 7);
        def("crushRadius", 20, 4, 40); def("crushMaxTargets", 20, 1, 50);
        def("lifeSteal", 8, 0, 100);
        def("punchDamage", 30, 0, 500); def("supernovaDamage", 120, 0, 1000);
        def("punchRadius", 4, 0, 12); def("supernovaRadius", 11, 0, 12);
        def("beamDamagePerTick", 2, 0, 50);
        def("gripDamage", 10, 0, 200); def("crushDamagePerSecond", 12, 0, 200);
        
        
        def("debrisAmount", 140, 0, 400);
        def("lanceDamage", 14, 0, 300); def("bladeDamage", 8, 0, 200); def("starDamage", 14, 0, 300); def("starRadius", 2.5, 0, 6);
        def("dashDamage", 16, 0, 300); def("sunDamage", 60, 0, 1000); def("sunRadius", 8, 0, 12);
        def("handsDamage", 8, 0, 200); def("chainsDamage", 22, 0, 300); def("waveDamage", 24, 0, 300);
        def("darknessDuration", 60, 5, 300);
        def("cataclysmRadius", 85, 10, 85); def("cataclysmCost", 70, 0, 100); def("cataclysmDamage", 120, 0, 2000);
        def("cataclysmChargeSeconds", 4, 1, 20); def("cataclysmCraterRadius", 22, 0, 30);
        def("slabDamage", 25, 0, 500); def("ultSlabDamage", 60, 0, 1000);
        def("slabCrater", 5, 0, 12); def("ultSlabCrater", 10, 0, 12);
        def("comboCooldown", 12, 0, 120); def("quickComboCooldown", 6, 0, 120); def("comboExplosionRadius", 9, 0, 12);
        def("shadowRemovesMobs", 1, 0, 1); def("shadowTrapSeconds", 6, 1, 30);
        def("darknessRadius", 30, 5, 64); def("darknessDamage", 4, 0, 100);
        def("nightmareDamage", 5, 0, 100);
        String[] k = {"Z", "X", "C", "V", "B"};
        double[] n = {1, 1, 12, 7, 8}, v = {4, 45, 10, 12, 5};
        for (int i = 0; i < 5; i++) { def("cooldown" + k[i], n[i], 0, 120); def("darkCooldown" + k[i], v[i], 0, 120); }
        SPEC = B.build();
    }

    private static void def(String name, double d, double min, double max) {
        VALUES.put(name, B.defineInRange(name, d, min, max));
    }

    public static double get(String name) { return VALUES.get(name).get(); }

    public static void set(String name, double v) {
        var c = VALUES.get(name);
        if (c == null || !Double.isFinite(v)) return;
        ForgeConfigSpec.ValueSpec spec = SPEC.getSpec().get(c.getPath());
        if (spec.test(v)) { c.set(v); SPEC.save(); }
    }
}
