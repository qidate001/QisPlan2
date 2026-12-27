package com.qidate.qisplan2.client.hud;

import com.mojang.blaze3d.platform.InputConstants;
import com.qidate.qisplan2.client.key.ModKeyMappings;
import com.qidate.qisplan2.network.GhostDebugNetwork.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import com.qidate.qisplan2.QisPlan2;
import java.util.regex.Pattern;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import java.util.ArrayList;
import java.util.List;

/** 两侧独立换行，中央保留瞄准区。仅收到快照或布局变化时重排。 */
public final class GhostDebugHud {
    private static final int STEP = 11;
    private static final int MARGIN = 5;
    private static final List<Row> LEFT = new ArrayList<>(), RIGHT = new ArrayList<>();
    private static boolean enabled;
    // 只检查 F4 收到的参数。异常瞬间记录字段名与数值，不记录玩家文本或完整 NBT。
    private static final Pattern LARGE_NEGATIVE = Pattern.compile("(?<![0-9])-\\d{10,}");
    private static boolean reportedNegative;
    private static int session, wait, stale, page, pages = 1, lastWidth, lastHeight;
    private static Report current, laidOut;
    private static Object connection;
    private static Component header;
    private record Row(Tone tone, FormattedCharSequence text, int width) {}
    private GhostDebugHud() {}

    private static void reset() {
        current = laidOut = null;
        reportedNegative = false;
        header = null;
        page = wait = stale = 0;
        pages = 1;
        session++;
        LEFT.clear();
        RIGHT.clear();
    }

    public static void tick(Minecraft mc) {
        var key = ModKeyMappings.DEBUG_HUD;
        boolean pressed = false;
        while (key.consumeClick()) pressed = true;
        if (connection != mc.getConnection()) {
            connection = mc.getConnection();
            enabled = false;
            reset();
        }
        if (mc.player == null || mc.level == null || connection == null) return;
        if (pressed && mc.screen == null && mc.isWindowActive() && !Screen.hasAltDown()
                && !InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_F3)) {
            if (enabled && Screen.hasShiftDown()) {
                page = (page + 1) % pages;
                laidOut = null;
            } else {
                enabled = !enabled;
                reset();
            }
        }
        if (!enabled || mc.options.hideGui || mc.screen != null || mc.isPaused()) return;
        if (current != null && !current.dimension().equals(mc.level.dimension().location())) reset();
        if (++stale == 40) { current = laidOut = null; }
        if (wait-- <= 0) {
            PacketDistributor.sendToServer(new Request(session));
            wait = 9;
        }
    }

    public static void receive(Report report) {
        var mc = Minecraft.getInstance();
        if (!enabled || report.session() != session || mc.level == null
                || !report.dimension().equals(mc.level.dimension().location())) return;
        current = report;
        stale = 0;
        if (!reportedNegative) checkNumbers(report);
    }

    private static void checkNumbers(Report report) {
        for (var line : report.lines()) {
            if (!(line.text().getContents() instanceof TranslatableContents values)) continue;
            var args = values.getArgs();
            for (int i = 0; i < args.length; i++) {
                if (!(args[i] instanceof String || args[i] instanceof Number)) continue;
                String value = args[i].toString();
                if (value.length() < 11 || value.indexOf('-') < 0) continue;
                var match = LARGE_NEGATIVE.matcher(value);
                if (!match.find()) continue;
                QisPlan2.LOGGER.warn("[QisF4] tick={} key={} arg={} value={}", report.tick(), values.getKey(), i, match.group());
                reportedNegative = true;
                return;
            }
        }
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("hud.qisplan2.debug." + key, args);
    }

    public static void render(RenderGuiEvent.Post event) {
        if (!enabled) return;
        var mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.player == null || mc.level == null) return;
        var gui = event.getGuiGraphics();
        if (current == null || !current.dimension().equals(mc.level.dimension().location())) {
            gui.drawString(mc.font, label("waiting"), 6, 6, 0xffb9e8e6);
            return;
        }
        int w = gui.guiWidth(), h = gui.guiHeight();
        float scale = Math.min(1f, Math.min(w / 500f, h / 255f));
        if (scale <= 0) return;
        int width = (int)(w / scale);
        int rows = Math.max(1, ((int)((h - 43) / scale) - 23) / STEP);
        if (current != laidOut || lastWidth != w || lastHeight != h) {
            LEFT.clear();
            RIGHT.clear();
            int wrap = Math.min(320, width / 2 - 32);
            for (var line : current.lines()) {
                var column = line.right() ? RIGHT : LEFT;
                for (var part : mc.font.split(line.text(), wrap))
                    column.add(new Row(line.tone(), part, mc.font.width(part)));
            }
            pages = Math.max(1, Math.ceilDiv(Math.max(LEFT.size(), RIGHT.size()), rows));
            page = Math.min(page, pages - 1);
            header = label("header", current.tick(), page + 1, pages, ModKeyMappings.DEBUG_HUD.getTranslatedKeyMessage());
            lastWidth = w;
            lastHeight = h;
            laidOut = current;
        }
        gui.pose().pushPose();
        gui.pose().scale(scale, scale, 1);
        gui.fill(MARGIN, 4, Math.min(width - MARGIN, mc.font.width(header) + 16), 17, 0xdd102329);
        gui.drawString(mc.font, mc.font.substrByWidth(header, width - 20).getString(), 10, 7, 0xffc1f4ee, false);
        draw(gui, mc, LEFT, false, width, rows);
        draw(gui, mc, RIGHT, true, width, rows);
        gui.pose().popPose();
    }

    private static void draw(GuiGraphics gui, Minecraft mc, List<Row> lines, boolean right, int width, int rows) {
        // 短列停在最后一页，翻阅长列时仍能对照。
        int start = Math.min(page, Math.max(0, (lines.size() - 1) / rows)) * rows;
        for (int index = start; index < Math.min(start + rows, lines.size()); index++) {
            var row = lines.get(index);
            int y = 20 + (index - start) * STEP;
            int x = right ? width - MARGIN - row.width() - 10 : MARGIN;
            int end = x + row.width() + 10;
            boolean title = row.tone() == Tone.HEADER;
            int color = switch (row.tone()) {
                case HEADER -> 0xffc0faf3;
                case ALERT -> 0xffffb090;
                case VALUE -> 0xfff1f5f7;
                case DETAIL -> 0xffbdd0d9;
            };
            gui.fill(x, y, end, y + STEP, title ? 0xdd16393e : 0xb50a1017);
            if (title) gui.fill(right ? end - 2 : x, y, right ? end : x + 2, y + STEP, 0xff66dacc);
            gui.drawString(mc.font, row.text(), x + 5, y + 2, color, false);
        }
    }
}
