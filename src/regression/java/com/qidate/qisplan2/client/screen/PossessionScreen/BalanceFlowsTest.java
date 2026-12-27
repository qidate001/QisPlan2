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
}
