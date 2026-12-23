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
                            float inner, float outer, int selected, int first) {
        var tiles = new ArrayList<Tile>();
        for (int i = 0; i < AbilityWheelSlots.SIZE; i++) {
            int index = first + i;
            tiles.add(new Tile(index < entries.size() ? entries.get(index) : null, -Math.PI/2 + i * AbilityWheelCursor.STEP,
                    (inner + outer)/2, (outer - inner)/2, AbilityWheelCursor.STEP - .04, index == selected, 1, index+1));
        }
        paint(g, font, tiles, true, 0);
    }

    public static void draw(GuiGraphics g, Font font, List<Entry> entries, AbilityWheelCursor cursor,
                            float radius, float opacity, long now) {
        var tiles = new ArrayList<Tile>(24);
        int count = cursor.visibleCount();
        int extra = Math.min(3, entries.size() - count);
        double travel = cursor.scrollTravel(now);
        // 末端从前景牌面下露出。背层只画牌面，不让同一方向出现两行重叠的文字。
        for (int d = -(extra / 2); d < count + (extra + 1) / 2; d++) {
            boolean behind = d < 0 || d >= count;
            int position = cursor.first() + d;
            int index = cursor.indexAt(position);
            if (behind && entries.get(index) == null) continue;
            double distance = Math.clamp(cursor.spiralDistance(position) - travel, -6, 6);
            double angle = -Math.PI / 2 + (position + travel) * AbilityWheelCursor.STEP;
            double r = 1 + .032 * distance;
            float fade = (float)Math.clamp((Math.abs(distance) - 1.5) / 3, 0, 1);
            float alpha = opacity * (behind ? .19f : index == cursor.selected() ? 1 : 1 - .57f * fade * fade);
            var tile = new Tile(entries.get(index), angle, radius * r, radius * (.272 + distance * .010),
                    AbilityWheelCursor.STEP - .022, !behind && index == cursor.selected(), alpha, behind ? -1 : index + 1);
            if (behind) tiles.add(0, tile);
            else tiles.add(tile);
        }
        float reveal = cursor.secondary() >= 0 ? 1 : cursor.reveal(now);
        for (int i = 0; reveal > 0 && i < cursor.count(); i++) {
            boolean active = i == cursor.secondary();
            tiles.add(new Tile(cursor.sibling(i), cursor.fanAngle(i), radius * (1.51 + .045 * reveal),
                    radius * .19 * reveal, cursor.pitch() - .023, active, opacity * reveal, 0));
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
            for (var tile : tiles) if (tile.number >= 0 && tile.alpha > .04f) icon(g, font, tile, edit);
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
            float size = (float)(space * (edit ? .49 : .54));
            g.pose().pushPose();
            g.pose().translate(0, edit ? -7 : -space * .145, 0);
            g.pose().scale(size / 32, size / 32, 1);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,tile.alpha);
            g.blit(tile.entry.ability().iconTexture(), -16, -16, 0, 0, 32, 32, 32, 32);
            RenderSystem.setShaderColor(1,1,1,1);
            g.pose().popPose();
        }
        if (tile.entry != null || edit || tile.number > 0) {
            var label = Component.translatable(tile.entry == null
                    ? "screen.qisplan2.possession.empty_slot" : tile.entry.ability().translationKey());
            float scale = edit ? .68f : (float)Math.clamp(space / 66, .41, .96);
            int maxWidth = edit ? 60 : (int)(space * .95 / scale);
            var lines = font.split(label, maxWidth);
            int rows = Math.min(2, lines.size());
            double yLabel = tile.entry == null ? 0 : edit ? 12 : space * .278;
            g.pose().translate(0, yLabel, 0);
            g.pose().scale(scale,scale,1);
            for (int i = 0; i < rows; i++)
                g.drawCenteredString(font, lines.get(i), 0, i * 10 - rows * 5,
                        tint(tile.lit ? 0xffffcf : 0xf0ebe1, tile.alpha * (tile.entry == null ? .6f : 1)));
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
                    strip(a,b,radius*AbilityWheelCursor.INNER,radius*AbilityWheelCursor.INNER+.42,0x42ffdfa0,0x42ffdfa0);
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
