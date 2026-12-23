package com.qidate.qisplan2.client.screen;

import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityCatalog;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityCatalog.Entry;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.List;

public final class AbilityWheelScreen extends Screen {
    private List<Entry> entries = List.of();
    private AbilityWheelCursor cursor;
    private long opened;
    private boolean finished, hasDirectoryActions, empty;
    private float radius;
    public boolean hasDirectoryActions() { return hasDirectoryActions; }

    public AbilityWheelScreen() { super(label("title")); }
    private static Component label(String key) { return Component.translatable("hud.qisplan2.ability_wheel." + key); }

    @Override protected void init() {
        var catalog = minecraft.player == null ? List.<Entry>of()
                : GhostAbilityCatalog.wheel(new PlayerGhostModuleHost(minecraft.player));
        entries = AbilityWheelPreferences.current(catalog).spiral(catalog);
        cursor = new AbilityWheelCursor(entries, catalog);
        empty = entries.stream().allMatch(java.util.Objects::isNull);
        hasDirectoryActions = entries.stream().filter(java.util.Objects::nonNull)
                .map(e -> GhostModuleRegistry.get(e.moduleId())).anyMatch(m -> m != null && m.directory() != null);
        radius = Math.min(135, Math.min(width, height - 28) / 3.56f);
        opened = System.nanoTime();
        var window = minecraft.getWindow();
        GLFW.glfwSetCursorPos(window.getWindow(), window.getScreenWidth() / 2.0, window.getScreenHeight() / 2.0);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}

    @Override public void mouseMoved(double x, double y) {
        cursor.move((x - width / 2.0) / radius, (y - height / 2.0) / radius, System.nanoTime());
    }

    private void sample() {
        var window = minecraft.getWindow();
        mouseMoved(minecraft.mouseHandler.xpos() * width / window.getScreenWidth(),
                minecraft.mouseHandler.ypos() * height / window.getScreenHeight());
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        mouseMoved(x,y);
        cursor.scroll((int)-Math.signum(dy), System.nanoTime());
        return true;
    }

    public void confirm() {
        if (finished) return;
        sample();
        var target = cursor.target();
        cancel();
        if (target != null && minecraft.player != null && minecraft.player.isAlive() && minecraft.isWindowActive())
            GhostAbilityInputScreen.invoke(target);
    }
    public void cancel() { if (!finished) { finished = true; minecraft.setScreen(null); } }
    @Override public void onClose() { cancel(); }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0) confirm();
        if (button == 1) cancel();
        return true;
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        sample();
        long now = System.nanoTime();
        float eased = 1 - (float)Math.pow(1 - Math.min(1, (now-opened)/145_000_000f), 3);
        int cx = width/2;
        g.fill(0,0,width,height,0x49040810);
        g.pose().pushPose();
        g.pose().translate(width/2f, height/2f, 0);
        AbilityWheelRenderer.draw(g, font, entries, cursor, radius * (.92f + .08f*eased), eased, now);
        var target = cursor.target();
        float scale = Math.min(1.25f, radius / 89);
        g.pose().scale(scale,scale,1);
        if (target != null) {
            var module = GhostModuleRegistry.get(target.moduleId());
            String counter = cursor.secondary() >= 0 ? (cursor.offset()+cursor.secondary()+1)+" / "+cursor.total()
                    : (cursor.selected()+1)+" / "+entries.size();
            g.drawCenteredString(font, counter, 0, -33, 0xffe8d4a0);
            g.fill(-24,-21,24,-20,0x9bead69f);
            var lines = font.split(Component.translatable(target.ability().translationKey()), 104);
            for (int i=0; i<Math.min(3,lines.size()); i++)
                g.drawCenteredString(font, lines.get(i), 0, -5 * Math.min(3,lines.size()) + 11*i, 0xfffff8e6);
            if (module != null) g.drawCenteredString(font, module.displayName(), 0, 21, 0xffe2c890);
        } else {
            g.drawCenteredString(font, label(empty ? "empty" : "cancel"), 0,-4,0xfff2e6cc);
        }
        g.pose().popPose();
        var hint = label(cursor.total() > cursor.count() ? "more" : "hint");
        float hintScale = Math.min(1, (width - 12f) / Math.max(1, font.width(hint)));
        g.pose().pushPose();
        g.pose().translate(cx, height-12, 0);
        g.pose().scale(hintScale,hintScale,1);
        g.drawCenteredString(font, hint, 0, 0, 0xffe1daca);
        g.pose().popPose();
    }
}
