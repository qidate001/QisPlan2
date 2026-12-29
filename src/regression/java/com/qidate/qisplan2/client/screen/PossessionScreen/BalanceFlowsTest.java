package com.qidate.qisplan2.client.screen.PossessionScreen;

import com.qidate.qisplan2.ghost.possession.manager.BalancePlan;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan.Link;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan.Point;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/** 验证配平显示投影，独立于图形上下文。 */
public final class BalanceFlowsTest {
    private BalanceFlowsTest() {}

    public static void run() {
        var eye=ResourceLocation.parse("test:eye");
        var mist=ResourceLocation.parse("test:mist");
        var fire=ResourceLocation.parse("test:fire");
        var origin=new Point(0,0);
        var positions=Map.of(eye,origin,mist,new Point(3,4),fire,new Point(20,20));
        var strengths=Map.of(eye,100d,mist,100d,fire,800d);
        var arrow=new Link(eye,mist,false,20,origin,0);
        checkFit(eye,mist,fire,arrow);
        var area=new Link(fire,fire,true,30,origin,5);
        var empty=new Link(mist,mist,true,100,new Point(40,40),1);
        var plan=new BalancePlan(positions,List.of(arrow,arrow,area,empty,arrow.budget(false,0)));
        var incoming=BalanceFlows.incoming(plan,plan.evaluate(strengths));
        if (!incoming.equals(Map.of(mist,Map.of(eye,40d,fire,120d),eye,Map.of(fire,120d))))
            throw new AssertionError("Overlapping area, boundary or duplicate flow");
        var unlimited=new BalancePlan(positions,List.of(area.geometry(origin,0),arrow.budget(true,0)));
        var all=BalanceFlows.incoming(unlimited,unlimited.evaluate(strengths));
        if (!all.equals(Map.of(eye,Map.of(fire,120d),mist,Map.of(fire,120d))))
            throw new AssertionError("Unlimited area or zero flow");
        var moved=new BalancePlan(positions,List.of(area.geometry(origin,4),arrow.budget(true,0)));
        if (!BalanceFlows.incoming(moved,moved.evaluate(strengths)).equals(Map.of(eye,Map.of(fire,240d))))
            throw new AssertionError("Changed radius left stale source");
    }

    /** 横向越界时仍按比例缩放，且卡片与边距的整体中心保持在画布中心。 */
    private static void checkFit(ResourceLocation a, ResourceLocation b, ResourceLocation c, Link arrow) {
        var d=ResourceLocation.parse("test:fourth");
        var four=BalancePlan.EMPTY.layout(List.of(a,b,c,d));
        var view=PossessionSuppressionRenderer.fitView(new BalancePlan(four.cards(),List.of(arrow)),245);
        if (differs(view.zoom(),389d/424) || differs(view.panX()+218*view.zoom(),194.5)
                || differs(view.panY()+75.5*view.zoom(),122.5))
            throw new AssertionError("Four-card fit: "+view);

        // 两张卡的左右边距和半宽合计 128。刚好放下、超宽 1、纵向受限分别验证。
        var origin=new Point(0,0);
        for (int dx : new int[]{148,261,262}) {
            var pair=new BalancePlan(Map.of(a,origin,b,new Point(dx,81)),List.of());
            double expected=dx==262?389d/390:1;
            if (differs(PossessionSuppressionRenderer.fitView(pair,245).zoom(),expected))
                throw new AssertionError("Fit at width "+(dx+128));
        }
        var tall=new BalancePlan(Map.of(a,origin,b,new Point(320,243),c,new Point(0,81),d,new Point(0,162)),List.of(arrow));
        if (differs(PossessionSuppressionRenderer.fitView(tall,245).zoom(),245d/323))
            throw new AssertionError("Height-limited four-card fit");
    }

    private static boolean differs(double actual,double expected) {
        return !(Math.abs(actual-expected)<1e-9);
    }
}
