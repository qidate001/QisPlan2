package com.qidate.qisplan2.command;

import com.qidate.qisplan2.QisPlan2;
import java.lang.management.ManagementFactory;
import java.util.HashMap;
import java.util.Map;

/** 只随手动 profile 启动。帧间隔含呈现、限帧和客户端 tick，绘制耗时仅含 Pre 到 Post。 */
final class FrameSamples {
    volatile Thread thread;
    private volatile long lastStart;
    private volatile boolean drawing, inWorld;
    private final Stats world = new Stats(), menu = new Stats();
    private final Map<String,Integer> stalls = new HashMap<>();

    private static final class Stats {
        long frames, over50, over100, maxGap, maxDraw;
        void report(String scene) {
            if (frames>0) QisPlan2.LOGGER.info("[QisProfile] CLIENT {} frames={} over50ms={} over100ms={} maxIntervalMs={} maxDrawMs={}",
                    scene,frames,over50,over100,maxGap/1e6,maxDraw/1e6);
        }
    }

    synchronized void frame(boolean begin, boolean level) {
        long now=System.nanoTime();
        var stats=level?world:menu;
        if (begin) {
            if (lastStart!=0 && inWorld==level) {
                long gap=now-lastStart;
                stats.frames++;
                if(gap>=50_000_000L)stats.over50++;
                if(gap>=100_000_000L)stats.over100++;
                stats.maxGap=Math.max(stats.maxGap,gap);
            }
            inWorld=level;
            lastStart=now;
            thread=Thread.currentThread();
        } else if(drawing && inWorld==level) {
            stats.maxDraw=Math.max(stats.maxDraw,now-lastStart);
        }
        drawing=begin;
    }

    // 仅在超过两次采样周期仍未开始下一帧时抓栈，避免给正常帧增加取栈开销。
    void sample() {
        Thread render=thread;
        long start=lastStart;
        if(render==null || System.nanoTime()-start<45_000_000L)return;
        var trace=render.getStackTrace();
        if(trace.length==0 || start!=lastStart)return;
        StringBuilder path=new StringBuilder(inWorld?"world":"menu").append(drawing?" draw":" between");
        for(int i=0;i<Math.min(8,trace.length);i++)path.append(" <- ").append(trace[i]);
        stalls.merge(path.toString(),1,Integer::sum);
    }

    void report() {
        synchronized(this) {world.report("world");menu.report("menu");}
        stalls.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).limit(6)
                .forEach(e->QisPlan2.LOGGER.info("[QisProfile] LONG_FRAME hits={} {}",e.getValue(),e.getKey()));
    }

    static long gcMillis() {
        long ms=0;
        for(var bean:ManagementFactory.getGarbageCollectorMXBeans())ms+=Math.max(0,bean.getCollectionTime());
        return ms;
    }
}
