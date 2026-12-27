package com.qidate.qisplan2.client.screen.PossessionScreen;

import com.qidate.qisplan2.client.screen.AbilityWheelLayout;
import com.qidate.qisplan2.client.screen.AbilityWheelRenderer;
import com.qidate.qisplan2.client.screen.AbilityWheelPreferences;
import com.qidate.qisplan2.client.screen.AbilityWheelSlots;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityCatalog;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;

/** 总面板：左侧按完整厉鬼分组，右侧逐圈编辑完整布局。 */
public final class PossessionAbilityRenderer {
    private static final int LEFT = 12, TOP = 48, WIDTH = 274, HEIGHT = 224;
    private static final int CX = 442, CY = 159;
    private static final float OUTER = 111, INNER = 47;
    private final PossessionScrollbar scrollbar = new PossessionScrollbar(289, TOP, HEIGHT);
    private AbilityWheelSlots layout = AbilityWheelPreferences.current();
    private List<GhostAbilityCatalog.Entry> available = List.of();
    private final List<Chip> chips = new ArrayList<>();
    private AbilityWheelSlots.Key dragged;
    private int sourceSlot = -1;
    private int contentHeight;
    private int page;
    private String message = "screen.qisplan2.possession.layout_hint";

    /** 技能卡的命中框使用面板局部坐标，与缩放无关。 */
    private record Chip(int x, int y, GhostAbilityCatalog.Entry entry) {}

    /** 获取翻译组件，避免把显示名称保存到配置中。 */
    private static Component text(String key) { return Component.translatable("screen.qisplan2.possession." + key); }

    /** 更新实时能力目录；已移除的能力只能显示空槽，不能发出释放请求。 */
    private void refresh() {
        var player = Minecraft.getInstance().player;
        available = player == null ? List.of() : GhostAbilityCatalog.all(new PlayerGhostModuleHost(player));
        layout.include(available);
    }

    /** 绘制列表、共用轮盘预览和浮动拖拽卡片。 */
    public void render(GuiGraphics g, int panelX, int panelY, float scale, double mx, double my) {
        refresh();
        var mc = Minecraft.getInstance();
        var font = mc.font;
        PanelStyle.pane(g,8,30,290,249);
        PanelStyle.glow(g,CX,CY,143,130,0x1de8c474);
        PanelStyle.stroke(g,12,282,588,282,.6,0x74dbbc76,0x22dbbc76);
        g.drawString(font, text("abilities"), 14, 34, PanelStyle.GOLD);
        var title = text("preview").copy().append("  " + (page + 1) + " / " + layout.pages());
        g.drawCenteredString(font, title, CX, 34, PanelStyle.GOLD);
        pageButton(g, 313, "<", page > 0, mx, my);
        pageButton(g, 545, ">", page + 1 < layout.pages(), mx, my);
        var assignedKeys = new java.util.HashSet<>(layout.snapshot());
        chips.clear();
        g.enableScissor((int)(panelX + LEFT * scale), (int)(panelY + TOP * scale),
                (int)(panelX + (LEFT + WIDTH) * scale), (int)(panelY + (TOP + HEIGHT) * scale));
        int offset = 0;
        if (mc.player != null) for (var instance : new PlayerGhostModuleHost(mc.player).getModules()) {
            var module = GhostModuleRegistry.get(instance.id());
            if (module == null) continue;
            var abilities = available.stream().filter(e -> e.moduleId().equals(instance.id())).toList();
            int y = TOP + offset - (int)scrollbar.getScroll();
            int accent=PanelStyle.accent(instance.id());
            PanelStyle.stroke(g,LEFT+1,y+22,LEFT+WIDTH-6,y+22,.8,accent,PanelStyle.tint(accent,0));
            PanelStyle.glow(g,LEFT+12,y+11,22,13,PanelStyle.tint(accent,61));
            PanelStyle.icon(g,module,LEFT+3,y+2,18);
            g.drawString(font, font.substrByWidth(module.displayName(), WIDTH - 32).getString(), LEFT + 27, y + 7, PanelStyle.LIGHT);
            offset += 25;
            if (abilities.isEmpty()) {
                g.drawString(font, text("no_abilities"), LEFT + 27, TOP + offset - (int)scrollbar.getScroll(), PanelStyle.MUTED);
                offset += 18;
            }
            for (int i = 0; i < abilities.size(); i++) {
                int x = LEFT + (i % 2) * 136;
                int chipY = TOP + offset + (i / 2) * 35 - (int)scrollbar.getScroll();
                var entry = abilities.get(i);
                boolean assigned = assignedKeys.contains(AbilityWheelSlots.Key.of(entry));
                boolean hover = inside(mx, my, x, chipY, 131, 31) && inside(mx, my, LEFT, TOP, WIDTH, HEIGHT);
                if (chipY+31<TOP || chipY>TOP+HEIGHT) continue;
                PanelStyle.button(g,x,chipY,131,31,assigned,hover);
                PanelStyle.stroke(g,x+1,chipY+3,x+1,chipY+28,1.6,accent,PanelStyle.tint(accent,70));
                if (hover) PanelStyle.glow(g,x+17,chipY+15,22,15,PanelStyle.tint(accent,92));
                g.flush();
                g.blit(entry.ability().iconTexture(), x + 5, chipY + 6, 0, 0, 18, 18, 18, 18);
                var lines = font.split(Component.translatable(entry.ability().translationKey()), 101);
                for (int line = 0; line < Math.min(2, lines.size()); line++)
                    g.drawString(font, lines.get(line), x + 27, chipY + 5 + line * 10, hover?PanelStyle.LIGHT:PanelStyle.TEXT);
                chips.add(new Chip(x, chipY, entry));
            }
            offset += ((abilities.size() + 1) / 2) * 35 + 8;
        }
        if (offset == 0) g.drawString(font, text("no_ghosts"), LEFT + 5, TOP + 10, PanelStyle.MUTED);
        contentHeight = offset;
        g.disableScissor();
        scrollbar.setScroll(scrollbar.getScroll(), contentHeight);
        scrollbar.render(g, contentHeight);
        int selected = slot(mx, my);
        var resolved = layout.resolve(available);
        g.pose().pushPose();
        g.pose().translate(CX, CY, 0);
        AbilityWheelRenderer.draw(g, font, resolved, INNER, OUTER, selected, page * AbilityWheelSlots.SIZE);
        Component center = text(dragged != null ? (sourceSlot >= 0 ? "drop_remove" : "drag_to_slot") : "drag_to_slot");
        if (dragged == null && selected >= 0 && selected < resolved.size() && resolved.get(selected) != null)
            center = Component.translatable(resolved.get(selected).ability().translationKey());
        var lines = font.split(center, 79);
        for (int i = 0; i < Math.min(4, lines.size()); i++)
            g.drawCenteredString(font, lines.get(i), 0, -lines.size() * 5 + i * 10, PanelStyle.GOLD);
        g.pose().popPose();
        button(g, 12, "reset",mx,my);
        button(g, 112, "save",mx,my);
        var hints = font.split(Component.translatable(message), 380);
        for (int i = 0; i < Math.min(2, hints.size()); i++) g.drawString(font, hints.get(i), 210, 289 + i * 10, PanelStyle.MUTED);
        if (dragged != null) {
            var key = dragged;
            var entry = available.stream().filter(e -> AbilityWheelSlots.Key.of(e).equals(key)).findFirst().orElse(null);
            if (entry != null) {
                g.pose().pushPose(); g.pose().translate(0, 0, 300);
                PanelStyle.card(g,(int)mx+7,(int)my+5,144,27,PanelStyle.accent(entry.moduleId()),true);
                g.flush();
                g.blit(entry.ability().iconTexture(), (int)mx + 11, (int)my + 9, 0, 0, 18, 18, 18, 18);
                g.drawString(font, font.substrByWidth(Component.translatable(entry.ability().translationKey()), 113).getString(),
                        (int)mx + 33, (int)my + 14, PanelStyle.LIGHT);
                g.pose().popPose();
            }
        }
    }
    /** 底部小按钮使用与现有面板一致的矩形样式。 */
    private void button(GuiGraphics g, int x, String key,double mx,double my) {
        PanelStyle.button(g,x,288,92,21,key.equals("save"),inside(mx,my,x,288,92,21));
        g.drawCenteredString(Minecraft.getInstance().font, text(key), x + 46, 295, PanelStyle.LIGHT);
    }
    /** 鼠标与缩放后的面板统一使用局部坐标命中。 */
    private static boolean inside(double x, double y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }
    private static void pageButton(GuiGraphics g, int x, String arrow, boolean enabled, double mx, double my) {
        boolean hover = enabled && inside(mx, my, x, 30, 26, 16);
        PanelStyle.button(g,x,30,26,16,false,hover);
        g.drawCenteredString(Minecraft.getInstance().font, arrow, x + 13, 34, enabled ? PanelStyle.LIGHT : 0xff766e67);
    }

    /** 拖动源和放置目标都使用绝对槽号，翻圈不会改变已抓取的槽。 */
    private int slot(double x, double y) {
        int local = AbilityWheelLayout.index(x - CX, y - CY, INNER, OUTER, AbilityWheelSlots.SIZE);
        return local < 0 ? -1 : page * AbilityWheelSlots.SIZE + local;
    }
    /** 选择拖动源；右键直接清空，左键在松开时才提交变更。 */
    public boolean mouseClicked(double x, double y, int button) {
        refresh();
        int index = slot(x, y);
        if (button == 1 && index >= 0) { layout.clear(index); save(); return true; }
        if (button != 0) return false;
        if (inside(x, y, 313, 30, 26, 16)) { page = Math.max(0, page - 1); return true; }
        if (inside(x, y, 545, 30, 26, 16)) { page = Math.min(layout.pages() - 1, page + 1); return true; }
        if (inside(x, y, 12, 288, 92, 21)) {
            page = 0;
            layout = new AbilityWheelSlots(available.stream().map(AbilityWheelSlots.Key::of).toList());
            save(); return true;
        }
        if (inside(x, y, 112, 288, 92, 21)) { save(); return true; }
        if (scrollbar.mouseClicked(x, y, contentHeight)) return true;
        if (index >= 0) {
            dragged = layout.get(index); sourceSlot = index; return true;
        }
        if (inside(x, y, LEFT, TOP, WIDTH, HEIGHT)) for (var chip : chips) {
            if (inside(x, y, chip.x(), chip.y(), 131, 31)) {
                dragged = AbilityWheelSlots.Key.of(chip.entry()); sourceSlot = -1; return true;
            }
        }
        return false;
    }
    /** 拖拽滚动条或保留技能拖动状态，绘制时使用当前鼠标位置。 */
    public boolean mouseDragged(double x, double y) { return scrollbar.mouseDragged(x, y, contentHeight) || dragged != null; }
    /** 有效扇区放置或交换；拖到中心移除原槽，其余位置取消。 */
    public boolean mouseReleased(double x, double y) {
        boolean scrolled = scrollbar.mouseReleased();
        if (dragged == null) return scrolled;
        refresh();
        int index = slot(x, y);
        var key = dragged;
        if (index >= 0 && available.stream().anyMatch(e -> AbilityWheelSlots.Key.of(e).equals(key))) {
            layout.assign(index, dragged); save();
        } else if (sourceSlot >= 0 && Math.hypot(x - CX, y - CY) < INNER) {
            layout.clear(sourceSlot); save();
        }
        cancelDrag(); return true;
    }
    /** 左侧滚动列表，右侧支持拖拽中跨圈交换。 */
    public boolean mouseScrolled(double x, double y, double amount) {
        if (inside(x, y, 302, 30, 280, 249) && amount != 0) {
            page = Math.clamp(page - (int)Math.signum(amount), 0, layout.pages() - 1);
            return true;
        }
        return inside(x, y, LEFT, TOP, WIDTH + 10, HEIGHT) && scrollbar.scroll(amount, contentHeight);
    }
    /** 切页或关闭时丢弃未完成的拖动，不误改配置。 */
    public void cancelDrag() { dragged = null; sourceSlot = -1; scrollbar.mouseReleased(); }
    /** 每次完成编辑即保存，并显示实际保存结果。 */
    private void save() { message = AbilityWheelPreferences.save(layout)
            ? "screen.qisplan2.possession.saved" : "screen.qisplan2.possession.save_failed"; }
}
