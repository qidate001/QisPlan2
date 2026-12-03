package com.qidate.qisplan2.worldgen.city;

import java.util.List;

/** 使用真实的权重与稀有间距检查最终布局，不能只检查裁决前或平均面积。 */
public final class MortalCityPlanningTest {
    private MortalCityPlanningTest() {}
    public static void run() {
        var templates=List.of(new MortalCityLayout.Footprint(155,98,0),new MortalCityLayout.Footprint(164,98,0),
                new MortalCityLayout.Footprint(223,233,1,2,1,512,"school",0),new MortalCityLayout.Footprint(88,126,3),
                new MortalCityLayout.Footprint(166,92,1),new MortalCityLayout.Footprint(125,278,1,1,1,768,"museum",1),
                new MortalCityLayout.Footprint(125,210,1,1,1,768,"museum",0));
        double built=0,area=0; int worstMargin=0; double worstWaste=0;
        for(long seed:new long[]{42,691}) for(int rx=-1;rx<=1;rx++)for(int rz=-1;rz<=1;rz++) {
            var plan=MortalCityLayout.plan(seed,rx,rz,templates);
            check(plan.roads().stream().filter(MortalCityLayout.Road::arterialAccess).count()==2,"Too many arterial feeder roads");
            for(var lot:plan.blocks()) {
                double used=0;
                for(var b:plan.buildings())if(lot.contains(b.bounds().x(),b.bounds().z())) {
                    used+=(double)b.bounds().width()*b.bounds().depth();
                    int margin=Math.max(lot.width()-b.bounds().width(),lot.depth()-b.bounds().depth());
                    worstMargin=Math.max(worstMargin,margin);
                    check(margin<=80,"Oversized plot kept after replacing building: "+margin);
                }
                double lotArea=(double)lot.width()*lot.depth();
                worstWaste=Math.max(worstWaste,lotArea-used);
                check(lotArea-used<=14000,"Large contiguous idle plot survived replanning: "+(lotArea-used));
                area+=lotArea;built+=used;
            }
            var lawns=MortalCityOpenSpace.lawns(plan);
            for(var lawn:lawns)for(var b:plan.buildings())check(!lawn.intersects(b.bounds()),"Landscaping intrudes into NBT");
            // 内部路网所有支段必须能通过相交的街道到达集散道路。
            boolean[] connected=new boolean[plan.roads().size()];
            for(int i=0;i<connected.length;i++)connected[i]=plan.roads().get(i).arterialAccess();
            boolean changed=true;
            while(changed){changed=false;for(int i=0;i<connected.length;i++)if(!connected[i])for(int j=0;j<connected.length;j++)if(connected[j]
                    &&expanded(plan.roads().get(i)).intersects(expanded(plan.roads().get(j)))){connected[i]=true;changed=true;break;}}
            for(boolean reachable:connected)check(reachable,"Disconnected internal road");
        }
        check(built/area>=0.82,"Final weighted layout still too sparse: "+built/area);
        checkMinorArterialConnections();
        System.out.println("Mortal City final layout coverage="+built/area+", max unused plot area="+worstWaste+", max extra side="+worstMargin);
    }
    /** 四向支路都必须穿过整条人行道，负坐标与区域边界也不能封路；中央花坛仍连续。 */
    private static void checkMinorArterialConnections() {
        for (int origin : new int[]{-768, 0, 768}) for (boolean vertical : new boolean[]{false, true})
                for (int side : new int[]{-1, 1}) {
            int start = origin + (side > 0 ? 38 : -200);
            int end = origin + (side > 0 ? 200 : -38);
            var bounds = vertical ? new MortalCityLayout.Rect(191, start, 209, end)
                    : new MortalCityLayout.Rect(start, 191, end, 209);
            var roads = List.of(new MortalCityLayout.Road(bounds, vertical, 200, false));
            for (int axis = 195; axis < 205; axis++) {
                // 从支路内部跨过七格步道，到达主干道近侧非机动车道。
                for (int offset = 30; offset <= 40; offset++) {
                    int along = origin + (side > 0 ? offset : -offset - 1);
                    var surface = MortalCityRoadStyle.sample(roads, vertical ? axis : along, vertical ? along : axis);
                    check(surface == MortalCityRoadStyle.Surface.ROAD || surface == MortalCityRoadStyle.Surface.MARKING,
                            "Minor road blocked at arterial sidewalk: " + origin + ", " + vertical + ", " + side);
                }
                check(MortalCityRoadStyle.sample(roads, vertical ? axis : origin, vertical ? origin : axis)
                        == MortalCityRoadStyle.Surface.MEDIAN, "Minor road incorrectly breaks arterial median");
                int opposite = origin + (side > 0 ? -35 : 35);
                check(MortalCityRoadStyle.sample(roads, vertical ? axis : opposite, vertical ? opposite : axis)
                        == MortalCityRoadStyle.Surface.SIDEWALK, "Minor road cuts opposite sidewalk");
            }
        }
    }
    /** 路段延长到相交道路中心后进行连通性检查。 */
    private static MortalCityLayout.Rect expanded(MortalCityLayout.Road road) {
        var r=road.bounds();return road.vertical()?new MortalCityLayout.Rect(r.x(),r.z()-9,r.maxX(),r.maxZ()+9)
                :new MortalCityLayout.Rect(r.x()-9,r.z(),r.maxX()+9,r.maxZ());
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
