package com.qidate.qisplan2.client.screen;

import com.qidate.qisplan2.network.GhostInteractionNetwork;
import com.qidate.qisplan2.client.screen.PossessionScreen.PanelStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** 仅有多个动作时弹出。关闭不执行默认选项，滚轮可查看长列表。 */
public final class GhostInteractionScreen extends Screen {
    private final GhostInteractionNetwork.Open menu;
    private int first;
    private int rows;
    private int top;
    private GhostInteractionScreen(GhostInteractionNetwork.Open menu) {
        super(Component.translatable("action.qisplan2.choose"));
        this.menu=menu;
    }
    public static void open(GhostInteractionNetwork.Open menu) {
        Minecraft.getInstance().setScreen(new GhostInteractionScreen(menu));
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected void init() {
        rows=Math.min(menu.actions().size(),Math.max(1,(height-70)/23));
        first=Math.clamp(first,0,menu.actions().size()-rows);
        top=(height-rows*23)/2;
        for(int row=0;row<rows;row++) {
            int index=first+row;
            var label=Component.translatable("action.qisplan2."+menu.actions().get(index));
            addRenderableWidget(new Button(width/2-86,top+row*23,172,20,label,b->{
                onClose();
                PacketDistributor.sendToServer(new GhostInteractionNetwork.Select(menu.token(),index));
            }, narration -> narration.get()) {
                @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
                    boolean focus=isHoveredOrFocused();
                    PanelStyle.button(g,getX(),getY(),getWidth(),getHeight(),false,focus);
                    g.drawCenteredString(font,getMessage(),getX()+getWidth()/2,getY()+6,focus?0xffffedbf:0xffd9bd82);
                }
            });
        }
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        first=Math.clamp(first-(int)Math.signum(dy),0,menu.actions().size()-rows);
        rebuildWidgets();
        return true;
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial) {
        super.render(g,x,y,partial);
        g.drawCenteredString(font,title,width/2,top-16,0xfff6dfad);
        if(rows<menu.actions().size()) g.drawCenteredString(font,(first+1)+" – "+(first+rows)+" / "+menu.actions().size(),
                width/2,top+rows*23+4,0xffd9c696);
    }
}
