package com.example.aureon.client;

import com.example.aureon.Net;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;

/** Menu di configurazione a schede, con pulsanti - e +. */
public class ConfigScreen extends Screen {
    private static final String[] TABS = {"life", "damage", "time", "world"};
    private final Net.ConfigData data;
    private final Map<String, String> text = new LinkedHashMap<>();
    private int tab, page;

    public ConfigScreen(Net.ConfigData data) {
        super(Component.translatable("screen.aureon.config"));
        this.data = data;
        data.values().forEach((k, v) -> text.put(k, format(v)));
    }

    private static String format(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 100) / 100.0);
    }

    private static int category(String k) {
        if (k.startsWith("hp") || k.startsWith("regen") || k.startsWith("outOf") || k.equals("damageReduction") || k.equals("lifeSteal")) return 0;
        if (k.endsWith("Damage") || k.contains("DamagePer") || k.startsWith("ripMax")) return 1;
        if (k.endsWith("Radius") || k.startsWith("enable") || k.startsWith("debris") || k.startsWith("crushMax") || k.contains("Speed")) return 3;
        return 2;
    }

    private List<String> names() { return text.keySet().stream().filter(k -> category(k) == tab).toList(); }

    private int rows() { return Math.max(1, (height - 100) / 22); }

    private double number(String name) {
        try { return Double.parseDouble(text.get(name).trim().replace(',', '.')); }
        catch (NumberFormatException e) { return data.values().get(name); }
    }

    private void step(String name, int dir) {
        double v = data.values().get(name);
        double step = v >= 100 ? 10 : v >= 10 ? 1 : v >= 2 ? 0.5 : 0.05;
        if (name.startsWith("enable")) step = 1;
        double next = Math.max(0, number(name) + dir * step);
        text.put(name, format(name.startsWith("enable") ? Math.min(1, next) : next));
        rebuildWidgets();
    }

    @Override
    protected void init() {
        for (int i = 0; i < TABS.length; i++) {
            int t = i;
            Button b = Button.builder(Component.translatable("screen.aureon.tab." + TABS[i]), x -> { tab = t; page = 0; rebuildWidgets(); })
                    .bounds(width / 2 - 160 + i * 81, 28, 77, 20).build();
            b.active = tab != i;
            addRenderableWidget(b);
        }
        List<String> names = names();
        int rows = rows(), pages = Math.max(1, (names.size() + rows - 1) / rows);
        page = Math.max(0, Math.min(page, pages - 1));
        for (int i = 0; i < rows && page * rows + i < names.size(); i++) {
            String name = names.get(page * rows + i);
            int y = 54 + i * 22;
            EditBox box = new EditBox(font, width / 2 + 72, y, 62, 18, Component.literal(name));
            box.setValue(text.get(name));
            box.setResponder(v -> text.put(name, v));
            box.setEditable(data.canEdit());
            addRenderableWidget(box);
            Button minus = Button.builder(Component.literal("-"), x -> step(name, -1)).bounds(width / 2 + 50, y, 18, 18).build();
            Button plus = Button.builder(Component.literal("+"), x -> step(name, 1)).bounds(width / 2 + 138, y, 18, 18).build();
            minus.active = plus.active = data.canEdit();
            addRenderableWidget(minus);
            addRenderableWidget(plus);
        }
        int y = height - 28;
        addRenderableWidget(Button.builder(Component.literal("<"), b -> { page--; rebuildWidgets(); }).bounds(width / 2 - 160, y, 20, 20).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> { page++; rebuildWidgets(); }).bounds(width / 2 - 136, y, 20, 20).build());
        Button save = Button.builder(Component.translatable("screen.aureon.save"), b -> save()).bounds(width / 2 - 75, y, 110, 20).build();
        save.active = data.canEdit();
        addRenderableWidget(save);
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose()).bounds(width / 2 + 45, y, 110, 20).build());
    }

    private void save() {
        for (String k : text.keySet()) {
            double d = number(k);
            if (Math.abs(d - data.values().get(k)) > 0.001) Net.CHANNEL.sendToServer(new Net.ConfigSet(k, d));
        }
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        int l = width / 2 - 170, r = width / 2 + 170;
        g.fill(l - 1, 5, r + 1, height - 3, 0xFFFFC928);
        g.fillGradient(l, 6, r, height - 4, 0xF01C2440, 0xF0080A12);
        g.drawCenteredString(font, title, width / 2, 13, 0xFFD030);
        List<String> names = names();
        int rows = rows();
        for (int i = 0; i < rows && page * rows + i < names.size(); i++) {
            int y = 54 + i * 22;
            if (i % 2 == 0) g.fill(l + 4, y - 2, r - 4, y + 20, 0x20FFFFFF);
            g.drawString(font, Component.translatable("cfg.aureon." + names.get(page * rows + i)), l + 10, y + 5, 0xFFFFFF);
        }
        super.render(g, mx, my, partial);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
