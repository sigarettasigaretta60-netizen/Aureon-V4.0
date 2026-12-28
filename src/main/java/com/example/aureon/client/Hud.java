package com.example.aureon.client;

import com.example.aureon.Abilities;
import com.example.aureon.Cfg;
import com.example.aureon.Hero;
import com.example.aureon.Net;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Colonna di mosse a destra: caselle inclinate, tasto, icona e barra verticale. */
public class Hud {
    // icone originali 9x9
    private static final String[][] ICONS = {
        {"....#....", "...###...", "#.#####.#", ".#######.", "#########", ".#######.", "#.#####.#", "...###...", "....#...."},
        {"......###", ".....####", "....####.", "...###...", "..###....", ".###.....", "###......", "##.......", "#........"},
        {"...###...", "..#...#..", ".#..#..#.", "#..###..#", "#.#####.#", "#..###..#", ".#..#..#.", "..#...#..", "...###..."},
        {".#.#.#...", ".#.#.#...", ".#.#.#.#.", ".#######.", ".#######.", "########.", ".######..", "..#####..", "..#####.."},
        {"......##.", "....###..", "..####.#.", ".#####...", "#####.#..", "#####....", "#####.#..", ".###.....", "........."},
        {"....#....", "...###...", "..#####..", "#########", ".#######.", "..#####..", ".###.###.", ".##...##.", "#.......#"}};

    private static void slant(GuiGraphics g, int x, int y, int w, int h, int color) {
        for (int i = 0; i < h; i++) {
            int off = (h - 1 - i) / 5;
            g.fill(x + off, y + i, x + off + w, y + i + 1, color);
        }
    }

    private static final float[] kick = new float[6];
    private static final int[] lastCd = new int[6];
    private static float shown;
    private static int ticks;

    static void tick(Net.Sync s) {
        ticks++;
        for (int i = 0; i < 6; i++) kick[i] *= 0.75f;
        if (s == null) return;
        for (int i = 0; i < 5; i++) {
            if (s.cd()[i] > lastCd[i]) kick[i] = 1;
            lastCd[i] = s.cd()[i];
        }
        shown += (s.meter() - shown) * 0.25f;
    }

    static float chargeTicks(int form) {
        try { return (float) (Abilities.chargeSeconds(form) * 20); }
        catch (IllegalStateException e) { return form == Hero.ULTIMATE ? 30 : 70; }
    }

    private static double cfg(String key, double fallback) {
        try { return Cfg.get(key); } catch (IllegalStateException e) { return fallback; }
    }

    private static int mix(int a, int b, float f) {
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int x = a >>> shift & 255, y = b >>> shift & 255;
            out |= (int) (x + (y - x) * f) << shift;
        }
        return out;
    }

    private static void gradient(GuiGraphics g, int x, int y, int w, int h, int top, int bottom) {
        for (int i = 0; i < h; i++) {
            int off = (h - 1 - i) / 5;
            g.fill(x + off, y + i, x + off + w, y + i + 1, mix(top, bottom, (float) i / h));
        }
    }

    /** Raggi ai bordi dello schermo durante il volo supersonico. */
    private static void speedLines(GuiGraphics g, int w, int h, int color) {
        java.util.Random rnd = new java.util.Random(ticks * 31L);
        float reach = (float) Math.hypot(w, h) / 2;
        for (int i = 0; i < 34; i++) {
            g.pose().pushPose();
            g.pose().translate(w / 2f, h / 2f, 0);
            g.pose().mulPose(Axis.ZP.rotationDegrees(rnd.nextFloat() * 360));
            int from = (int) (reach * (0.55f + rnd.nextFloat() * 0.3f));
            g.fill(from, 0, from + 20 + rnd.nextInt((int) reach / 2 + 1), 1, color);
            g.pose().popPose();
        }
    }

    static void draw(GuiGraphics g, Font font, LocalPlayer p, Net.Sync s, int w, int h) {
        boolean dark = s.form() == Hero.ECLIPSE, ult = s.form() == Hero.ULTIMATE;
        int accent = dark ? 0xFFB070FF : 0xFFFFD030;
        int top = dark ? 0xFF4A1C80 : ult ? 0xFFFFB417 : 0xFF2C7FD6;
        int bottom = dark ? 0xFF150626 : ult ? 0xFF8A4200 : 0xFF0D2A5C;
        float pulse = 0.5f + 0.5f * (float) Math.sin(ticks * 0.3);
        int size = 22, gap = 4, total = 6 * (size + gap) - gap;
        int x = w - size - 10, y = (h - total) / 2;

        for (int i = 0; i < 3; i++) // frecce animate
            g.drawString(font, ">", x + i * 7, y - 12, mix(0xFF4A5068, accent, ((ticks / 4) % 3) == i ? 1 : 0.2f));

        float fill = dark ? p.getHealth() / p.getMaxHealth() : shown / 100f;
        fill = Math.max(0, Math.min(1, fill));
        int barX = x - 8, level = y + total - (int) (total * fill);
        g.fill(barX - 1, y - 1, barX + 5, y + total + 1, 0xFFC8D0E8);
        g.fill(barX, y, barX + 4, y + total, 0xFF0C0E16);
        for (int yy = level; yy < y + total; yy++) {
            float wave = 0.5f + 0.5f * (float) Math.sin((yy + ticks * 2) * 0.2);
            g.fill(barX, yy, barX + 4, yy + 1, mix(accent, 0xFFFFFFFF, wave * 0.7f));
        }
        if (ult) {
            int left = (int) (s.meter() / 100 * cfg("ultDurationSeconds", 160));
            g.drawCenteredString(font, String.format("%d:%02d", left / 60, left % 60), barX, y + total + 5, accent);
        } else g.drawCenteredString(font, (int) (fill * 100) + "%", barX, y + total + 5, accent);

        for (int i = 0; i < 6; i++) {
            int by = y + i * (size + gap);
            boolean ready = i < 5 ? s.cd()[i] == 0 : s.form() == Hero.NORMAL && s.meter() >= 100;
            boolean active = i == 0 && s.charge() >= 0 || i == 1 && s.beam() || i == 3 && s.grip() || i == 5 && ult;
            boolean locked = i == 5 && !ready && !ult;
            int sx = x - (int) (kick[i] * 7) - (active ? 3 : 0);
            if (active || i == 5 && ready)
                gradient(g, sx - 3, by - 3, size + 6, size + 6, mix(0x20FFFFFF, accent & 0x90FFFFFF, pulse), 0x10FFFFFF);
            gradient(g, sx - 1, by - 1, size + 2, size + 2, 0xFFF4F6FF, 0xFF8088A8);
            gradient(g, sx, by, size, size, locked ? 0xFF252A38 : top, locked ? 0xFF10131C : bottom);
            String[] icon = ICONS[i];
            for (int pass = 0; pass < 2; pass++)
                for (int r = 0; r < 9; r++)
                    for (int c = 0; c < 9; c++)
                        if (icon[r].charAt(c) == '#') {
                            int px = sx + 4 + c * 2 - r / 4 + (pass == 0 ? 1 : 0), py = by + 2 + r * 2 + (pass == 0 ? 1 : 0);
                            g.fill(px, py, px + 2, py + 2, pass == 0 ? 0x80000000 : locked ? 0xFF565D78 : 0xFFFFFFFF);
                        }
            if (i < 5 && s.cd()[i] > 0) {
                double max = cfg((dark ? "darkCooldown" : "cooldown") + "ZXCVB".charAt(i), 10) * 20;
                int cover = (int) Math.ceil(size * Math.min(1, s.cd()[i] / Math.max(1, max)));
                gradient(g, sx, by + size - cover, size, cover, 0xB0000000, 0xB0000000);
                g.drawCenteredString(font, String.valueOf((s.cd()[i] + 19) / 20), sx + size / 2 + 1, by + 7, 0xFFFFFF);
            }
            String key = ClientEvents.KEYS[i].getTranslatedKeyMessage().getString();
            if (active) key = Component.translatable(i == 0 || i == 3 && ult ? "hud.aureon.release"
                    : i == 3 ? "hud.aureon.throw" : "hud.aureon.active").getString() + "  " + key;
            int kw = font.width(key) + 9, kx = barX - kw - 8;
            gradient(g, kx, by + 5, kw, 13, 0xF0303A50, 0xF0141824);
            g.fill(kx, by + 18, kx + kw, by + 19, active ? accent : 0xFF8C93AC);
            g.drawString(font, key, kx + 6, by + 8, active ? accent : 0xFFFFFF);
            if (active) for (int k = 0; k < 3; k++) { // scie accanto alla mossa attiva
                int off = (ticks * 3 + k * 13) % 40;
                g.fill(kx - 20 - off, by + 6 + k * 5, kx - 6 - off, by + 7 + k * 5, mix(accent, 0x00FFFFFF, off / 40f));
            }
        }
        Component name = Component.translatable("hud.aureon.form" + s.form());
        g.drawString(font, name, w - font.width(name) - 10, y - 24, accent);

        if (s.charge() >= 0) {
            float c = Math.min(1, s.charge() / chargeTicks(s.form()));
            int cx = w / 2 - 60, cy = h / 2 + 16;
            g.fill(cx - 2, cy - 2, cx + 122, cy + 8, 0xD0000000);
            for (int i = 0; i < (int) (c * 120); i++)
                g.fill(cx + i, cy, cx + i + 1, cy + 6, mix(0xFFFF7A00, c >= 1 ? 0xFFFFFFFF : 0xFFFFF080, i / 120f));
            g.drawCenteredString(font, (int) (c * 100) + "%", w / 2, cy + 10, c >= 1 ? 0xFFFFFF : accent);
        }
        // barra della vita al posto dei cuori
        if (ClientEvents.hpY >= 0) {
            int hx = w / 2 - 91, hy = ClientEvents.hpY;
            float hp = Math.min(1, p.getHealth() / p.getMaxHealth());
            g.fill(hx - 1, hy - 1, hx + 82, hy + 10, 0xFFC8D0E8);
            g.fill(hx, hy, hx + 81, hy + 9, 0xFF14080C);
            g.fillGradient(hx, hy, hx + (int) (81 * hp), hy + 9, dark ? 0xFFA060F0 : 0xFFFF6060, dark ? 0xFF401470 : 0xFF901020);
            g.drawCenteredString(font, (int) Math.ceil(p.getHealth()) + " / " + (int) p.getMaxHealth(), hx + 41, hy + 1, 0xFFFFFF);
        }
        if (Anims.supersonic(p) && Minecraft.getInstance().options.getCameraType().isFirstPerson())
            speedLines(g, w, h, dark ? 0x60B080FF : 0x60FFF2C0);
    }
}
