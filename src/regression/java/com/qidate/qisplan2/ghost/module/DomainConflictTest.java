package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.domain.GhostDomainConflict;
import com.qidate.qisplan2.ghost.domain.GhostDomainInfluenceScope;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainSettings;
import com.qidate.qisplan2.ghost.module.implementation.eye.GhostEyeModule;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import java.util.List;
import java.util.UUID;

/** 覆盖真实空间求解，不用模拟算法副本作为预期值。 */
public final class DomainConflictTest {
    private DomainConflictTest() {}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static GhostDomainConflict.Node node(int id,double x,double radius,double strength){
        return new GhostDomainConflict.Node(new UUID(0,id),new Vec3(x,0,0),radius,strength,1);
    }
    /** 检查声明默认值、嵌套挖空、交界分摊、可恢复压制和顺序无关性。 */
    public static void run() {
        for(int group=0;group<4;group++){
            check(GhostDomainSettings.DEFAULT.enter().allows(group,"Alex","minecraft:pig"),"新实例默认允许进入");
            check(!GhostDomainSettings.DEFAULT.leave().allows(group,"Alex","minecraft:pig"),"新实例默认禁止离开");
        }
        for(var module:GhostModuleRegistry.getAll())module.domainDefinition().ifPresent(definition ->
            check(definition.layered()==module.getId().equals(GhostEyeModule.ID),"只有鬼眼显式分层"));
        var mist=node(10,0,80,800);
        var one=node(11,2,80,100);
        var two=node(11,2,80,300);
        var three=node(11,2,80,900);
        var four=node(11,2,80,2700);
        var five=node(11,2,80,8100);
        var second=GhostDomainConflict.solve(List.of(mist,two));
        var third=GhostDomainConflict.solve(List.of(mist,three));
        var fourth=GhostDomainConflict.solve(List.of(mist,four));
        check(GhostDomainConflict.solve(List.of(mist,one)).radius(one.id())==0,"三级鬼雾压爆一级鬼眼");
        check(second.duels(two.id()).getFirst().outcome()==GhostDomainConflict.Outcome.SHRUNK
                && second.duels(mist.id()).getFirst().outcome()==GhostDomainConflict.Outcome.SHRINKING,"对抗双方视角");
        check(third.duels(three.id()).getFirst().outcome()==GhostDomainConflict.Outcome.INVADING
                && third.duels(mist.id()).getFirst().outcome()==GhostDomainConflict.Outcome.INVADED
                && third.core(mist.id())==40 && third.core(three.id())==0,"核心和入侵明细");
        check(second.radius(two.id())>0 && second.radius(two.id())<=80./3 && second.owns(two.id(),two.center())
                && !second.owns(mist.id(),two.center()),"二级鬼眼能在三级鬼雾里留住小域");
        check(third.radius(mist.id())==80 && third.radius(three.id())==80 && third.owns(mist.id(),Vec3.ZERO)
                && !third.owns(three.id(),Vec3.ZERO) && third.owns(three.id(),new Vec3(60,0,0))
                && !third.owns(mist.id(),new Vec3(60,0,0)) && third.owns(mist.id(),new Vec3(-79,0,0)),
                "同级强方侵入，弱方保留核心和未重叠部分");
        check(fourth.radius(mist.id())>0 && fourth.radius(mist.id())<=80./3 && fourth.owns(mist.id(),Vec3.ZERO)
                && !fourth.owns(mist.id(),new Vec3(30,0,0)) && third.owns(mist.id(),new Vec3(30,0,0)),
                "升四级只会进一步缩小鬼雾");
        check(GhostDomainConflict.solve(List.of(mist,five)).radius(mist.id())==0,"五级鬼眼压爆三级鬼雾");
        check(!second.permitsSource(mist.id(),two.source(),two.center()) && third.permitsSource(three.id(),mist.source(),mist.center()),
                "通行使用与对抗一致的等级");
        check(GhostDomainConflict.crushes(8101,2700) && !GhostDomainConflict.crushes(24301,2701)
                && GhostDomainConflict.crushes(24309,2701),"六级用等级，七级起按九倍压爆");
        var outer=node(1,0,200,250);var inner=node(2,80,64,100);
        var nested=GhostDomainConflict.solve(List.of(outer,inner));
        check(nested.radius(inner.id())<=64./3,"差一级时弱方半径至多保留三分之一");
        check(nested.owns(inner.id(),inner.center())&&!nested.owns(outer.id(),inner.center()),"内域领地排除外域");
        check(nested.crossings(outer.id(),inner.center(),new Vec3(84,0,0))==0,"内域边缘不触发外域禁出");
        check(nested.crossings(outer.id(),new Vec3(-250,0,0),new Vec3(250,0,0))==3,"高速穿过完整外边界检测双向");
        var suppressed=GhostDomainConflict.solve(List.of(node(1,0,200,900),inner));
        check(suppressed.radius(inner.id())==0,"强度达9倍且源头进入时完全压制");
        check(GhostDomainConflict.solve(List.of(inner)).radius(inner.id())==64,"独立求解不污染原始范围");
        var high=node(2,80,64,1001);
        check(GhostDomainConflict.solve(List.of(outer,high)).radius(high.id())==64,"强势内域不收缩");
        var a=node(1,0,10,100);var b=node(2,15,10,100);
        var shared=GhostDomainConflict.solve(List.of(a,b));Vec3 intersection=new Vec3(7.5,0,0);
        check(shared.weight(a.id(),intersection)==.5&&shared.weight(b.id(),intersection)==.5,"等强交界双方按强度分摊");
        check(shared.weight(a.id(),Vec3.ZERO)==1,"非交界强度保持完整");
        var below=GhostDomainConflict.solve(List.of(node(1,0,200,300),inner));
        check(below.radius(inner.id())>0,"只差一级时仍有内域");
        var wide = node(4, 0, 120, 100);
        var narrow = node(5, 0, 80, 300);
        var reduced = GhostDomainConflict.solve(List.of(wide, narrow));
        check(reduced.radius(wide.id()) == 40 && reduced.owns(wide.id(), Vec3.ZERO), "较大弱域缩至强域内部仍保留领地");
        var peer=node(2,15,10,99);
        var near=GhostDomainConflict.solve(List.of(a,peer));
        check(near.radius(a.id())==10 && !near.owns(peer.id(),intersection) && near.owns(a.id(),intersection),"同级不缩小，较强方侵入交界");
        check(near.permitsSource(peer.id(),a.source(),a.center()) && near.permitsSource(a.id(),peer.source(),peer.center())
                && !near.permitsSource(peer.id(),UUID.randomUUID(),a.center()),"相近强度双方通行，过路者不豁免");
        check(!reduced.permitsSource(narrow.id(),wide.source(),wide.center()),"三倍时弱方不再自由通行");
        check(nested.coveringStrength(inner.source(),null,inner.center())==250,"开域预判排除同源");
        var gradeFive=node(31,0,80,8100);
        check(GhostDomainConflict.solve(List.of(gradeFive,node(32,2,80,20000))).radius(gradeFive.id())<=80./3,
                "六级压五级，无需三倍");
        check(GhostDomainConflict.solve(List.of(node(31,0,80,8101),node(32,2,80,24301))).radius(gradeFive.id())==80,
                "七级开始按纯强度，不足三倍不缩小");
        var shrunken=GhostDomainConflict.solve(List.of(node(1,0,80,2700),node(2,60,90,900),node(3,100,10,100)));
        check(shrunken.radius(new UUID(0,3))>0,"中间域有效范围外不能压爆源头");
        var higher=node(2,15,10,300);var edge=GhostDomainConflict.solve(List.of(a,higher));
        check(!edge.duels(a.id()).getFirst().stillOverlaps(),"收缩后分离仍显示压缩原因");
        check(Math.abs(edge.radius(a.id())-10.0/3)<1e-9,"外部弱势范围缩小");
        var reversed=GhostDomainConflict.solve(List.of(higher,a));
        check(edge.radius(a.id())==reversed.radius(a.id()),"交换输入顺序不改变结果");
        var gap=GhostDomainConflict.solve(List.of(a,node(2,15,10,2700)));
        check(gap.radius(a.id())>0&&!gap.owns(a.id(),intersection)&&gap.owns(a.id(),Vec3.ZERO),"源头未被覆盖时保留弱方");
        var separate=GhostDomainConflict.solve(List.of(a,node(2,30,10,300)));
        check(separate.radius(a.id())==10,"无交集保留原始范围");
        var top=node(3,80,10,8100);var mid=node(2,80,100,300);var low=node(1,0,10,100);
        check(GhostDomainConflict.solve(List.of(top,mid,low)).radius(low.id())==10,"完全压制的中间域不能压制第三域");
        // 同一来源的多模块只共享豁免，不合并范围或强度。
        UUID source=new UUID(1,1);
        var ownOuter=new GhostDomainConflict.Node(new UUID(0,11),Vec3.ZERO,200,1000,1,source);
        var ownInner=new GhostDomainConflict.Node(new UUID(0,12),new Vec3(80,0,0),64,100,1,source);
        var ownNested=GhostDomainConflict.solve(List.of(ownOuter,ownInner));
        check(ownNested.duels(ownInner.id()).isEmpty(),"同源不列入对抗明细");
        check(ownNested.radius(ownInner.id())==64&&ownNested.radius(ownOuter.id())==200,"同源嵌套即使相强度达9倍以上也不压制");
        check(!ownNested.cuts(ownOuter.id(),ownInner.id())&&!ownNested.cuts(ownInner.id(),ownOuter.id()),"同源不互相挖空领地");
        check(ownNested.owns(ownOuter.id(),ownInner.center())&&ownNested.owns(ownInner.id(),ownInner.center()),"同源覆盖双方同时生效");
        var ownA=new GhostDomainConflict.Node(a.id(),a.center(),10,100,1,source);
        var ownB=new GhostDomainConflict.Node(b.id(),b.center(),10,100,1,source);
        var ownEdge=GhostDomainConflict.solve(List.of(ownA,ownB));
        check(ownEdge.weight(ownA.id(),intersection)==1&&ownEdge.weight(ownB.id(),intersection)==1,"同源等强不分摊强度");
        var ownHigher=new GhostDomainConflict.Node(higher.id(),higher.center(),10,300,1,source);
        var ownUnequal=GhostDomainConflict.solve(List.of(ownA,ownHigher));
        check(ownUnequal.radius(ownA.id())==10&&!ownUnequal.cuts(ownA.id(),ownHigher.id()),"同源不等强交界不收缩或覆盖");
        var enemy=new GhostDomainConflict.Node(new UUID(0,3),new Vec3(7.5,0,8),9,100,1);
        var mixed=GhostDomainConflict.solve(List.of(ownA,ownB,enemy));
        check(mixed.weight(ownA.id(),intersection)==.5&&mixed.weight(ownB.id(),intersection)==.5,"同源仍分别与外来源分摊，不互相削弱");
        var hostile=node(4,80,200,2700);
        check(GhostDomainConflict.solve(List.of(ownInner,hostile)).radius(ownInner.id())==0,"不同来源继续执行完全压制");
        // 隔绝区域裁剪的是实际领地，而非仅改变最终画面。
        var roomId=new UUID(1,1);
        var room=List.of(new AABB(-2,-2,-2,2,2,2));
        var trapped=node(21,0,100,1000).inIsolation(roomId,room);
        var outside=node(22,10,100,10).inIsolation(null,room);
        var isolated=GhostDomainConflict.solve(List.of(trapped,outside));
        check(isolated.duels(trapped.id()).isEmpty(),"隔绝对手不列入明细");
        check(isolated.radius(outside.id())==100 && isolated.radius(trapped.id())==100,
                "区内强势鬼域不能压制区外鬼域");
        check(!isolated.cuts(outside.id(),trapped.id())&&!isolated.cuts(trapped.id(),outside.id()),
                "隔绝区内外不能互相挖除领地");
        check(isolated.crossings(trapped.id(),Vec3.ZERO,new Vec3(3,0,0))==2,"离开隔绝区就是离开受限鬼域");
        check(isolated.crossings(trapped.id(),new Vec3(3,0,0),Vec3.ZERO)==1,"进入隔绝区就是进入受限鬼域");
        check(isolated.crossings(trapped.id(),new Vec3(-3,0,0),new Vec3(3,0,0))==3,"高速穿过隔绝区必须检查双向权限");
        check(isolated.crossings(trapped.id(),new Vec3(90,0,0),new Vec3(110,0,0))==0,"区外原始半径不应制造虚假边界");
        check(!isolated.owns(trapped.id(),new Vec3(3,0,0))&&!isolated.owns(outside.id(),Vec3.ZERO),"实际能力覆盖也必须裁剪");
        check(isolated.crossings(outside.id(),Vec3.ZERO,new Vec3(3,0,0))==1,"从隔绝空洞走向外界属于进入区外鬼域");
        var highOutside=node(22,10,100,1000).inIsolation(null,room);
        var lowInside=node(21,0,100,10).inIsolation(roomId,room);
        check(GhostDomainConflict.solve(List.of(highOutside,lowInside)).radius(lowInside.id())==100,
                "区外强势鬼域也不能穿过隔绝压制区内");
        var segmented=node(23,0,100,10).inIsolation(roomId,List.of(
                new AABB(-2,-2,-2,0,2,2),new AABB(0,-2,-2,2,2,2)));
        check(GhostDomainConflict.solve(List.of(segmented)).crossings(segmented.id(),new Vec3(-1,0,0),new Vec3(1,0,0))==0,
                "隔绝区域分解长方体的内部拼接面不是进出边界");
        var sameGradeOutside=node(22,10,100,1000).inIsolation(null,room);
        var weights=GhostDomainConflict.solve(List.of(trapped,sameGradeOutside));
        check(weights.weight(trapped.id(),Vec3.ZERO)==1 && weights.weight(sameGradeOutside.id(),new Vec3(3,0,0))==1,
                "等强鬼域不能跨隔绝空间分摊强度");
        check(GhostDomainConflict.solve(List.of(node(21,0,100,1000),node(22,10,100,10))).radius(outside.id())==0,
                "隔绝失效并撤销空间裁剪后正常恢复对抗");
        Runnable[] deferred={null};GhostDomainInfluenceScope.run(.25,()->deferred[0]=GhostDomainInfluenceScope.capture(
            ()->check(GhostDomainInfluenceScope.weight()==.25,"延迟事实保持本次倍率")));
        deferred[0].run();check(GhostDomainInfluenceScope.weight()==1,"作用域退出恢复倍率");
        System.out.println("Domain conflict geometry, overlap reduction, defaults, layering and deferred weight checks passed");
    }
}
