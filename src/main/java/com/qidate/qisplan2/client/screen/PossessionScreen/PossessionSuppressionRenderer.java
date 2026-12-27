package com.qidate.qisplan2.client.screen.PossessionScreen;

import com.mojang.math.Axis;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan.Link;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan.Point;
import com.qidate.qisplan2.ghost.possession.manager.GhostSuppressionAllocationHandler;
import com.qidate.qisplan2.ghost.possession.suppression.GhostSuppressionSystem;
import com.qidate.qisplan2.network.possession.GhostPossessionNetwork;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.math.BigDecimal;
import java.util.*;

import static java.lang.Math.*;

/** 所有几何数据都在画布坐标系中，缩放和窗口大小不参与压制判定。 */
final class PossessionSuppressionRenderer {
    private static final int LEFT=5, TOP=56, RIGHT=443, BOTTOM=296, W=50, H=22;
    private static final int INK=0xffe6f1f2, DIM=0xff91acb9, JADE=0xff6adac7,
            GOLD=0xffffca79, RED=0xffff8c82, PANEL=0xff19232e;
    private final Minecraft mc = Minecraft.getInstance();
    private final Font font = mc.font;
    private final EditBox amount = field(145, "power"), radius = field(213, "radius");
    private BalancePlan saved, plan = BalancePlan.EMPTY, submitted, beforeDrag, routed, evaluated;
    private long submittedAt;
    private Map<ResourceLocation,Double> strengths = Map.of();
    private BalancePlan.Result result;
    private ResourceLocation selected, pending;
    private int active = -1;
    private boolean circles, percent, infinite, invalid;
    private double zoom=1, panX, panY, mx, my;
    private enum Drag { NONE, CARD, PAN, CENTER, RADIUS, BUDGET }
    private Drag drag = Drag.NONE;
    private double startX, startY;
    private Object lastHit;
    private long lastTime;
    private final Map<Integer, Point> badges = new LinkedHashMap<>();

    private EditBox field(int y, String key) {
        var box = new EditBox(font,457,y,key.equals("power")?76:126,18,Component.translatable("balance.qisplan2."+key));
        box.setMaxLength(16);
        box.setFilter(v -> v.matches("[0-9]*[.]?[0-9]*"));
        return box;
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("balance.qisplan2."+key,args).getString();
    }

    private static String num(double n) {
        if (n > 999999 || n > 0 && n < .01) return String.format(Locale.ROOT,"%.3g",n);
        return BigDecimal.valueOf(n).setScale(2,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String name(ResourceLocation id) {
        var module = GhostModuleRegistry.get(id);
        return module == null ? id.getPath() : module.displayName().getString();
    }

    private void sync() {
        var server = GhostSuppressionAllocationHandler.get(mc.player);
        var values = GhostSuppressionSystem.strengths(mc.player);
        boolean changed = !values.keySet().equals(plan.cards().keySet());
        // 连续编辑时，较早一次提交的回包不能撤销后续编辑或打断当前输入。
        if (changed || server.equals(submitted) || Util.getMillis()-submittedAt>5000) submitted=null;
        if (saved == null || changed || (submitted==null && server != saved && drag == Drag.NONE)) {
            saved = server;
            var next = server.layout(values.keySet());
            if (!next.equals(plan)) {
                cancelDrag();
                plan = next;
                select(-1);
                selected = null;
            }
            if (changed) fit();
        }
        if (evaluated!=plan || !strengths.equals(values)) {
            strengths = values;
            result = plan.evaluate(strengths);
            evaluated = plan;
        }
    }

    private void save() {
        submitted=plan;
        submittedAt=Util.getMillis();
        GhostPossessionNetwork.sendSuppressionAllocation(plan);
    }

    private void fit() {
        if (plan.cards().isEmpty()) return;
        int x0=Integer.MAX_VALUE, y0=x0, x1=Integer.MIN_VALUE, y1=x1;
        for (Point p : plan.cards().values()) {
            x0=min(x0,p.x()-W-14); x1=max(x1,p.x()+W+14);
            y0=min(y0,p.y()-H-14); y1=max(y1,p.y()+H+14);
        }
        for (Link l : plan.links()) {
            if (!l.area() || l.radius()==0 || l.radius()>800) continue;
            int r=l.radius()+12;
            x0=min(x0,l.center().x()-r); x1=max(x1,l.center().x()+r);
            y0=min(y0,l.center().y()-r); y1=max(y1,l.center().y()+r);
        }
        zoom = clamp(min(438d/(x1-x0),240d/(y1-y0)),.12,1);
        panX=219-(x0+x1)*zoom/2; panY=120-(y0+y1)*zoom/2;
    }

    private static boolean canvas(double x,double y) {
        return x>=LEFT && x<RIGHT && y>=TOP && y<BOTTOM;
    }
    private double worldX(double x) { return (x-LEFT-panX)/zoom; }
    private double worldY(double y) { return (y-TOP-panY)/zoom; }
    private static int coord(double x) { return (int)round(clamp(x,-BalancePlan.LIMIT,BalancePlan.LIMIT)); }
    private static boolean near(Point p,double x,double y,int w,int h) {
        return abs(p.x()-x)<=w && abs(p.y()-y)<=h;
    }
    private ResourceLocation card(double x,double y) {
        ResourceLocation hit=null;
        for (var e : plan.cards().entrySet()) if (near(e.getValue(),x,y,W,H)) hit=e.getKey();
        return hit;
    }

    void render(GuiGraphics g, double x, double y, int panelX, int panelY, float scale) {
        if (mc.player==null) return;
        sync();
        mx=x; my=y;
        g.fill(5,30,443,54,PANEL);
        label(g,tr("mode"),12,38,103,DIM);
        button(g,116,33,81,tr("arrow"),!circles);
        button(g,200,33,81,tr("circle"),circles);
        button(g,368,33,70,tr("fit"),false);
        g.fill(LEFT,TOP,RIGHT,BOTTOM,0xff101921);
        // 1.21.1 的裁剪矩形使用屏幕 GUI 坐标，不读取 PoseStack。
        g.enableScissor(panelX+round(LEFT*scale),panelY+round(TOP*scale),
                panelX+round(RIGHT*scale),panelY+round(BOTTOM*scale));
        g.pose().pushPose();
        g.pose().translate(LEFT+panX,TOP+panY,0);
        g.pose().scale((float)zoom,(float)zoom,1);
        double wx=worldX(x), wy=worldY(y);
        if (routed!=plan) routeBadges();
        g.drawManaged(() -> wires(g,wx,wy));
        var hover=canvas(x,y)?card(wx,wy):null;
        plan.cards().forEach((id,p)->drawCard(g,id,p,id.equals(hover)));
        badges.forEach((i,at)->{ if(i!=active) badge(g,i,at); });
        if (badges.containsKey(active)) badge(g,active,badges.get(active));
        g.pose().popPose();
        g.disableScissor();
        if (plan.cards().isEmpty()) g.drawCenteredString(font,tr("empty"),224,170,DIM);
        g.fill(5,298,443,315,PANEL);
        boolean full=plan.links().size()>=BalancePlan.MAX_LINKS;
        label(g,tr(pending!=null?"target":full?"full":"hint"),11,303,427,full?RED:pending!=null?GOLD:DIM);
        inspector(g);
    }

    private void wires(GuiGraphics g,double wx,double wy) {
        int grid=zoom<.6?128:48;
        for (int a=(int)(floor(worldX(LEFT)/grid)*grid);a<worldX(RIGHT);a+=grid)
            g.fill(a,(int)worldY(TOP)-1,a+1,(int)worldY(BOTTOM)+1,0xff19252e);
        for (int a=(int)(floor(worldY(TOP)/grid)*grid);a<worldY(BOTTOM);a+=grid)
            g.fill((int)worldX(LEFT)-1,a,(int)worldX(RIGHT)+1,a+1,0xff19252e);
        for (int i=0;i<plan.links().size();i++) {
            Link link=plan.links().get(i);
            if (link.area()) circle(g,i,link);
            else arrow(g,i,link);
        }
        if (pending!=null) {
            Point p=plan.cards().get(pending);
            line(g,p.x(),p.y(),wx,wy,GOLD);
            tip(g,wx,wy,atan2(wy-p.y(),wx-p.x()),GOLD);
        }
    }

    private void drawCard(GuiGraphics g,ResourceLocation id,Point p,boolean hover) {
        int x=p.x()-W,y=p.y()-H;
        boolean source=id.equals(pending) || id.equals(selected);
        boolean target=active>=0 && plan.links().get(active).includes(id,p);
        int edge=source?GOLD:target || hover?JADE:0xff41596a;
        g.fill(x+2,y+3,x+102,y+47,0x8002070c);
        g.fill(x,y,x+100,y+44,edge);
        g.fill(x+1,y+1,x+99,y+43,hover?0xff2a4150:0xff1d2d39);
        g.fill(x+1,y+1,x+3,y+43,edge);
        var module=GhostModuleRegistry.get(id);
        var texture=module==null?null:module.iconTexture();
        if (texture==null) texture=ResourceLocation.parse("minecraft:textures/item/nether_star.png");
        g.blit(texture,x+7,y+6,0,0,19,19,19,19);
        label(g,name(id),x+30,y+5,66,INK);
        centered(g,tr("usable",num(result.remaining(id))),x+62,y+17,66,DIM);
        double ratio=result.suppression(id);
        g.fill(x+7,y+33,x+60,y+36,0xff0e1820);
        if (ratio>0) g.fill(x+7,y+33,x+7+(int)round(53*ratio),y+36,JADE);
        g.drawCenteredString(font,round(100*ratio)+"%",x+79,y+30,JADE);
    }

    private int color(int i) {
        var share=result.shares().get(i);
        return i==active?GOLD:share.funded()==0?DIM:JADE;
    }
    private void badge(GuiGraphics g,int i,Point p) {
        var l=plan.links().get(i);
        int c=color(i);
        g.fill(p.x()-20,p.y()-8,p.x()+20,p.y()+8,c);
        g.fill(p.x()-19,p.y()-7,p.x()+19,p.y()+7,0xff14202a);
        String value=(l.area() && l.radius()==0?"∞ ":"")+num(l.amount())+(l.percent()?"%":"");
        centered(g,value,p.x(),p.y()-4,36,c);
    }
    private static void line(GuiGraphics g,double x,double y,double a,double b,int color) {
        g.pose().pushPose();
        g.pose().translate(x,y,0);
        g.pose().mulPose(Axis.ZP.rotation((float)atan2(b-y,a-x)));
        g.pose().scale((float)hypot(a-x,b-y)+.35f,.72f,1);
        g.fill(0,-1,1,1,color);
        g.pose().popPose();
    }
    private static void tip(GuiGraphics g,double x,double y,double dir,int c) {
        for (double d : new double[]{dir-.52,dir+.52}) line(g,x,y,x-7*cos(d),y-7*sin(d),c);
    }
    // 把标签和折线拐点一起移出卡片，双向或重复分配时分道展示。
    private void routeBadges() {
        routed=plan;
        badges.clear();
        for (int i=0;i<plan.links().size();i++) {
            Link l=plan.links().get(i);
            Point a=plan.cards().get(l.source()),b=plan.cards().get(l.target());
            double angle=atan2(b.y()-a.y(),b.x()-a.x());
            Point at;
            int tries=0;
            do {
                int offset=(tries%2==0?-1:1)*((tries+1)/2);
                if (l.area()) {
                    double theta=offset*PI/6;
                    at=l.radius()==0 ? new Point(a.x()+offset*43,a.y()-33)
                            : new Point(l.center().x()+(int)round(l.radius()*sin(theta)),
                                    l.center().y()-(int)round(l.radius()*cos(theta)));
                } else {
                    at=new Point((a.x()+b.x())/2-(int)round(sin(angle)*offset*21),
                            (a.y()+b.y())/2+(int)round(cos(angle)*offset*21));
                }
                tries++;
            } while (tries<12 && (occupied(at) || (l.area() && l.radius()>0 &&
                    (at.x()-21<worldX(LEFT) || at.x()+21>worldX(RIGHT)
                            || at.y()-9<worldY(TOP) || at.y()+9>worldY(BOTTOM)))));

            badges.put(i,at);
        }
    }
    private boolean occupied(Point at) {
        for (var p : plan.cards().values()) if (near(p,at.x(),at.y(),W+21,H+9)) return true;
        for (var p : badges.values()) if (near(p,at.x(),at.y(),41,17)) return true;
        return false;
    }

    private void arrow(GuiGraphics g,int i,Link l) {
        Point a=plan.cards().get(l.source()), b=plan.cards().get(l.target());
        double cx=badges.get(i).x(), cy=badges.get(i).y();
        int c=color(i);
        line(g,a.x(),a.y(),cx,cy,c);
        line(g,cx,cy,b.x(),b.y(),c);
        double d=atan2(b.y()-cy,b.x()-cx);
        double r=min(W/abs(cos(d)),H/abs(sin(d)))+1;
        tip(g,b.x()-r*cos(d),b.y()-r*sin(d),d,c);
    }

    private void circle(GuiGraphics g,int i,Link l) {
        int x=l.center().x(),y=l.center().y(),r=l.radius(),c=color(i);
        Point a=plan.cards().get(l.source());
        if (r==0) {
            if (i==active) g.fill((int)worldX(LEFT),(int)worldY(TOP),(int)worldX(RIGHT),(int)worldY(BOTTOM),0x1529ceb4);
            var at=badges.get(i);
            line(g,a.x(),a.y(),at.x(),at.y(),c);
            return;
        }
        if (i==active) {
            // 仅为选中的范围铺底，保持多个重叠范围的卡片可读。
            int step=max(1,r/32);
            for (int dy=-r;dy<r;dy+=step) {
                int width=(int)sqrt((double)r*r-(double)dy*dy);
                g.fill(x-width,y+dy,x+width,y+min(r,dy+step),0x18ffca79);
            }
        }
        int segments=clamp((int)(r*zoom*.65),32,128);
        double px=x+r,py=y;
        for (int j=1;j<=segments;j++) {
            double theta=2*PI*j/segments, nx=x+r*cos(theta),ny=y+r*sin(theta);
            line(g,px,py,nx,ny,c);
            px=nx; py=ny;
        }
        line(g,a.x(),a.y(),x,y,c);
        g.fill(x+r-3,y-3,x+r+3,y+3,c);
        g.fill(x-3,y-1,x+3,y+1,c);
        g.fill(x-1,y-3,x+1,y+3,c);
    }

    private void label(GuiGraphics g,String text,int x,int y,int width,int color) {
        g.drawString(font,font.plainSubstrByWidth(text,width),x,y,color);
    }
    private void centered(GuiGraphics g,String text,int x,int y,int width,int color) {
        float scale=min(1f,(float)width/max(1,font.width(text)));
        g.pose().pushPose();
        g.pose().translate(x,y+4,0);
        g.pose().scale(scale,scale,1);
        g.drawCenteredString(font,text,0,-4,color);
        g.pose().popPose();
    }
    private void button(GuiGraphics g,int x,int y,int w,String text,boolean on) {
        boolean hover=mx>=x && mx<x+w && my>=y && my<y+18;
        g.fill(x,y,x+w,y+18,on?0xff325f64:hover?0xff3b4e60:0xff273642);
        centered(g,text,x+w/2,y+5,w-5,on?JADE:INK);
    }
    private void inspector(GuiGraphics g) {
        g.fill(447,30,595,315,PANEL);
        button(g,453,35,20,"<",false);
        button(g,569,35,20,">",false);
        centered(g,tr("links",active+1,plan.links().size()),521,40,92,INK);
        if (active<0) {
            if (selected!=null) {
                centered(g,name(selected),521,73,126,GOLD);
                label(g,tr("value",num(strengths.get(selected))),457,95,128,INK);
                label(g,tr("spent",num(result.spent().getOrDefault(selected,0d))),457,111,128,JADE);
                label(g,tr("incoming",num(result.incoming().getOrDefault(selected,0d))),457,127,128,DIM);
            }
            int y=selected==null?76:155;
            for (String key : List.of("guide","split","formula")) {
                for (var line : font.split(Component.translatable("balance.qisplan2."+key),128)) {
                    g.drawString(font,line,457,y,DIM);
                    y+=11;
                }
                y+=9;
            }
            return;
        }
        Link l=plan.links().get(active);
        var share=result.shares().get(active);
        centered(g,name(l.source()),521,63,128,GOLD);
        centered(g,"→ "+(l.area()?tr("targets",share.count()):name(l.target())),521,79,128,JADE);
        centered(g,tr("available",num(result.remaining(l.source()))),521,93,130,DIM);
        centered(g,tr("funded",num(share.funded())),521,105,130,color(active));
        button(g,457,120,61,tr("percent"),percent);
        button(g,521,120,62,tr("fixed"),!percent);
        amount.render(g,(int)mx,(int)my,0);
        if (l.area()) {
            button(g,457,189,61,tr("radius"),!infinite);
            button(g,521,189,62,tr("infinite"),infinite);
            if (!infinite) radius.render(g,(int)mx,(int)my,0);
            label(g,tr("each",num(share.each())),457,239,128,DIM);
        }
        double limit=maximum(percent);
        centered(g,tr("limit",num(limit)+(percent?"%":"")),560,150,46,DIM);
        int knob=460+(int)round(120*(limit>0?min(1,entered()/limit):0));
        g.fill(460,173,580,176,0xff405561);
        if (knob>460) g.fill(460,173,knob,176,JADE);
        g.fill(knob-3,169,knob+3,180,limit==0?DIM:drag==Drag.BUDGET?GOLD:INK);
        String state=invalid?"invalid":share.insufficient()?"short":share.count()==0?"vacant":"order";
        centered(g,tr(state),521,260,134,invalid?RED:DIM);
        button(g,457,285,61,tr("apply"),true);
        button(g,521,285,62,tr("delete"),false);
    }

    private double maximum(boolean relative) {
        return plan.maximum(active,relative,evaluated==plan?result:plan.evaluate(strengths));
    }

    private double entered() {
        String value=amount.getValue();
        return value.isEmpty() || value.equals(".") ? 0 : Double.parseDouble(value);
    }

    private void setAmount(double value) {
        amount.setValue(BigDecimal.valueOf(value).setScale(8,java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString());
    }

    private void enforceLimit() {
        if (!amount.isFocused() || active<0) return;
        double max=maximum(percent);
        if (entered()>max) setAmount(max);
    }

    private void changeMode(boolean relative) {
        if (percent==relative) return;
        var source=plan.links().get(active).source();
        double total=strengths.getOrDefault(source,0d);
        double value=relative ? (total>0?entered()/total*100:BalancePlan.DEFAULT_PERCENT) : total*(entered()/100);
        percent=relative;
        setAmount(min(maximum(percent),value));
    }

    private void slide(double x) {
        double limit=maximum(percent);
        double progress=clamp((x-460)/120,0,1);
        double value=limit*progress;
        if (progress<1 && limit>=10 && limit<1e14) value=min(limit,round(value*10)/10d);
        setAmount(value);
        replace(plan.links().get(active).budget(percent,value));
        invalid=false;
    }

    private void blur() {
        amount.setFocused(false);
        radius.setFocused(false);
    }
    private void select(int index) {
        active=index;
        invalid=false;
        blur();
        if (active<0) return;
        var l=plan.links().get(active);
        selected=l.source();
        percent=l.percent();
        infinite=l.radius()==0;
        setAmount(l.amount());
        radius.setValue(Integer.toString(infinite?96:l.radius()));
    }
    private void replace(Link l) {
        var links=new ArrayList<>(plan.links());
        links.set(active,l);
        plan=new BalancePlan(plan.cards(),links);
    }
    private void apply() {
        Link old=plan.links().get(active);
        try {
            int r=!old.area() || infinite?0:Integer.parseInt(radius.getValue());
            Link l=old.budget(percent,min(maximum(percent),entered())).geometry(old.center(),r);
            if (!l.valid() || (old.area() && !infinite && r==0)) {
                invalid=true;
                return;
            }
            replace(l);
            select(active);
            save();
        } catch (NumberFormatException ignored) {
            invalid=true;
        }
    }
    private void delete() {
        var links=new ArrayList<>(plan.links());
        links.remove(active);
        plan=new BalancePlan(plan.cards(),links);
        select(-1);
        save();
    }
    private boolean inspectorClick(double x,double y) {
        int size=plan.links().size();
        if (y>=35 && y<53 && size>0 && (x<473 || x>=569)) {
            select(active<0?(x<473?size-1:0):floorMod(active+(x<473?-1:1),size));
            return true;
        }
        if (active<0) return true;
        boolean area=plan.links().get(active).area();
        if (amount.mouseClicked(x,y,0)) amount.setFocused(true);
        else if (area && !infinite && radius.mouseClicked(x,y,0)) radius.setFocused(true);
        else if (y>=120 && y<138) changeMode(x<520);
        else if (x>=454 && x<=586 && y>=165 && y<=184) {
            beforeDrag=plan;
            drag=Drag.BUDGET;
            slide(x);
        }
        else if (area && y>=189 && y<207) infinite=x>=520;
        else if (y>=285 && y<303 && x>=457 && x<583) {
            if (x<520) apply(); else delete();
        }
        return true;
    }

    private void create(ResourceLocation from,ResourceLocation to) {
        pending=null;
        if (plan.links().size()>=BalancePlan.MAX_LINKS) return;
        boolean area=from.equals(to);
        var links=new ArrayList<>(plan.links());
        Point center=new Point(0,0);
        if (area) {
            Point source=plan.cards().get(from);
            var nearest=plan.cards().values().stream().filter(p->!p.equals(source))
                    .min(Comparator.comparingDouble(p->hypot(p.x()-source.x(),p.y()-source.y()))).orElse(source);
            center=new Point((source.x()+nearest.x())/2,(source.y()+nearest.y())/2);
        }
        links.add(new Link(from,to,true,BalancePlan.DEFAULT_PERCENT,center,area?90:0));
        plan=new BalancePlan(plan.cards(),links).capped(links.size()-1,strengths);
        select(links.size()-1);
        save();
    }

    private boolean twice(Object hit) {
        long now=Util.getMillis();
        boolean twice=hit.equals(lastHit) && now-lastTime<320;
        lastTime=now;
        lastHit=twice?null:hit;
        return twice;
    }

    boolean mouseClicked(double x,double y,int button) {
        blur();
        if (drag!=Drag.NONE) return true;
        if (button==0 && x>=447 && y>=30) {
            pending=null;
            return inspectorClick(x,y);
        }
        if (button==0 && y>=33 && y<51) {
            pending=null;
            if (x>=116 && x<281) circles=x>=200;
            if (x>=368 && x<438) fit();
            return true;
        }
        if (!canvas(x,y)) return false;
        beforeDrag=plan;
        double a=worldX(x),b=worldY(y);
        var id=card(a,b);
        if (pending!=null) {
            if (id!=null && !id.equals(pending) && button==0) create(pending,id);
            pending=null;
            return true;
        }
        if (button==1 && id!=null) {
            select(-1);
            selected=id;
            if (circles) create(id,id); else pending=id;
            return true;
        }
        if (button!=0 && button!=2) return false;
        if (button==0) {
            int hit=-1;
            for (var e:badges.entrySet()) if (near(e.getValue(),a,b,20,8)) {
                hit=e.getKey();
                if (hit==active) break;
            }
            if (hit>=0) {
                select(hit);
                if (twice(hit)) {
                    amount.setFocused(true);
                    amount.setCursorPosition(0);
                    amount.setHighlightPos(amount.getValue().length());
                }
                return true;
            }
            if (id!=null) {
                selected=id;
                select(-1);
                var p=plan.cards().get(id);
                if (!near(p,a,b,W-6,H-6) && twice(id)) {
                    pending=id;
                    return true;
                }
                drag=Drag.CARD;
                startX=a-p.x(); startY=b-p.y();
                return true;
            }
            // 边线比内部优先，圈重叠时优先操作检查器选中的圈。
            int inside=-1;
            for (int j=plan.links().size();j>=0;j--) {
                int i=j==plan.links().size()?active:j;
                if (i<0) continue;
                Link l=plan.links().get(i);
                if (!l.area() || l.radius()==0) continue;
                double d=hypot(a-l.center().x(),b-l.center().y());
                if (abs(d-l.radius())<5/zoom) {
                    select(i);
                    drag=Drag.RADIUS;
                    return true;
                }
                if (inside<0 && d<l.radius()) inside=i;
            }
            if (inside>=0) {
                select(inside);
                var p=plan.links().get(active).center();
                drag=Drag.CENTER;
                startX=a-p.x(); startY=b-p.y();
                return true;
            }
            select(-1);
            selected=null;
        }
        drag=Drag.PAN;
        startX=x-panX; startY=y-panY;
        return true;
    }

    boolean mouseDragged(double x,double y) {
        double a=worldX(x),b=worldY(y);
        switch (drag) {
            case NONE -> { return false; }
            case BUDGET -> slide(x);
            case PAN -> { panX=x-startX; panY=y-startY; }
            case CARD -> {
                var cards=new LinkedHashMap<>(plan.cards());
                cards.put(selected,new Point(coord(a-startX),coord(b-startY)));
                plan=new BalancePlan(cards,plan.links());
            }
            case CENTER, RADIUS -> {
                Link l=plan.links().get(active);
                if (drag==Drag.CENTER) replace(l.geometry(new Point(coord(a-startX),coord(b-startY)),l.radius()));
                else {
                    int r=max(1,coord(hypot(a-l.center().x(),b-l.center().y())));
                    replace(l.geometry(l.center(),r));
                    radius.setValue(Integer.toString(r));
                }
            }
        }
        return true;
    }
    boolean mouseReleased(double x,double y,int button) {
        if (pending!=null && canvas(x,y)) {
            var id=card(worldX(x),worldY(y));
            if (id!=null && !id.equals(pending)) create(pending,id);
            return true;
        }
        if (drag==Drag.NONE || button==1) return false;
        if (drag!=Drag.PAN && !plan.equals(beforeDrag)) save();
        drag=Drag.NONE;
        return true;
    }
    boolean mouseScrolled(double x,double y,double delta) {
        if (!canvas(x,y) || drag!=Drag.NONE) return false;
        double a=worldX(x),b=worldY(y);
        zoom=clamp(zoom*pow(1.16,delta),.12,3);
        panX=x-LEFT-a*zoom; panY=y-TOP-b*zoom;
        return true;
    }

    boolean keyPressed(int key,int scan,int mods) {
        if (key==GLFW.GLFW_KEY_ESCAPE && (pending!=null || drag!=Drag.NONE || active>=0)) {
            cancelDrag();
            select(-1);
            return true;
        }
        if (drag==Drag.BUDGET) return true;
        if (active<0) return false;
        if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) { apply(); return true; }
        for (EditBox box:List.of(amount,radius)) if (box.isFocused()) {
            box.keyPressed(key,scan,mods);
            enforceLimit();
            return true;
        }
        if (key==GLFW.GLFW_KEY_DELETE) { delete(); return true; }
        return false;
    }
    boolean charTyped(char c,int mods) {
        if (amount.isFocused() && amount.charTyped(c,mods)) {
            enforceLimit();
            return true;
        }
        return radius.isFocused() && radius.charTyped(c,mods);
    }
    void cancelDrag() {
        if (drag!=Drag.NONE) {
            plan=beforeDrag;
            select(-1);
        }
        drag=Drag.NONE;
        pending=null;
        lastHit=null;
        blur();
    }
}
