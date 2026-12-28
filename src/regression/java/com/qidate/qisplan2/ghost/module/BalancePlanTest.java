package com.qidate.qisplan2.ghost.module;

import com.google.gson.JsonParser;
import com.qidate.qisplan2.network.GhostDebugNetwork;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import com.mojang.serialization.JsonOps;
import com.qidate.qisplan2.ghost.possession.manager.AutoBalance;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan;
import com.qidate.qisplan2.ghost.possession.manager.BalanceProfiles;
import com.qidate.qisplan2.ghost.possession.manager.BalanceProfiles.Action;
import com.qidate.qisplan2.network.payload.GhostSuppressionAllocationPayload;
import com.qidate.qisplan2.ghost.possession.manager.BalanceRecovery;
import com.qidate.qisplan2.ghost.possession.manager.BalanceRecovery.Event;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan.Link;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan.Point;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;
import java.util.Set;

final class BalancePlanTest {
    private static void check(boolean value) { if (!value) throw new AssertionError("balance plan"); }
    private static void close(double got, double want) {
        if (!(Math.abs(got-want)<1e-9)) throw new AssertionError(got+" != "+want);
    }

    /** 文本组件编解码依赖原版注册表，由已启动注册表的回归进程调用。 */
    static void debugStrengthRoundTrip(RegistryAccess registries) {
        var dimension = ResourceLocation.parse("minecraft:overworld");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),registries);
        try {
            String[] values = {"2147483647","2147483648","3000000000","∞"};
            var line = new GhostDebugNetwork.Line(false, GhostDebugNetwork.Tone.VALUE,
                    Component.translatable("hud.qisplan2.debug.strength", (Object[])values));
            var report = new GhostDebugNetwork.Report(1,dimension,1,List.of(line));
            GhostDebugNetwork.Report.CODEC.encode(buf,report);
            var decoded = GhostDebugNetwork.Report.CODEC.decode(buf).lines().getFirst().text();
            check(decoded.getContents() instanceof TranslatableContents text &&
                    java.util.Arrays.equals(values,text.getArgs()));
        } finally { buf.release(); }
    }

    /** 通过正式结算器校验自动方案，普通、日常和施放预判应使用同一预算。 */
    private static void automatic() {
        var a=ResourceLocation.parse("test:a");
        var b=ResourceLocation.parse("test:b");
        var c=ResourceLocation.parse("test:c");
        check(AutoBalance.generate(Map.of(a,10d,b,0d),60,null).links().isEmpty());
        var equal=Map.of(a,100d,b,100d,c,100d);
        var balanced=AutoBalance.generate(equal,60,null);
        check(balanced.links().size()==3);
        for (var id:equal.keySet()) {
            close(balanced.evaluate(equal).suppression(id),.8);
            close(balanced.evaluate(equal,k->0).incoming().get(id),60);
        }
        var focus=AutoBalance.generate(equal,60,c);
        close(focus.evaluate(equal).incoming().get(c),140);
        close(focus.evaluate(equal,k->0).incoming().get(c),84);
        var dominant=Map.of(a,900d,b,80d,c,20d);
        var star=AutoBalance.generate(dominant,60,null).evaluate(dominant);
        close(star.incoming().get(a),100);
        close(star.incoming().get(b),720);
        close(star.incoming().get(c),180);
        var random=new java.util.Random(23451);
        for (int k=0; k<250; k++) {
            int count=k==0?512:2+random.nextInt(37);
            var power=new java.util.LinkedHashMap<ResourceLocation,Double>();
            for (int i=0; i<count; i++) power.put(ResourceLocation.parse("test:m"+i),
                    i>=2 && i%7==0?0d:1d+random.nextInt(9000));
            var priority=k%2==0?power.firstEntry().getKey():null;
            double budget=k%3==0?0:k%3==1?100:63.5;
            var plan=AutoBalance.generate(power,budget,priority);
            check(plan.validFor(power.keySet()) && plan.links().size()<=2*count-1);
            check(plan.equals(AutoBalance.generate(power.reversed(),budget,priority)));
            check(plan.equals(AutoBalance.withBudget(AutoBalance.withBudget(plan,0),budget)));
            var daily=plan.evaluate(power);
            var normal=plan.evaluate(power,id->0);
            for (var link:plan.links()) {
                check(!link.area() && link.percent() && link.daily()>0);
                check(power.get(link.source())>0 && power.get(link.target())>0);
            }
            for (var id:power.keySet()) {
                if (power.get(id)>0) {
                    close(daily.abilityFraction(id),0);
                    close(normal.abilityFraction(id),1-budget/100);
                    close(plan.castingFraction(id,daily),1-budget/100);
                }
                var point=plan.cards().get(id);
                for (var other:plan.cards().entrySet()) {
                    if (id.equals(other.getKey())) continue;
                    check(Math.abs(point.x()-other.getValue().x())>=110 || Math.abs(point.y()-other.getValue().y())>=52);
                }
            }
            double total=power.values().stream().mapToDouble(Double::doubleValue).sum();
            if (priority!=null)
                check(daily.incoming().get(priority)+1e-5>=(total-power.get(priority))*.7);
            else if (java.util.Collections.max(power.values())<=total/2)
                for (var id:power.keySet()) check(Math.abs(daily.incoming().getOrDefault(id,0d)-power.get(id))<1e-5);
        }
        System.out.println("Automatic balance budgets, priority, placement and transport checks passed");
    }

    /** 旧档落在 A。复制、改名和隐藏卡片恢复只修改各自方案，客户端只收生效方案和目录。 */
    private static void profiles(BalancePlan original) {
        var old = BalancePlan.CODEC.encodeStart(NbtOps.INSTANCE,original).getOrThrow();
        var a = BalanceProfiles.CODEC.parse(NbtOps.INSTANCE,old).getOrThrow();
        check(a.active()==0 && a.slots().size()==3 && a.current().plan().equals(original));
        var b = a.manage(Action.SELECT,1,"").manage(Action.RENAME,0,"  日常  ");
        check(b.active()==1 && b.current().plan().equals(BalancePlan.EMPTY) && b.current().name().equals("日常"));
        var c = b.manage(Action.ADD,0,"");
        check(c.active()==3 && c.slots().size()==4);
        var copy = c.manage(Action.SELECT,0,"").manage(Action.COPY,0,"").manage(Action.RENAME,0,"战斗");
        check(copy.active()==4 && copy.current().plan().equals(original));
        var first = original.links().getLast();
        var source = first.source();
        var only = new BalancePlan(Map.of(source,new Point(161,82)), List.of());
        var edited = copy.edit(only);
        check(edited.slots().getFirst().plan().equals(original));
        check(edited.current().plan().layout(only.cards().keySet()).equals(only));
        check(edited.current().plan().cards().get(source).equals(new Point(161,82)));
        check(edited.current().plan().links().contains(first));
        check(edited.current().plan().layout(Set.of()).equals(BalancePlan.EMPTY));
        var nbt = BalanceProfiles.CODEC.encodeStart(NbtOps.INSTANCE,edited).getOrThrow();
        check(BalanceProfiles.CODEC.parse(NbtOps.INSTANCE,nbt).getOrThrow().equals(edited));

        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            BalanceProfiles.STREAM_CODEC.encode(buf,edited);
            var client=BalanceProfiles.STREAM_CODEC.decode(buf);
            check(client.active()==4 && client.current().equals(edited.current()) && !buf.isReadable());
            check(client.slots().getFirst().plan().equals(BalancePlan.EMPTY) && client.slots().get(1).name().equals("日常"));
            for (var action:Action.values()) {
                var packet=new GhostSuppressionAllocationPayload(4,action,action==Action.SELECT?1:0,
                        action==Action.RENAME?"防御":"",action==Action.EDIT?original:BalancePlan.EMPTY);
                GhostSuppressionAllocationPayload.STREAM_CODEC.encode(buf,packet);
                check(GhostSuppressionAllocationPayload.STREAM_CODEC.decode(buf).equals(packet) && !buf.isReadable());
            }
        } finally { buf.release(); }
        var last=edited.manage(Action.DELETE,0,"");
        check(last.equals(c));
        while (last.slots().size()>1) last=last.manage(Action.DELETE,0,"");
        check(last.manage(Action.DELETE,0,"")==last);
        check(last.manage(Action.SELECT,-1,"")==last);
        for(int i=1;i<BalanceProfiles.MAX;i++) last=last.manage(Action.ADD,0,"");
        check(last.manage(Action.COPY,0,"")==last);
        System.out.println("Balance profiles: migration, switching, hidden links, independent copies and packet round trips passed");
    }

    static void run() {
        automatic();
        var a=ResourceLocation.parse("qisplan2:a");
        var b=ResourceLocation.parse("qisplan2:b");
        var c=ResourceLocation.parse("qisplan2:c");
        var zero=new Point(0,0);
        var cards=Map.of(a,zero,b,new Point(3,4),c,new Point(0,6));
        var power=Map.of(a,100d,b,100d,c,50d);
        var arrow=new Link(a,b,true,100,zero,0);
        var circle=new Link(a,a,false,40,zero,5);
        // 实际存档：鬼画 90% + 旧版滑条算出的 9.999999999999993%，原来会残留 1.82e-12。
        double painting = 30000 * (32.18513120330468 / 100);
        var splitFull = new BalancePlan(cards,List.of(arrow.budget(true,90),
                new Link(a,c,true,9.999999999999993,zero,0),arrow));
        for (double total : new double[]{painting, Math.nextUp(painting), Math.nextDown(painting),
                1e-16, 1_968_300, 3_000_000_000d, 1e100}) {
            var full = splitFull.evaluate(Map.of(a,total));
            check(full.remaining(a)==0 && full.abilityFraction(a)==0 && full.spent().get(a)==total);
            check(splitFull.castingFraction(a,full)==0 && full.shares().getLast().funded()==0);
            check(!full.shares().get(1).insufficient());
        }
        var two = new BalancePlan(cards,splitFull.links().subList(0,2));
        var capped = two.evaluate(Map.of(a,painting));
        check(two.maximum(1,true,capped)==10 && two.castingFraction(a,capped)==0);
        var precise = new BalancePlan(cards,List.of(arrow.budget(true,99.99999999)));
        check(precise.evaluate(Map.of(a,1e-16)).remaining(a)>0);
        var numerous = new BalancePlan(cards,java.util.Collections.nCopies(1000,arrow.budget(true,.1)));
        check(numerous.evaluate(Map.of(a,painting)).remaining(a)==0);
        var recoveryPlan = new BalancePlan(cards,List.of(arrow.budget(true,30,90),
                new Link(a,c,true,9.999999999999993,zero,0)));
        for (int tick=0; tick<=60; tick++) {
            double t=tick/60d;
            var snapshot=recoveryPlan.evaluate(Map.of(a,painting),id -> t);
            check(tick==60 ? snapshot.remaining(a)==0 : snapshot.remaining(a)>0);
            close(recoveryPlan.castingFraction(a,snapshot),.6);
        }
        var first=new BalancePlan(cards,List.of(arrow,circle));
        var r=first.evaluate(power);
        close(r.suppression(b),.8);
        close(r.suppression(a),0);
        check(r.shares().get(1).insufficient());
        close(r.shares().get(1).funded(),0);
        close(r.remaining(a),0);
        close(r.abilityFraction(a),0);
        close(r.abilityFraction(b),1);
        close(first.capped(1,power).links().getLast().amount(),0);
        var reserved=arrow.budget(true,80);
        var initial=arrow.budget(true,BalancePlan.DEFAULT_PERCENT);
        close(new BalancePlan(cards,List.of(initial)).evaluate(power).remaining(a),70);
        var pair=new BalancePlan(cards,List.of(reserved,initial));
        close(pair.capped(1,power).links().getLast().amount(),20);
        close(pair.capped(0,power).links().getFirst().amount(),70);
        close(new BalancePlan(cards,List.of(reserved,circle)).capped(1,power).links().getLast().amount(),20);
        var available=new BalancePlan(cards,List.of(reserved)).evaluate(power);
        close(available.remaining(a),20);
        close(available.abilityFraction(a),.2);
        close(available.suppression(b),3.2/4.2);
        close(new BalancePlan(cards,List.of(circle.geometry(zero,1))).evaluate(power).remaining(a),100);
        var plan=new BalancePlan(cards,List.of(circle,arrow,arrow.budget(true,60)));
        r=plan.evaluate(power);
        check(r.shares().getFirst().count()==1);
        close(r.spent().get(a),100);
        close(r.shares().get(1).funded(),60);
        close(r.shares().get(2).funded(),0);
        close(r.incoming().get(b),100);
        r=plan.evaluate(Map.of(a,50d,b,100d,c,50d));
        close(r.spent().get(a),50);
        close(r.shares().get(1).funded(),10);
        close(r.shares().get(2).requested(),30);
        var all=new BalancePlan(cards,List.of(circle.geometry(zero,0)));
        r=all.evaluate(power);
        close(r.incoming().get(b),20);
        close(r.incoming().get(c),20);
        close(r.remaining(a),60);
        close(r.suppression(a),0);
        close(all.layout(Set.of(a,b)).evaluate(power).incoming().get(b),40);
        close(all.layout(Set.of(a,b,c,ResourceLocation.parse("qisplan2:d"))).evaluate(power).shares().getFirst().each(),40d/3);
        check(plan.layout(Set.of(b,c)).links().isEmpty());
        check(!plan.validFor(Set.of(a,b)));
        check(!arrow.budget(true,101).valid() && !arrow.budget(false,Double.NaN).valid());
        check(!arrow.budget(false,-1).valid());
        var empty=new BalancePlan(cards,List.of(circle.geometry(zero,1),arrow)).evaluate(power);
        close(empty.shares().getFirst().funded(),0);
        close(empty.shares().getLast().funded(),100);
        var mutual=new BalancePlan(cards,List.of(arrow,new Link(b,a,false,50,zero,0),
                new Link(c,a,true,100,zero,0))).evaluate(power);
        close(mutual.suppression(a),.8);
        close(mutual.suppression(b),.8);
        var weaker=new BalancePlan(cards,List.of(arrow.budget(true,50))).evaluate(power);
        close(weaker.suppression(b),2d/3);
        var moved=new BalancePlan(Map.of(a,zero,b,new Point(3,4),c,new Point(-4,3)),List.of(circle)).evaluate(power);
        close(moved.incoming().get(b),20);
        close(moved.incoming().get(c),20);
        check(!circle.geometry(new Point(Integer.MIN_VALUE,0),10).valid());
        // 老方案单点不动；交叉时按大小排序，日常档占用全部强度也能施放。
        var dual=arrow.budget(true,100,30);
        close(dual.amount(),30);
        close(dual.daily(),100);
        check(dual.equals(arrow.budget(true,30,100)));
        check(!arrow.budget(true,30,101).valid() && !arrow.budget(false,5,Double.NaN).valid());
        check(!arrow.budget(true,0,-1).valid());
        close(initial.allocation(0),30);
        close(initial.allocation(1),30);
        var split=new BalancePlan(cards,List.of(dual,new Link(c,b,false,10,25,zero,0)));
        close(split.evaluate(power).remaining(a),0);
        close(split.castingFraction(a,split.evaluate(power)),.7);
        close(split.castingFraction(c,split.evaluate(power)),.8);
        var cast=BalanceRecovery.EMPTY.update(a,100,Event.CAST);
        var used=split.evaluate(power,id -> cast.progress(id,100));
        close(used.remaining(a),70);
        close(used.abilityFraction(a),.7);
        close(used.incoming().get(b),55);
        close(used.remaining(c),25);
        close(split.evaluate(power,id -> cast.progress(id,130)).remaining(a),35);
        close(split.evaluate(power,id -> cast.progress(id,160)).remaining(a),0);
        close(cast.update(a,130,Event.CAST).progress(a,130),0);
        // 鬼域与另一持续能力并存，直到最后一个结束才开始恢复。
        var hold=cast.update(a,110,Event.BEGIN).update(a,115,Event.BEGIN)
                .update(a,125,Event.CAST).update(a,200,Event.END);
        close(hold.progress(a,300),0);
        var released=hold.update(a,300,Event.END);
        close(released.progress(a,330),.5);
        close(released.progress(a,360),1);
        check(released.update(a,330,Event.END)==released);
        // 范围固定值先插值，再平分。其他分配以日常上限预留，恢复中不能超配。
        var area=circle.budget(false,10,60).geometry(zero,0);
        var mixed=new BalancePlan(cards,List.of(area,dual)).capped(1,power);
        close(mixed.links().get(1).amount(),30);
        close(mixed.links().get(1).daily(),40);
        close(mixed.evaluate(power,id -> 0).remaining(a),60);
        close(mixed.castingFraction(a,mixed.evaluate(power)),.6);
        var vacant=new BalancePlan(cards,List.of(area.geometry(zero,1),dual));
        close(vacant.castingFraction(a,vacant.evaluate(power)),.7);
        close(mixed.evaluate(power,id -> .5).shares().getFirst().each(),17.5);
        close(mixed.evaluate(power).remaining(a),0);
        close(mixed.maximum(1,true,mixed.evaluate(power,id -> 0)),40);
        var fixedNbt=BalancePlan.CODEC.encodeStart(NbtOps.INSTANCE,plan).getOrThrow();
        check(plan.equals(BalancePlan.CODEC.parse(NbtOps.INSTANCE,fixedNbt).getOrThrow()));
        plan=mixed;
        profiles(mixed);
        var nbt=BalancePlan.CODEC.encodeStart(NbtOps.INSTANCE,plan).getOrThrow();
        check(plan.equals(BalancePlan.CODEC.parse(NbtOps.INSTANCE,nbt).getOrThrow()));
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {
            BalancePlan.STREAM_CODEC.encode(buf,plan);
            check(plan.equals(BalancePlan.STREAM_CODEC.decode(buf)));
            check(!buf.isReadable());
        } finally { buf.release(); }
        var old=JsonParser.parseString("""
                {"qisplan2:a":{"qisplan2:b":[{"slot":0,"x":2,"y":3}],"qisplan2:c":[{"slot":1,"x":2,"y":3}]}}
                """);
        var migrated=BalancePlan.CODEC.parse(JsonOps.INSTANCE,old).getOrThrow();
        check(BalanceProfiles.CODEC.parse(JsonOps.INSTANCE,old).getOrThrow().current().plan().equals(migrated));
        close(migrated.evaluate(power).incoming().get(b),50);
        close(migrated.evaluate(power).incoming().get(c),50);
    }
}
