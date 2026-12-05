package com.qidate.qisplan2.worldgen.city;

/** 以已知障碍验证绕行与曲线连续性，避免只检查是否成功返回路线。 */
public final class MortalCityHighwayTest {
    private MortalCityHighwayTest() {}
    public static void run(){
        var start=new MortalCityHighways.Point(0,0);var end=new MortalCityHighways.Point(1800,0);
        var detour=MortalCityHighways.solve(start,end,(x,z)->x>650&&x<1150&&Math.abs(z)<220?60:0);
        check(detour.points.getFirst().equals(start)&&detour.points.getLast().equals(end),"Smoothing moved endpoints");
        double deviation=0;
        for(int i=1;i<detour.points.size()-1;i++){
            var a=detour.points.get(i-1);var p=detour.points.get(i);var b=detour.points.get(i+1);
            deviation=Math.max(deviation,Math.abs(p.z()));
            if(p.x()>720&&p.x()<1080)check(Math.abs(p.z())>190,"Road cuts through avoidable obstacle");
            double ax=p.x()-a.x(),az=p.z()-a.z(),bx=b.x()-p.x(),bz=b.z()-p.z();
            double cosine=(ax*bx+az*bz)/(Math.hypot(ax,az)*Math.hypot(bx,bz));
            check(cosine>0.8,"Abrupt highway corner");
            check(detour.sample(p.x(),p.z())!=null,"Route sample has seam");
        }
        check(deviation>220&&deviation<=640,"No bounded detour");
        var repeated=MortalCityHighways.solve(start,end,(x,z)->x>650&&x<1150&&Math.abs(z)<220?60:0);
        check(detour.points.equals(repeated.points),"Route unstable");
        // 整个走廊均为山体时必须仍有穿越方案，不能返回断路。
        var tunnel=MortalCityHighways.solve(start,end,(x,z)->12);
        for(var p:tunnel.points)check(Math.abs(p.z())<0.01,"Uniform mountain unnecessarily zigzags");
        check(MortalCityHighways.HALF_WIDTH*2>44,"Highway did not widen");
        System.out.println("Terrain-cost highway detours, smooth bends, stable endpoints and tunnel fallback passed");
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
