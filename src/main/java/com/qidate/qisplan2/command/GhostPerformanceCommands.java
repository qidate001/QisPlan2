package com.qidate.qisplan2.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.qidate.qisplan2.QisPlan2;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** 手动开启的服务端抽样诊断；关闭时没有采样线程，不向每个目标插入计时或打印。 */
@EventBusSubscriber(modid=QisPlan2.MODID)
public final class GhostPerformanceCommands {
    private static volatile Capture active;
    private GhostPerformanceCommands() {}
    /** 仅管理员可以启动，最长两分钟，默认三十秒后自动停止。 */
    public static void register(LiteralArgumentBuilder<CommandSourceStack> root){
        root.then(Commands.literal("profile").requires(s->s.hasPermission(2))
            .then(Commands.literal("start").executes(c->start(c.getSource(),30))
                .then(Commands.argument("seconds",IntegerArgumentType.integer(5,120))
                    .executes(c->start(c.getSource(),IntegerArgumentType.getInteger(c,"seconds")))))
            .then(Commands.literal("stop").executes(c->{
                var capture=active;if(capture==null)return 0;
                capture.stop.set(true);return 1;
            })));
    }
    /** 命令运行在线程所属服务器上；后台只读取线程栈，不访问世界或模块数据。 */
    private static synchronized int start(CommandSourceStack source,int seconds){
        if(active!=null){source.sendFailure(Component.translatable("command.qisplan2.profile.busy"));return 0;}
        var capture=new Capture(Thread.currentThread(),seconds);active=capture;
        source.sendSuccess(()->Component.translatable("command.qisplan2.profile.start",seconds),false);
        var worker=new Thread(()->{
            try{capture.run();}catch(Exception e){QisPlan2.LOGGER.error("[QisProfile] Sampling failed",e);}
            finally{active=null;}
        },"QisPlan2 performance sampler");worker.setDaemon(true);worker.start();return 1;
    }
    /** 只在开启采样时记录 tick 边界，休眠等待不计入 tick 工作时间。 */
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void before(ServerTickEvent.Pre event){var c=active;if(c!=null&&Thread.currentThread()==c.thread)c.begin=System.nanoTime();}
    /** 采样统计只保留计数、总耗时和最大耗时，不保存逐 tick 日志。 */
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void after(ServerTickEvent.Post event){var c=active;if(c!=null&&Thread.currentThread()==c.thread&&c.begin!=0){
        synchronized(c){long ns=System.nanoTime()-c.begin;c.total+=ns;c.maximum=Math.max(c.maximum,ns);c.ticks++;c.begin=0;}
    }}
    /** 单人退出后可在剩余采样时间内观察菜单，不再读取旧服务端栈。 */
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){
        var c=active;
        if(c!=null && c.thread==Thread.currentThread()) {
            c.serverStopped=true;
            if(c.frames.thread==null)c.stop.set(true);
        }
    }

    public static boolean sampling(){return active!=null;}
    public static void clientFrame(boolean begin, boolean world) {
        var c=active;
        if(c!=null)c.frames.frame(begin,world);
    }

    private static final class Capture {
        final FrameSamples frames=new FrameSamples();
        volatile boolean serverStopped;
        final Thread thread;final int seconds;final AtomicBoolean stop=new AtomicBoolean();
        final Map<String,Integer> stacks=new HashMap<>(),leaves=new HashMap<>(),inclusive=new HashMap<>();
        long begin,total,maximum,ticks;int samples,runnable;
        Capture(Thread thread,int seconds){this.thread=thread;this.seconds=seconds;}
        /** 每约20毫秒抽样一次，只统计运行态热点；占比是抽样命中率，并非精确CPU时间。 */
        void run() throws InterruptedException {
            long started=System.nanoTime(), until=started+seconds*1_000_000_000L;
            long serverEnd=started;
            long gc=FrameSamples.gcMillis();
            QisPlan2.LOGGER.info("[QisProfile] BEGIN duration={}s interval=20ms thread={}",seconds,thread.getName());
            while(!stop.get() && System.nanoTime()<until){
                Thread.sleep(20);
                frames.sample();
                if(serverStopped || !thread.isAlive()) {
                    if(frames.thread==null || !frames.thread.isAlive())break;
                    continue;
                }
                serverEnd=System.nanoTime();
                samples++;
                if(thread.getState()!=Thread.State.RUNNABLE)continue;
                var trace=thread.getStackTrace();if(trace.length==0)continue;runnable++;
                leaves.merge(trace[0].toString(),1,Integer::sum);
                var seen=new HashSet<String>();var path=new StringBuilder();
                for(int i=0;i<Math.min(trace.length,160);i++){
                    String frame=trace[i].toString();if(seen.add(frame))inclusive.merge(frame,1,Integer::sum);
                    if(i<120)path.append("\n    at ").append(frame);
                }
                stacks.merge(path.toString(),1,Integer::sum);
            }
            synchronized(this){QisPlan2.LOGGER.info("[QisProfile] SUMMARY samples={} runnable={} ticks={} tickAvgMs={} tickMaxMs={}",samples,runnable,ticks,ticks==0?0:total/1e6/ticks,maximum/1e6);}
            QisPlan2.LOGGER.info("[QisProfile] serverElapsedMs={} totalElapsedMs={} gcTimeMs={}",
                    (serverEnd-started)/1_000_000,(System.nanoTime()-started)/1_000_000,FrameSamples.gcMillis()-gc);
            frames.report();
            report("SELF",leaves,20);report("INCLUSIVE (overlapping, do not sum)",inclusive,30);report("STACK",stacks,15);
            QisPlan2.LOGGER.info("[QisProfile] END. Sampling adds overhead; percentages are runnable sample hits, not exact CPU timings.");
        }
        /** 限量输出最常出现的帧与完整路径，避免日志反过来造成每刻卡顿。 */
        void report(String category,Map<String,Integer> counts,int limit){
            counts.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).limit(limit)
                .forEach(e->QisPlan2.LOGGER.info("[QisProfile] {} hits={} percent={} {}",category,e.getValue(),String.format(Locale.ROOT,"%.1f",100D*e.getValue()/Math.max(1,runnable)),e.getKey()));
        }
    }
}
