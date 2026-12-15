package com.qidate.qisplan2.ghost.domain;

import com.qidate.qisplan2.QisPlan2;

/** 每条路径由所属线程独立统计。只计 CPU 墙钟时间，不调用 glFinish 干扰帧率。 */
public final class GhostDomainTiming {
    private final String name;
    private long start, previous, duration, peak, gap;
    private int calls, reports;

    /** 各路径不共享可变计数器。 */
    public GhostDomainTiming(String name){this.name=name;}

    /** 连续运行时每五秒汇总，前三十秒后只记录慢调用或明显停顿。 */
    public void record(long before,int domains){
        long now=System.nanoTime();
        if(domains==0){start=previous=duration=peak=gap=0;calls=reports=0;return;}
        if(start==0){
            start=before;
            QisPlan2.LOGGER.info("[DomainPerf] {} begin domains={}",name,domains);
        }
        if(previous!=0)gap=Math.max(gap,before-previous);
        previous=before;
        duration+=now-before;
        peak=Math.max(peak,now-before);
        calls++;
        if(now-start<5_000_000_000L)return;
        if(reports++<6||peak>25_000_000L||gap>150_000_000L)
            QisPlan2.LOGGER.info("[DomainPerf] {} domains={} calls={} windowMs={} avgUs={} maxUs={} maxGapMs={}",
                    name,domains,calls,(now-start)/1_000_000,duration/calls/1000,peak/1000,gap/1_000_000);
        start=now;duration=peak=gap=0;calls=0;
    }
}
