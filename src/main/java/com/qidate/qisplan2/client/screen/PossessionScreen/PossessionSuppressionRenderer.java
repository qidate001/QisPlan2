package com.qidate.qisplan2.client.screen.PossessionScreen;

import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.possession.manager.AutoBalance;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan;
import com.qidate.qisplan2.ghost.possession.manager.BalanceProfiles;
import com.qidate.qisplan2.ghost.possession.manager.BalanceProfiles.Action;
import com.qidate.qisplan2.ghost.possession.manager.BalanceRecovery;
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
import static com.qidate.qisplan2.client.screen.PossessionScreen.PanelStyle.*;

/** 所有几何数据都在画布坐标系中，缩放和窗口大小不参与压制判定。 */
final class PossessionSuppressionRenderer {
    private static final int LEFT=54, TOP=30, RIGHT=443, W=50, H=22;
    private int bottom=296;

    void resize(int height) {
        int next=height-24;
        panY+=(next-bottom)*.5;
        bottom=next;
        routed=null;
    }
    private static final int INK=TEXT, DIM=MUTED, RED=0xffff8c82;
    private double time;
    private Map<ResourceLocation,Map<ResourceLocation,Double>> flows=Map.of();
    private final Minecraft mc = Minecraft.getInstance();
    private final Font font = mc.font;
    private final EditBox amount = field(457,153,61,"normal"), daily = field(521,153,62,"daily"),
            radius = field(457,228,126,"radius");
    private BalanceProfiles profiles = BalanceProfiles.DEFAULT;
    private final EditBox profileName = new EditBox(font,112,9,342,18,
            Component.translatable("balance.qisplan2.rename"));
    private Action dialog;
    private long waitingUntil;
    private final EditBox budget = field(522,63,48,"budget");
    private record Preview(BalancePlan original, Map<ResourceLocation,Double> values, List<ResourceLocation> choices,
                           double zoom, double panX, double panY) {}
    private Preview preview;
    private boolean showDaily;
    private double anchor, grabOffset;
    private BalanceRecovery recovery = BalanceRecovery.EMPTY;
    private long evaluatedAt;
    private BalancePlan saved, plan = BalancePlan.EMPTY, submitted, beforeDrag, routed, evaluated;
    private long submittedAt;
    private Map<ResourceLocation,Double> strengths = Map.of();
    private BalancePlan.Result result;
    private ResourceLocation selected, pending;
    private int active = -1;
    private boolean circles, percent, infinite, invalid;
    private double zoom=1, panX, panY, mx, my;
    private enum Drag { NONE, CARD, PAN, CENTER, RADIUS, BUDGET, AUTO }
    private Drag drag = Drag.NONE;
    private double startX, startY;
    private Object lastHit;
    private long lastTime;
    private final Map<Integer, Point> badges = new LinkedHashMap<>();

    private EditBox field(int x, int y, int width, String key) {
        var box = new EditBox(font,x,y,width,18,Component.translatable("balance.qisplan2."+key));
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
        var directory = GhostSuppressionAllocationHandler.profiles(mc.player);
        boolean switched = directory.active()!=profiles.active() || directory.slots().size()!=profiles.slots().size();
        if (switched || !directory.current().name().equals(profiles.current().name())) {
            waitingUntil=0;
            dismissDialog();
        }
        profiles=directory;
        if (switched) {
            cancelDrag();
            select(-1);
            selected=null;
            badges.clear();
            routed=null;
        }
        var server = directory.current().plan();
        var values = GhostSuppressionSystem.strengths(mc.player);
        boolean changed = switched || !values.keySet().equals(plan.cards().keySet());
        // 连续编辑时，较早一次提交的回包不能撤销后续编辑或打断当前输入。
        if (changed || Util.getMillis()-submittedAt>5000
                || (submitted!=null && server!=saved && server.layout(values.keySet()).equals(submitted))) submitted=null;
        if (saved == null || changed || (submitted==null && server != saved && drag == Drag.NONE)) {
            saved = server;
            var next = server.layout(values.keySet());
            if (!next.equals(preview == null ? plan : preview.original())) {
                cancelDrag();
                plan = next;
                select(-1);
                selected = null;
            }
            if (changed) fit();
        }
        // 预览固定打开时的强度，避免自然复苏让箭头在拖动中跳位。模块增减时上面已撤销预览。
        if (preview != null) {
            if (evaluated != plan) {
                strengths = preview.values();
                result = plan.evaluate(strengths, id -> showDaily ? 1 : 0);
                flows = BalanceFlows.incoming(plan,result);
                evaluated = plan;
            }
            return;
        }
        var current = GhostSuppressionSystem.recovery(mc.player);
        long now = mc.player.level().getGameTime();
        if (evaluated!=plan || !strengths.equals(values) || current!=recovery ||
                (evaluatedAt!=now && recovery.states().values().stream().anyMatch(t -> t>=0 && evaluatedAt-t<BalanceRecovery.TICKS))) {
            recovery = current;
            evaluatedAt = now;
            strengths = values;
            result = plan.evaluate(strengths, id -> recovery.progress(id,now));
            flows = BalanceFlows.incoming(plan,result);
            evaluated = plan;
        }
    }

    private void save() {
        submitted=plan;
        submittedAt=Util.getMillis();
        GhostPossessionNetwork.sendSuppressionAllocation(profiles.active(),plan);
    }

    private void fit() {
        if (plan.cards().isEmpty()) return;
        var view=fitView(plan,bottom-TOP);
        zoom=view.zoom();
        panX=view.panX();
        panY=view.panY();
    }

    record View(double zoom, double panX, double panY) {}

    /** 非空布局的适配结果。宽高都用浮点数，避免内容稍宽于画布时比例被截成零。 */
    static View fitView(BalancePlan plan, double height) {
        int x0=Integer.MAX_VALUE, y0=x0, x1=Integer.MIN_VALUE, y1=x1;
        for (Point p : plan.cards().values()) {
            x0=min(x0,p.x()-W-14); x1=max(x1,p.x()+W+14);
            y0=min(y0,p.y()-H-22); y1=max(y1,p.y()+H+14);
        }
        for (Link l : plan.links()) {
            if (!l.area() || l.radius()==0 || l.radius()>800) continue;
            int r=l.radius()+12;
            x0=min(x0,l.center().x()-r); x1=max(x1,l.center().x()+r);
            y0=min(y0,l.center().y()-r); y1=max(y1,l.center().y()+r);
        }
        double width=RIGHT-LEFT;
        double scale=clamp(min(width/(x1-x0),height/(y1-y0)),.12,1);
        return new View(scale,(width-(x0+x1)*scale)/2,(height-(y0+y1)*scale)/2);
    }

    private boolean canvas(double x,double y) {
        return x>=LEFT && x<RIGHT && y>=TOP && y<bottom;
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
        time=(Util.getMillis()%2400L)/2400d;
        if (!collapsed) drawProfiles(g);
        drawTools(g);
        PanelStyle.gradient(g,LEFT,TOP,RIGHT-LEFT,bottom-TOP,0x840d0c16,0xb5080811);
        PanelStyle.glow(g,237,166,201,121,0x168076ad);
        g.flush();
        // 1.21.1 的裁剪矩形使用屏幕 GUI 坐标，不读取 PoseStack。
        g.enableScissor(panelX+round(LEFT*scale),panelY+round(TOP*scale),
                panelX+round(RIGHT*scale),panelY+round(bottom*scale));
        g.pose().pushPose();
        g.pose().translate(LEFT+panX,TOP+panY,0);
        g.pose().scale((float)zoom,(float)zoom,1);
        double wx=worldX(x), wy=worldY(y);
        if (routed!=plan) routeBadges();
        wires(g,wx,wy);
        g.flush();
        var hover=canvas(x,y)?card(wx,wy):null;
        plan.cards().forEach((id,p)->drawCard(g,id,p,id.equals(hover)));
        badges.forEach((i,at)->{ if(i!=active) badge(g,i,at); });
        if (badges.containsKey(active)) badge(g,active,badges.get(active));
        g.pose().popPose();
        g.disableScissor();
        if (plan.cards().isEmpty()) g.drawCenteredString(font,tr("empty"),(LEFT+RIGHT)/2,(bottom+TOP)/2-4,DIM);
        PanelStyle.pane(g,5,bottom+2,438,17);
        boolean full=plan.links().size()>=BalancePlan.MAX_LINKS;
        if (preview != null) {
            centered(g,tr("auto_hint"),224,bottom+7,427,GOLD);
            autoInspector(g);
        } else {
            label(g,tr(pending!=null?"target":full?"full":"hint"),11,bottom+7,427,full?RED:pending!=null?GOLD:DIM);
            inspector(g);
        }
    }

    // 折叠只影响本地视图，不写入玩家的配平方案。开关固定在共享标题栏。
    private static boolean collapsed;
    int profileRow() { return collapsed ? 0 : 21; }
    private boolean toggleHit(double x,double y) {
        return x>=155 && x<210 && y>=4 && y<22;
    }
    private boolean canFold() {
        return dialog==null && preview==null && drag==Drag.NONE && !waiting();
    }
    boolean clickToggle(double x,double y) {
        if (!toggleHit(x,y)) return false;
        if (canFold()) collapsed=!collapsed;
        return true;
    }
    void drawToggle(GuiGraphics g,double x,double y) {
        boolean enabled=canFold();
        int color=enabled?GOLD:DIM, dy=collapsed?2:-2;
        PanelStyle.button(g,155,4,55,18,false,enabled && toggleHit(x,y));
        PanelStyle.stroke(g,159,13-dy,163,13+dy,1,color,color);
        PanelStyle.stroke(g,163,13+dy,167,13-dy,1,color,color);
        centered(g,tr(collapsed?"expand":"collapse"),188,9,40,color);
    }

    // 侧栏绘制与命中共用同一组边界。按钮之间的留白不接收画布操作。
    private enum Tool {
        ARROW("arrow"), AREA("circle"), AUTO("auto"), FIT("fit");
        final String key;
        Tool(String key) { this.key=key; }
        int top() { return TOP+ordinal()*37; }
        boolean hit(double x,double y) { return x>=5 && x<50 && y>=top() && y<top()+34; }
    }
    private void drawTools(GuiGraphics g) {
        for (Tool tool:Tool.values()) {
            int y=tool.top(), cx=27, cy=y+11;
            boolean enabled=preview==null || tool==Tool.AUTO || tool==Tool.FIT;
            boolean on=switch (tool) {
                case ARROW -> preview==null && !circles;
                case AREA -> preview==null && circles;
                case AUTO -> preview!=null;
                case FIT -> false;
            };
            boolean hover=enabled && tool.hit(mx,my);
            int c=!enabled?DIM:on || hover?LIGHT:GOLD;
            PanelStyle.button(g,5,y,45,34,on,hover);
            centered(g,tr(tool.key),cx,y+20,42,c);
            switch (tool) {
                case ARROW -> {
                    PanelStyle.jewel(g,cx-7,cy,2,c);
                    PanelStyle.stroke(g,cx-5,cy,cx+7,cy,1,c,c);
                    for (int sign:new int[]{-1,1})
                        PanelStyle.stroke(g,cx+3,cy+4*sign,cx+7,cy,1,c,c);
                }
                case AREA -> {
                    PanelStyle.wave(g,cx,cy,6,1.2,c);
                    PanelStyle.jewel(g,cx,cy,2,c);
                }
                case AUTO -> {
                    PanelStyle.jewel(g,cx,cy,4,c);
                    PanelStyle.jewel(g,cx-6,cy+4,2,c);
                    PanelStyle.jewel(g,cx+6,cy-4,2,c);
                }
                case FIT -> {
                    PanelStyle.wave(g,cx,cy,5,1.1,c);
                    PanelStyle.stroke(g,cx-8,cy,cx+8,cy,1,c,c);
                    PanelStyle.stroke(g,cx,cy-8,cx,cy+8,1,c,c);
                }
            }
        }
    }

    private String profileLabel(int index) {
        String name=profiles.slots().get(index).name();
        String letter=Character.toString('A'+index);
        return name.isEmpty()?tr("profile",letter):letter+"  "+name;
    }

    // 左右切换始终包含当前方案。只有收到服务端确认后才允许编辑新的画布。
    private int firstTab() { return clamp(profiles.active()-1,0,max(0,profiles.slots().size()-3)); }
    private boolean waiting() { return Util.getMillis()<waitingUntil; }

    private void drawProfiles(GuiGraphics g) {
        PanelStyle.pane(g,5,8,590,20);
        if (waiting()) { centered(g,tr("syncing"),300,14,560,DIM); return; }
        if (preview!=null) {
            centered(g,profileLabel(profiles.active()),300,14,560,LIGHT);
            return;
        }
        if (dialog!=null) {
            if (dialog==Action.RENAME) {
                centered(g,tr("rename"),56,14,96,GOLD);
                PanelStyle.field(g,profileName,(int)mx,(int)my,0);
            } else centered(g,tr("confirm_delete",profileLabel(profiles.active())),227,14,436,RED);
            button(g,461,9,64,dialog==Action.RENAME?tr("apply"):tr("delete"),true);
            button(g,528,9,64,tr("cancel"),false);
            return;
        }
        int size=profiles.slots().size(), first=firstTab();
        if (size>3) {
            button(g,6,9,18,"<",false);
            button(g,344,9,18,">",false);
        }
        for (int j=0; j<3 && first+j<size; j++) {
            int x=26+j*106;
            String text=profileLabel(first+j);
            if (font.width(text)>121) text=font.plainSubstrByWidth(text,111)+"…";
            button(g,x,9,103,text,first+j==profiles.active());
            if (first+j==profiles.active()) PanelStyle.jewel(g,x+51,26,2.5,LIGHT);
        }
        if (size<BalanceProfiles.MAX) {
            button(g,370,9,52,tr("add"),false);
            button(g,425,9,52,tr("copy"),false);
        }
        button(g,480,9,56,tr("rename"),false);
        if (size>1) button(g,539,9,54,tr("delete"),false);
    }

    private void dismissDialog() {
        dialog=null;
        profileName.setFocused(false);
    }

    private void manage(Action action,int index) {
        String name=action==Action.RENAME?profileName.getValue().strip():"";
        dismissDialog();
        if (action==Action.SELECT && index==profiles.active()
                || action==Action.RENAME && name.equals(profiles.current().name())) return;
        pending=null;
        waitingUntil=Util.getMillis()+3000;
        GhostPossessionNetwork.manageBalance(profiles.active(),action,index,name);
    }

    private boolean profileClick(double x,double y,int button) {
        if (button!=0 || y<9 || y>=27) return true;
        if (dialog!=null) {
            if (x>=461 && x<525) manage(dialog,0);
            else if (x>=528 && x<592) dismissDialog();
            else if (dialog==Action.RENAME) profileName.mouseClicked(x,y,0);
            return true;
        }
        int size=profiles.slots().size();
        if (x>=26 && x<344) {
            int index=firstTab()+(int)((x-26)/106);
            if (index<size && (x-26)%106<103) manage(Action.SELECT,index);
        } else if (size>3 && (x>=6 && x<24 || x>=344 && x<362)) {
            manage(Action.SELECT,floorMod(profiles.active()+(x<24?-1:1),size));
        } else if (x>=370 && x<422 && size<BalanceProfiles.MAX) manage(Action.ADD,0);
        else if (x>=425 && x<477 && size<BalanceProfiles.MAX) manage(Action.COPY,0);
        else if (x>=480 && x<536) {
            dialog=Action.RENAME;
            profileName.setMaxLength(BalanceProfiles.NAME_LIMIT);
            profileName.setValue(profiles.current().name());
            profileName.setHint(Component.literal(tr("profile",Character.toString('A'+profiles.active()))));
            profileName.setFocused(true);
            profileName.setCursorPosition(0);
            profileName.setHighlightPos(profileName.getValue().length());
        } else if (x>=539 && x<593 && size>1) dialog=Action.DELETE;
        return true;
    }

    private void wires(GuiGraphics g,double wx,double wy) {
        int grid=zoom<.6?128:48;
        double x0=worldX(LEFT),x1=worldX(RIGHT),y0=worldY(TOP),y1=worldY(bottom);
        for (double x=ceil(x0/grid)*grid;x<x1;x+=grid)
            PanelStyle.stroke(g,x,y0,x,y1,.45,0x17c7bb99,0x0cc7bb99);
        for (double y=ceil(y0/grid)*grid;y<y1;y+=grid)
            PanelStyle.stroke(g,x0,y,x1,y,.45,0x0cc7bb99,0x17c7bb99);
        for (int i=0;i<plan.links().size();i++) {
            Link link=plan.links().get(i);
            if (link.area()) circle(g,i,link);
            else arrow(g,i,link);
        }
        if (pending!=null) {
            Point p=plan.cards().get(pending);
            int c=PanelStyle.accent(pending);
            PanelStyle.stroke(g,p.x(),p.y(),wx,wy,1.3,c,LIGHT);
            tip(g,wx,wy,atan2(wy-p.y(),wx-p.x()),c);
        }
    }

    private void drawCard(GuiGraphics g,ResourceLocation id,Point p,boolean hover) {
        int x=p.x()-W,y=p.y()-H;
        if (x>worldX(RIGHT)+12 || y>worldY(bottom)+12 || x+2*W<worldX(LEFT)-12 || y+2*H<worldY(TOP)-12) return;
        boolean source=id.equals(pending) || id.equals(selected);
        int accent=PanelStyle.accent(id);
        var incoming=flows.getOrDefault(id,Map.of());
        double ratio=result.suppression(id);
        PanelStyle.card(g,x,y,W*2,H*2,accent,source || hover);
        if (preview!=null && source) {
            PanelStyle.bloom(g,x+12,y,x+88,y,5,tint(GOLD,128));
            PanelStyle.jewel(g,p.x(),y,4,LIGHT);
        }
        PanelStyle.jewel(g,x+9,y+4,1.5,accent);
        if (result.spent().getOrDefault(id,0d)>0) {
            PanelStyle.glow(g,x+16,y+15,22,19,tint(accent,(int)(52+35*sin(time*2*PI))));
            PanelStyle.stroke(g,x+7,y+26,x+26,y+26,1.4,accent,tint(accent,35));
        }
        PanelStyle.gradient(g,x+7,y+33,53,3,PanelStyle.TRACK,0xff101017);
        double cursor=0;
        int segment=0;
        for (var entry : incoming.entrySet()) {
            double fraction=entry.getValue()/result.incoming().get(id);
            int color=PanelStyle.accent(entry.getKey());
            // 每一侧均可读出全部来源，细小占比另保留最少一段可见高光。
            double start=cursor*.7+.3*segment/incoming.size();
            segment++;
            double end=start+.7*fraction+.3/incoming.size();
            boolean focus=active>=0 && plan.links().get(active).source().equals(entry.getKey());
            aura(g,p,start,end,color,focus);
            PanelStyle.gradient(g,x+7+53*ratio*cursor,y+33,53*ratio*fraction,3,color,tint(color,180));
            cursor+=fraction;
        }
        PanelStyle.icon(g,GhostModuleRegistry.get(id),x+7,y+6,19);
        label(g,name(id),x+30,y+5,66,source?LIGHT:INK);
        centered(g,tr("usable",num(result.remaining(id))),x+62,y+17,66,DIM);
        g.drawCenteredString(font,round(100*ratio)+"%",x+79,y+30,ratio>0?LIGHT:DIM);
    }

    private void aura(GuiGraphics g,Point p,double start,double end,int c,boolean focus) {
        double pulse=.5+.5*sin(2*PI*(time+start));
        double w=W+2.5,h=H+2.5;
        for (int side=-1;side<=1;side+=2) {
            double x=p.x()-side*w,y=p.y()-side*h;
            band(g,x+side*2*w*start,y,x+side*2*w*end,y,c,pulse,focus);
            band(g,x,y+side*2*h*start,x,y+side*2*h*end,c,pulse,focus);
        }
    }

    private static void band(GuiGraphics g,double x,double y,double a,double b,int c,double pulse,boolean focus) {
        PanelStyle.bloom(g,x,y,a,b,5+3*pulse,tint(c,(int)(58+52*pulse)));
        PanelStyle.stroke(g,x,y,a,b,focus?1.25:.85,tint(c,220),tint(c,(int)(110+90*pulse)));
    }

    private int color(int i) {
        return result.shares().get(i).funded()==0?0xff918d86:PanelStyle.accent(plan.links().get(i).source());
    }

    private boolean unlimited(int i, Link link) {
        return link.area() && (link.radius()==0 || i==active && infinite);
    }

    private void badge(GuiGraphics g,int i,Point p) {
        var l=plan.links().get(i);
        int c=color(i);
        int w=l.area()?20:14;
        PanelStyle.gradient(g,p.x()-w,p.y()-8,2*w,16,0xff24212c,0xff0f0f19);
        PanelStyle.stroke(g,p.x()-w,p.y()+7,p.x()+w,p.y()+7,1.1,c,tint(c,100));
        if (i==active) {
            PanelStyle.glow(g,p.x(),p.y()-7,w+6,5,tint(GOLD,95));
            PanelStyle.stroke(g,p.x()-w,p.y()-8,p.x()+w,p.y()-8,.9,GOLD,LIGHT);
        }
        String value=(unlimited(i,l)?"∞ ":"")+num(l.allocation(preview==null ? recovery.progress(l.source(),evaluatedAt) : showDaily ? 1 : 0))+(l.percent()?"%":"");
        centered(g,value,p.x(),p.y()-4,w*2-3,c);
    }

    private static void tip(GuiGraphics g,double x,double y,double dir,int c) {
        for (int sign=-1;sign<=1;sign+=2) {
            double d=dir+sign*.55;
            PanelStyle.stroke(g,x,y,x-6*cos(d),y-6*sin(d),1.6,c,c);
        }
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
                    at=unlimited(i,l) ? new Point(a.x()+offset*43,a.y()-33)
                            : new Point(l.center().x()+(int)round(l.radius()*sin(theta)),
                                    l.center().y()-(int)round(l.radius()*cos(theta)));
                } else {
                    at=new Point((a.x()+b.x())/2-(int)round(sin(angle)*offset*21),
                            (a.y()+b.y())/2+(int)round(cos(angle)*offset*21));
                }
                tries++;
            } while (tries<12 && (occupied(at) || (l.area() && !unlimited(i,l) &&
                    (at.x()-21<worldX(LEFT) || at.x()+21>worldX(RIGHT)
                            || at.y()-9<worldY(TOP) || at.y()+9>worldY(bottom)))));

            badges.put(i,at);
        }
    }
    private boolean occupied(Point at) {
        for (var p : plan.cards().values()) if (near(p,at.x(),at.y(),W+21,H+9)) return true;
        for (var p : badges.values()) if (near(p,at.x(),at.y(),41,17)) return true;
        return false;
    }

    private void arrow(GuiGraphics g,int i,Link l) {
        Point a=plan.cards().get(l.source()), b=plan.cards().get(l.target()), mid=badges.get(i);
        int c=color(i);
        double d=atan2(b.y()-mid.y(),b.x()-mid.x());
        double r=min(W/abs(cos(d)),H/abs(sin(d)))+4;
        double tx=b.x()-r*cos(d), ty=b.y()-r*sin(d);
        double start=atan2(mid.y()-a.y(),mid.x()-a.x());
        double inset=min(W/abs(cos(start)),H/abs(sin(start)));
        double x=a.x()+inset*cos(start),y=a.y()+inset*sin(start);
        boolean live=result.shares().get(i).funded()>0;
        PanelStyle.stroke(g,x,y,mid.x(),mid.y(),1.1,c,tint(c,165));
        PanelStyle.stroke(g,mid.x(),mid.y(),tx,ty,1.25,tint(c,165),c);
        if (live && (i<64 || i==active)) {
            double t=(time+i*.17)%1;
            if (t<.5) spark(g,x,y,mid.x(),mid.y(),2*t,c);
            else spark(g,mid.x(),mid.y(),tx,ty,2*t-1,c);
        }
        tip(g,tx,ty,d,c);
    }

    private static void spark(GuiGraphics g,double x,double y,double a,double b,double t,int c) {
        double px=x+(a-x)*t,py=y+(b-y)*t;
        double tail=max(0,t-.22);
        PanelStyle.stroke(g,x+(a-x)*tail,y+(b-y)*tail,px,py,2,tint(c,0),c);
        PanelStyle.glow(g,px,py,8,8,tint(c,140));
        PanelStyle.jewel(g,px,py,1.5,LIGHT);
    }

    /** 无限压制只以来源卡片为波源。按固定速度传播到最远可见角落，平移时不会跳相位。 */
    private void infiniteWaves(GuiGraphics g, int i, Link l, Point source, int c) {
        if (i>=24 && i!=active) return;
        int x=source.x(), y=source.y();
        boolean live=result.shares().get(i).funded()>0;
        double extent=hypot(max(abs(worldX(LEFT)-x),abs(worldX(RIGHT)-x)),
                max(abs(worldY(TOP)-y),abs(worldY(bottom)-y)));
        double spacing=140/zoom;
        double phase=(time+(l.source().hashCode()&255)/256d)%1;
        PanelStyle.glow(g,x,y,86,54,tint(c,live?65:24));
        if (!live && active!=i) return;
        // 拖动画布后波源可能远在视口外，直接跳到与视口相交的第一道波。
        double near=hypot(x-clamp(x,worldX(LEFT),worldX(RIGHT)), y-clamp(y,worldY(TOP),worldY(bottom)));
        double first=phase*spacing;
        first+=max(0,ceil((near-24/zoom-first)/spacing))*spacing;
        for (double r=first; r<extent+24/zoom; r+=spacing) {
            double fade=min(1,r/54)*min(1,320/(max(1,r)*zoom));
            PanelStyle.wave(g,x,y,r,20/zoom,tint(c,(int)((i==active?72:42)*fade)));
        }
    }

    private void circle(GuiGraphics g,int i,Link l) {
        Point a=plan.cards().get(l.source());
        int c=color(i);
        if (unlimited(i,l)) {
            infiniteWaves(g,i,l,a,c);
            return;
        }
        int x=l.center().x(),y=l.center().y(),extent=l.radius();
        boolean live=result.shares().get(i).funded()>0;
        PanelStyle.stroke(g,a.x(),a.y(),x,y,1.15,c,tint(c,150));
        ring(g,x,y,extent,i==active?1.6:.9,tint(c,i==active?245:174));
        PanelStyle.jewel(g,x+extent,y,4,i==active?LIGHT:c);
        PanelStyle.jewel(g,x+extent,y,2,PanelStyle.BASE);
        PanelStyle.jewel(g,x,y,3,c);
        if (!live || (i>=24 && i!=active)) return;
        double t=(time+(l.source().hashCode()&255)/256d)%1;
        PanelStyle.glow(g,x,y,extent,extent,tint(c,i==active?54:26));
        if (t<.28) spark(g,a.x(),a.y(),x,y,t/.28,c);
        t=(t+.72)%1;
        // 仅沿结算命中的方向发送光点，圈外途经的卡片不发光。
        if (i==active || i<8) {
            for (var entry:plan.cards().entrySet()) {
                var target=entry.getValue();
                if (!l.includes(entry.getKey(),target)) continue;
                PanelStyle.stroke(g,x,y,target.x(),target.y(),.7,tint(c,18),tint(c,90));
                spark(g,x,y,target.x(),target.y(),t,c);
            }
        }
        for (int wave=0;wave<2;wave++) {
            double u=(t+.5*wave)%1;
            int alpha=(int)((i==active?148:96)*sin(PI*u));
            ring(g,x,y,extent*u,3/zoom,tint(c,alpha/6));
            ring(g,x,y,extent*u,.85/zoom,tint(c,alpha));
        }
    }

    private void ring(GuiGraphics g,int x,int y,double r,double width,int color) {
        int steps=clamp((int)(r*zoom*.68),28,116);
        double cos=cos(2*PI/steps),sin=sin(2*PI/steps);
        double dx=r,dy=0;
        for(int j=0;j<steps;j++){
            double nx=cos*dx-sin*dy,ny=sin*dx+cos*dy;
            PanelStyle.stroke(g,x+dx,y+dy,x+nx,y+ny,width,color,color);
            dx=nx;dy=ny;
        }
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
    // 右侧操作行随画布底边移动，展开方案时给提示文字留出一行。
    private int actionY() { return min(285,bottom-3); }

    private void button(GuiGraphics g,int x,int y,int w,String text,boolean on) {
        boolean hover=mx>=x && mx<x+w && my>=y && my<y+18;
        PanelStyle.button(g,x,y,w,18,on,hover);
        centered(g,text,x+w/2,y+5,w-5,on?LIGHT:INK);
    }
    /** 自动方案只在应用时发送一次。预览期间用原画布的卡片命中、连线、配色和压制度。 */
    private void openPreview() {
        select(-1);
        selected=null;
        pending=null;
        lastHit=null;
        showDaily=false;
        var choices=strengths.keySet().stream().filter(id -> strengths.get(id)>0).toList();
        preview=new Preview(plan,Map.copyOf(strengths),choices,zoom,panX,panY);
        if (budget.getValue().isBlank() || budget.getValue().equals(".")) setAmount(budget,AutoBalance.DEFAULT_BUDGET);
        generatePreview();
    }

    private void generatePreview() {
        plan=AutoBalance.generate(preview.values(),entered(budget),selected);
        fit();
    }

    // 各来源采用相同预算，滑动时只需缩放普通端点，复用日常分配和箭头标签的位置。
    private void updateBudget() {
        if (entered(budget)>100) setAmount(budget,100);
        boolean reuseRoutes=routed==plan;
        plan=AutoBalance.withBudget(plan,entered(budget));
        if (reuseRoutes) routed=plan;
    }

    private void closePreview(boolean apply) {
        if (apply && preview.choices().size()<2) return;
        if (apply) {
            if (!plan.equals(preview.original())) save();
        } else {
            plan=preview.original();
            panX=preview.panX();
            panY=preview.panY();
            zoom=preview.zoom();
        }
        preview=null;
        selected=null;
        evaluated=null;
        routed=null;
        badges.clear();
        drag=Drag.NONE;
        blur();
    }

    private void autoInspector(GuiGraphics g) {
        PanelStyle.pane(g,447,30,148,bottom-11);
        centered(g,tr("preview"),521,41,128,LIGHT);
        PanelStyle.stroke(g,456,55,586,55,1,tint(GOLD,45),GOLD);
        label(g,tr("budget"),457,68,63,INK);
        PanelStyle.field(g,budget,(int)mx,(int)my,0);
        label(g,"%",574,68,12,GOLD);
        int pos=(int)round(knob(entered(budget),100));
        g.fill(460,92,580,95,TRACK);
        if (pos>460) g.fill(460,92,pos,95,GOLD);
        PanelStyle.glow(g,pos,93,10,10,tint(GOLD,105));
        PanelStyle.jewel(g,pos,93,5,LIGHT);
        PanelStyle.jewel(g,pos,93,2,BASE);
        centered(g,tr("reserve",num(100-entered(budget))),521,106,130,DIM);
        centered(g,tr("focus"),521,128,130,GOLD);
        button(g,453,142,18,"<",false);
        button(g,571,142,18,">",false);
        centered(g,selected==null?tr("balanced"):name(selected),521,147,94,
                selected==null?INK:PanelStyle.accent(selected));
        centered(g,selected==null?tr("equalize"):tr("priority",AutoBalance.PRIORITY),521,168,134,DIM);
        button(g,457,187,61,tr("normal"),!showDaily);
        button(g,521,187,62,tr("daily"),showDaily);
        if (preview.choices().size()<2) {
            centered(g,tr("insufficient"),521,230,134,RED);
        } else {
            double mean=0, low=1;
            for (var id:preview.choices()) {
                double ratio=result.suppression(id);
                mean+=ratio;
                low=min(low,ratio);
            }
            centered(g,tr("average",num(100*mean/preview.choices().size())),521,218,131,INK);
            centered(g,tr(selected==null?"minimum":"focused",num(100*(selected==null?low:result.suppression(selected)))),
                    521,234,131,LIGHT);
            centered(g,tr("replace",plan.links().size()),521,actionY()-20,132,DIM);
            button(g,457,actionY(),61,tr("apply"),true);
        }
        button(g,521,actionY(),62,tr("cancel"),false);
    }

    private void autoSlide(double x) {
        setAmount(budget,round(clamp((x-460)/120,0,1)*100));
        updateBudget();
    }

    private boolean previewClick(double x,double y,int button) {
        if (canvas(x,y)) {
            var id=card(worldX(x),worldY(y));
            if (button==0 && id!=null && preview.choices().contains(id)) {
                selected=id.equals(selected)?null:id;
                generatePreview();
            } else if (button==2 || button==0 && id==null) {
                drag=Drag.PAN;
                startX=x-panX;
                startY=y-panY;
            }
        } else if (button==0 && x>=453 && x<589) {
            if (budget.mouseClicked(x,y,0)) {
                budget.setFocused(true);
                budget.setCursorPosition(0);
                budget.setHighlightPos(budget.getValue().length());
            } else if (y>=84 && y<=102) {
                drag=Drag.AUTO;
                autoSlide(x);
            } else if (y>=142 && y<160) {
                var ids=preview.choices();
                int current=selected==null?0:ids.indexOf(selected)+1;
                int index=x>=471 && x<571?0:floorMod(current+(x<471?-1:1),ids.size()+1);
                selected=index==0?null:ids.get(index-1);
                generatePreview();
            } else if (y>=187 && y<205) {
                showDaily=x>=520;
                evaluated=null;
            } else if (y>=actionY() && y<actionY()+18) closePreview(x<520);
        }
        return true;
    }

    private void inspector(GuiGraphics g) {
        PanelStyle.pane(g,447,30,148,bottom-11);
        button(g,453,35,20,"<",false);
        button(g,569,35,20,">",false);
        centered(g,tr("links",active+1,plan.links().size()),521,40,92,INK);
        if (active<0) {
            if (selected!=null) {
                centered(g,name(selected),521,73,126,PanelStyle.accent(selected));
                label(g,tr("value",num(strengths.get(selected))),457,95,128,INK);
                label(g,tr("spent",num(result.spent().getOrDefault(selected,0d))),457,111,128,LIGHT);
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
        centered(g,name(l.source()),521,63,128,PanelStyle.accent(l.source()));
        centered(g,"→ "+(l.area()?tr("targets",share.count()):name(l.target())),521,79,128,l.area()?GOLD:PanelStyle.accent(l.target()));
        centered(g,tr("available",num(result.remaining(l.source()))),521,93,130,DIM);
        centered(g,tr("funded",num(share.funded())),521,105,130,color(active));
        button(g,457,120,61,tr("percent"),percent);
        button(g,521,120,62,tr("fixed"),!percent);
        centered(g,tr("normal"),487,141,60,GOLD);
        centered(g,tr("daily"),552,141,60,GOLD);
        PanelStyle.field(g,amount,(int)mx,(int)my,0);
        PanelStyle.field(g,daily,(int)mx,(int)my,0);
        double limit=maximum(percent);
        double first=knob(entered(amount),limit), second=knob(entered(daily),limit);
        int low=(int)round(min(first,second)), high=(int)round(max(first,second));
        int accent=PanelStyle.accent(l.source());
        g.fill(460,181,580,184,TRACK);
        if (low>460) g.fill(460,181,low,184,accent);
        if (high>low) {
            g.fill(low,181,high,184,tint(accent,90));
            int live=(int)round(low+(high-low)*recovery.progress(l.source(),evaluatedAt));
            if (live>low) g.fill(low,181,live,184,tint(accent,180));
            if (live>low+4 && live<high-4) g.fill(live,179,live+1,186,LIGHT);
        }
        handle(g,low,limit);
        if (high!=low) handle(g,high,limit);
        centered(g,tr("limit",num(limit)+(percent?"%":"")),521,192,126,DIM);
        if (l.area()) {
            button(g,457,205,61,tr("radius"),!infinite);
            button(g,521,205,62,tr("infinite"),infinite);
            if (!infinite) PanelStyle.field(g,radius,(int)mx,(int)my,0);
            else centered(g,tr("wave",name(l.source())),521,233,126,PanelStyle.accent(l.source()));
            label(g,tr("each",num(share.each())),457,251,128,DIM);
        }
        String state=invalid?"invalid":share.insufficient()?"short":share.count()==0?"vacant":"order";
        centered(g,tr(state),521,actionY()-11,134,invalid?RED:DIM);
        button(g,457,actionY(),61,tr("apply"),true);
        button(g,521,actionY(),62,tr("delete"),false);
    }

    private void handle(GuiGraphics g,int x,double limit) {
        boolean hover=abs(mx-x)<=6 && abs(my-182)<=8;
        PanelStyle.glow(g,x,182,10,10,tint(GOLD,hover?135:95));
        PanelStyle.jewel(g,x,182,5,limit==0?DIM:hover?LIGHT:GOLD);
        PanelStyle.jewel(g,x,182,2,BASE);
    }

    private static double knob(double value,double limit) {
        return 460+120*(limit>0?min(1,value/limit):0);
    }

    private double maximum(boolean relative) {
        return plan.maximum(active,relative,evaluated==plan?result:plan.evaluate(strengths));
    }

    private static double entered(EditBox field) {
        String value=field.getValue();
        return value.isEmpty() || value.equals(".") ? 0 : Double.parseDouble(value);
    }

    private static void setAmount(EditBox field,double value) {
        field.setValue(BigDecimal.valueOf(value).setScale(8,java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString());
    }

    private void enforceLimit() {
        if (active<0) return;
        EditBox box=amount.isFocused()?amount:daily.isFocused()?daily:null;
        if (box==null) return;
        double max=maximum(percent);
        if (entered(box)>max) setAmount(box,max);
    }

    private void changeMode(boolean relative) {
        if (percent==relative) return;
        var source=plan.links().get(active).source();
        double total=strengths.getOrDefault(source,0d);
        percent=relative;
        double limit=maximum(relative);
        for (EditBox box:List.of(amount,daily)) {
            double value=relative ? (total>0?entered(box)/total*100:BalancePlan.DEFAULT_PERCENT) : total*(entered(box)/100);
            setAmount(box,min(limit,value));
        }
    }

    private void beginSlide(double x) {
        double limit=maximum(percent);
        if (limit<=0) return;
        double a=entered(amount), b=entered(daily);
        double left=knob(a,limit), right=knob(b,limit);
        boolean grabFirst=abs(x-left)<=abs(x-right);
        // 整次拖动固定另一个数值，穿过它或从重合处拖开均不换手。
        anchor=min(limit,grabFirst?b:a);
        grabOffset=x-(grabFirst?left:right);
        beforeDrag=plan;
        drag=Drag.BUDGET;
        if (abs(grabOffset)>5) {
            grabOffset=0;
            slide(x);
        }
    }

    private void slide(double x) {
        double limit=maximum(percent);
        double progress=clamp((x-grabOffset-460)/120,0,1);
        double value=limit*progress;
        if (progress<1 && limit>=10 && limit<1e14) value=min(limit,round(value*10)/10d);
        double other=min(limit,anchor);
        if (abs(x-grabOffset-knob(other,limit))<1.5 && progress>0 && progress<1) value=other;
        var link=plan.links().get(active).budget(percent,value,other);
        setAmount(amount,link.amount());
        setAmount(daily,link.daily());
        replace(link);
        invalid=false;
    }

    private void blur() {
        if (preview!=null && (budget.getValue().isEmpty() || budget.getValue().equals("."))) {
            setAmount(budget,AutoBalance.DEFAULT_BUDGET);
            updateBudget();
        }
        amount.setFocused(false);
        daily.setFocused(false);
        radius.setFocused(false);
        budget.setFocused(false);
    }
    private void select(int index) {
        if (active>=0 && infinite) routed=null;
        active=index;
        invalid=false;
        blur();
        if (active<0) return;
        var l=plan.links().get(active);
        selected=l.source();
        percent=l.percent();
        infinite=l.radius()==0;
        setAmount(amount,l.amount());
        setAmount(daily,l.daily());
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
            double limit=maximum(percent);
            Link l=old.budget(percent,min(limit,entered(amount)),min(limit,entered(daily))).geometry(old.area() && (r==0 || old.radius()==0) ? plan.cards().get(old.source()) : old.center(),r);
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
        else if (daily.mouseClicked(x,y,0)) daily.setFocused(true);
        else if (area && !infinite && radius.mouseClicked(x,y,0)) radius.setFocused(true);
        else if (y>=120 && y<138) changeMode(x<520);
        else if (x>=454 && x<=586 && y>=173 && y<=191) beginSlide(x);
        else if (area && y>=205 && y<223) { infinite=x>=520; routed=null; }
        else if (y>=actionY() && y<actionY()+18 && x>=457 && x<583) {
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
        if (drag!=Drag.NONE || waiting()) return true;
        if (!collapsed && (dialog!=null || y<30)) return preview==null && profileClick(x,y,button);
        if (button==0) for (Tool tool:Tool.values()) {
            if (!tool.hit(x,y)) continue;
            pending=null;
            switch (tool) {
                case ARROW, AREA -> { if (preview==null) circles=tool==Tool.AREA; }
                case AUTO -> { if (preview==null) openPreview(); else closePreview(false); }
                case FIT -> fit();
            }
            return true;
        }
        if (preview!=null) return previewClick(x,y,button);
        if (button==0 && x>=447 && y>=30) {
            pending=null;
            return inspectorClick(x,y);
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
            for (var e:badges.entrySet()) if (near(e.getValue(),a,b,plan.links().get(e.getKey()).area()?20:14,8)) {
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
                if (!l.area() || unlimited(i,l)) continue;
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
            case AUTO -> autoSlide(x);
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
        if (preview==null && drag!=Drag.PAN && !plan.equals(beforeDrag)) save();
        drag=Drag.NONE;
        return true;
    }
    boolean mouseScrolled(double x,double y,double delta) {
        if (!canvas(x,y) || drag!=Drag.NONE || dialog!=null || waiting()) return false;
        double a=worldX(x),b=worldY(y);
        zoom=clamp(zoom*pow(1.16,delta),.12,3);
        panX=x-LEFT-a*zoom; panY=y-TOP-b*zoom;
        return true;
    }

    boolean keyPressed(int key,int scan,int mods) {
        if (dialog!=null) {
            if (key==GLFW.GLFW_KEY_ESCAPE) dismissDialog();
            else if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) manage(dialog,0);
            else if (dialog==Action.RENAME) profileName.keyPressed(key,scan,mods);
            return true;
        }
        if (waiting()) return false;
        if (preview!=null) {
            if (key==GLFW.GLFW_KEY_ESCAPE) { closePreview(false); return true; }
            if (budget.isFocused()) {
                if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) blur();
                else if (budget.keyPressed(key,scan,mods)) updateBudget();
                return true;
            }
            return false;
        }
        if (key==GLFW.GLFW_KEY_ESCAPE && (pending!=null || drag!=Drag.NONE || active>=0)) {
            cancelDrag();
            select(-1);
            return true;
        }
        if (drag==Drag.BUDGET) return true;
        if (active<0) return false;
        if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) { apply(); return true; }
        for (EditBox box:List.of(amount,daily,radius)) if (box.isFocused()) {
            box.keyPressed(key,scan,mods);
            enforceLimit();
            return true;
        }
        if (key==GLFW.GLFW_KEY_DELETE) { delete(); return true; }
        return false;
    }
    boolean charTyped(char c,int mods) {
        if (dialog!=null) {
            if (dialog==Action.RENAME) profileName.charTyped(c,mods);
            return true;
        }
        if (preview!=null) {
            if (budget.isFocused() && budget.charTyped(c,mods)) updateBudget();
            return budget.isFocused();
        }
        if ((amount.isFocused() && amount.charTyped(c,mods)) || (daily.isFocused() && daily.charTyped(c,mods))) {
            enforceLimit();
            return true;
        }
        return radius.isFocused() && radius.charTyped(c,mods);
    }
    void cancelDrag() {
        dismissDialog();
        if (preview!=null) closePreview(false);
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
