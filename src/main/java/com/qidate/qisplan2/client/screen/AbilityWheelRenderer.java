package com.qidate.qisplan2.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityCatalog.Entry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import java.util.List;
import java.util.ArrayList;

/** 预览和实战共用的弧形牌面。所有底色、描边和刻度共用一次提交。 */
public final class AbilityWheelRenderer {
    private AbilityWheelRenderer() {}
    private record Tile(Entry entry, double angle, double radius, double half, double span,
                        boolean lit, float alpha, int number) {}

    public static void draw(GuiGraphics g, Font font, List<Entry> entries,
                            float inner, float outer, int selected, float opacity) {
        var tiles = new ArrayList<Tile>();
        for (int i = 0; i < entries.size(); i++)
            tiles.add(new Tile(entries.get(i), -Math.PI/2 + i * AbilityWheelCursor.STEP,
                    (inner + outer)/2, (outer - inner)/2, AbilityWheelCursor.STEP - .04, i == selected, opacity, i+1));
        paint(g, font, tiles, true, 0);
    }

    public static void draw(GuiGraphics g, Font font, List<Entry> entries, AbilityWheelCursor cursor,
                            float radius, float opacity, long now) {
        var tiles = new ArrayList<Tile>(24);
        boolean spiral = entries.size() > AbilityWheelSlots.SIZE && cursor.selected() >= 0;
        int last = spiral ? 6 : entries.size() - 1;
        for (int d = spiral ? -6 : 0; d <= last; d++) {
            int index = spiral ? cursor.slot(d) : d;
            double angle = (spiral ? cursor.angle() : -Math.PI/2) + d * AbilityWheelCursor.STEP;
            double distance = spiral ? d - cursor.phase() : 0;
            double fade = Math.clamp(6.25 - Math.abs(distance), 0, 1);
            if (fade == 0) continue;
            boolean active = spiral ? d == 0 : index == cursor.selected();
            // 在焦点附近压平螺距，鼠标越过槽边界时两侧的卡片平滑衔接。
            double shift = Math.copySign(Math.max(0, Math.abs(distance) - .5), distance);
            double r = 1 + shift * .059;
            float alpha = (float)(opacity * fade * (1 - Math.abs(shift) * .10));
            tiles.add(new Tile(entries.get(index), angle, radius * r, radius * (active ? .265 : .229 * r),
                    AbilityWheelCursor.STEP - .038, active, alpha, index + 1));
        }
        float reveal = cursor.secondary() >= 0 ? 1 : cursor.reveal(now);
        for (int i = 0; i < cursor.count(); i++) {
            boolean active = i == cursor.secondary();
            tiles.add(new Tile(cursor.sibling(i), cursor.fanAngle(i), radius * (1.48 + .045 * reveal),
                    radius * (active ? .215 : .19) * reveal, cursor.pitch() - .023, active, opacity * reveal, 0));
        }
        paint(g, font, tiles, false, radius);
    }

    private static void paint(GuiGraphics g, Font font, List<Tile> tiles, boolean edit, float radius) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            var mesh = new Mesh(buffer, g.pose().last().pose());
            if (!edit) mesh.dial(radius);
            for (var tile : tiles) if (tile.alpha > .04f) mesh.card(tile);
            var data = buffer.build();
            if (data != null) BufferUploader.drawWithShader(data);
            for (var tile : tiles) if (tile.alpha > .04f) icon(g, font, tile, edit);
            g.flush();
        } finally {
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }

    private static void icon(GuiGraphics g, Font font, Tile tile, boolean edit) {
        double x = Math.cos(tile.angle) * tile.radius, y = Math.sin(tile.angle) * tile.radius;
        double space = Math.min(tile.half * 2, tile.radius * tile.span);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        if (tile.entry != null) {
            float size = (float)(space * (edit ? .49 : tile.number == 0 ? .71 : .60));
            g.pose().pushPose();
            g.pose().translate(0, edit ? -7 : tile.number == 0 ? 0 : -space * .09, 0);
            g.pose().scale(size / 32, size / 32, 1);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,tile.alpha);
            g.blit(tile.entry.ability().iconTexture(), -16, -16, 0, 0, 32, 32, 32, 32);
            RenderSystem.setShaderColor(1,1,1,1);
            g.pose().popPose();
        }
        if (edit) {
            g.pose().scale(.68f,.68f,1);
            var lines = font.split(Component.translatable(tile.entry == null
                    ? "screen.qisplan2.possession.empty_slot" : tile.entry.ability().translationKey()), 60);
            for (int i = 0; i < Math.min(2, lines.size()); i++)
                g.drawCenteredString(font, lines.get(i), 0, (tile.entry == null ? -4 : 9) + i*10, 0xffeee5cb);
        } else if (tile.number > 0) {
            float scale = (float)Math.clamp(space / 48, .48, .84);
            g.pose().translate(0, tile.entry == null ? 0 : space * .302, 0);
            g.pose().scale(scale, scale, 1);
            g.drawCenteredString(font, Integer.toString(tile.number), 0, -4,
                    tint(tile.lit ? 0xfff1c3 : 0xd5d2ca, tile.alpha * (tile.entry == null ? .5f : 1)));
        }
        g.pose().popPose();
    }

    private static int tint(int rgb, float alpha) { return rgb | ((int)(alpha * 255) << 24); }

    private record Mesh(BufferBuilder out, Matrix4f pose) {
        void point(double a, double r, int color) {
            out.addVertex(pose, (float)(Math.cos(a)*r), (float)(Math.sin(a)*r), 0).setColor(color);
        }
        void strip(double a, double b, double r, double s, int inner, int outer) {
            point(a,r,inner); point(a,s,outer); point(b,s,outer); point(b,r,inner);
        }
        // 中心压暗后渐隐，保留世界画面。细金刻度对齐每一条槽位分界。
        void dial(float radius) {
            for (int i = 0; i < 100; i++) {
                double a = i * Math.PI / 50, b = (i+1) * Math.PI / 50;
                strip(a,b,0,radius*.63,0xb609090e,0x0009090e);
                if (i%10 != 4 && i%10 != 5)
                    strip(a,b,radius*.58,radius*.58+.42,0x42ffdfa0,0x42ffdfa0);
                double tick = (i%10 == 5 ? .535 : .575);
                strip(a-.004,a+.004,radius*tick,radius*.598,0x65efd196,0xcafde7ac);
            }
        }
        void card(Tile t) {
            double r = t.radius, h = t.half, a = t.angle;
            float opacity = t.alpha * (t.entry == null ? .54f : 1);
            int edge = tint(t.lit ? 0xffedb3 : 0xa79c87, opacity * (t.lit ? .98f : .38f));
            int rim = tint(t.lit ? 0xeac783 : 0x282837, opacity * .9f);
            int core = tint(t.lit ? 0x453523 : 0x090910, opacity * .85f);
            // 外缘倒圆角，内缘收束。按径向分带渐变，图标保持正立。
            for (int i = 0; i < 16; i++) {
                double x = i / 8.0 - 1, y = (i+1) / 8.0 - 1;
                double l = a + t.span * x / 2, u = a + t.span * y / 2;
                double hx = h * (1 - .17 * Math.pow(x, 12)), hy = h * (1 - .17 * Math.pow(y, 12));
                double line = Math.min(h*.08, t.lit ? 1.1 : .55);
                for (int sign = -1; sign <= 1; sign += 2) {
                    point(l,r,core); point(l,r+sign*hx,rim); point(u,r+sign*hy,rim); point(u,r,core);
                    point(l,r+sign*hx,edge); point(l,r+sign*(hx-line),edge);
                    point(u,r+sign*(hy-line),edge); point(u,r+sign*hy,edge);
                }
                if (t.lit) strip(l,u,r-h-2.5,r-h-1.8,edge,edge);
            }
            for (int sign = -1; sign <= 1; sign += 2) {
                double side = a + sign*t.span*.5;
                strip(side,side-sign*.008,r-h*.83,r+h*.83,edge,edge);
            }
            if (t.lit && t.number > 0) {
                double tip = r - h - 4;
                double len = Math.min(9, r*.09);
                point(a,tip,edge); point(a-.053,tip-len*.5,edge);
                point(a,tip-len,edge); point(a+.053,tip-len*.5,edge);
                int glint = tint(0xfff6d6,opacity);
                point(a,tip-1,glint); point(a-.024,tip-len*.5,glint);
                point(a,tip-len+1,glint); point(a+.024,tip-len*.5,glint);
            }
        }
    }
}
