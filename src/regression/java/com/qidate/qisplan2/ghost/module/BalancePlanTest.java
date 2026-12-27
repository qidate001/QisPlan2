package com.qidate.qisplan2.ghost.module;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan;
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

    static void run() {
        var a=ResourceLocation.parse("qisplan2:a");
        var b=ResourceLocation.parse("qisplan2:b");
        var c=ResourceLocation.parse("qisplan2:c");
        var zero=new Point(0,0);
        var cards=Map.of(a,zero,b,new Point(3,4),c,new Point(0,6));
        var power=Map.of(a,100d,b,100d,c,50d);
        var arrow=new Link(a,b,true,100,zero,0);
        var circle=new Link(a,a,false,40,zero,5);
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
        close(migrated.evaluate(power).incoming().get(b),50);
        close(migrated.evaluate(power).incoming().get(c),50);
    }
}
