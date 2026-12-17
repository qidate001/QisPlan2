package com.qidate.qisplan2.worldgen.city;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** 城市身份、半径上限、跨区块交通和多语言词库的框架回归。 */
public final class MortalCityAtlasTest {
    private MortalCityAtlasTest() {}
    public static void run() {
        for(long seed:new long[]{42,-691,913})for(int gx=-3;gx<=3;gx++)for(int gz=-3;gz<=3;gz++){
            var c=MortalCityAtlas.city(seed,gx,gz);
            check(c.equals(MortalCityAtlas.city(seed,gx,gz)),"City identity depends on query order");
            check(c.equals(MortalCityAtlas.at(seed,c.x(),c.z())),"City center has no owner");
            for(int angle=0;angle<360;angle++)check(c.edge(Math.toRadians(angle))<=MortalCityAtlas.MAX_RADIUS,"City exceeds 130 chunk diameter");
            var next=MortalCityAtlas.city(seed,gx+1,gz);
            double distance=Math.hypot(next.x()-c.x(),next.z()-c.z());
            check(distance>=2816&&distance<3350,"Intercity distance outside bounds");
            var links=MortalCityAtlas.neighbors(seed,c);
            check(links.stream().allMatch(b->MortalCityAtlas.neighbors(seed,b).contains(c)),"Asymmetric highway");
            if(gx!=0 || gz!=0)check(links.stream().anyMatch(b->Math.abs(b.gridX())+Math.abs(b.gridZ())<
                    Math.abs(c.gridX())+Math.abs(c.gridZ())),"City has no path to origin");
            if(c.shape()==MortalCityAtlas.Shape.COAST){
                for(var neighbor:links) {
                    var exit=MortalCityHighways.exit(c,neighbor);
                    if(c.across(neighbor.x(),neighbor.z())>0.5*Math.abs(c.along(neighbor.x(),neighbor.z()))){
                        check(Math.abs(c.inward(exit.x(),exit.z())-22)<0.01,"Coastal exit misses ring");
                        check(Math.abs(c.along(exit.x(),exit.z()))>c.radius()*0.92-220,"Highway cuts main beach");
                    }
                }
                int sand=0,water=0,walk=0;
                for(int step=0;step<4;step++)for(int d=0;d<800;d++){
                    int x=c.x()+(step==0?d:step==1?-d:0),z=c.z()+(step==2?d:step==3?-d:0);
                    if(c.across(x,z)<=0 || c.along(x,z)!=0)continue;
                    var col=MortalCityTerrain.sample(seed,x,z);
                    if(col.dryBeach())sand++;
                    if(MortalCityTerrain.boardwalk(seed,x,z) && col.dryBeach())walk++;
                    if(col.coastDistance()<0)water++;
                }
                check(sand>20 && water>30 && walk>0,"Coast lacks beach or water: "+c);
            }
            if(gx==0&&gz==0){
                next=MortalCityAtlas.neighbors(seed,c).getFirst();
                var route=MortalCityHighways.route(seed,c,next);
                var window=new MortalCityAtlas.Window(seed,c.x(),c.z());
                var other=new MortalCityAtlas.Window(seed,next.x(),next.z());
                for(var point:route.points){
                    int x=(int)Math.round(point.x()),z=(int)Math.round(point.z());
                    var road=window.road(x,z);
                    check(road!=null&&road!=MortalCityRoadStyle.Surface.SIDEWALK,"Curved highway center blocked");
                    check(road==other.road(x,z),"Road changed with chunk window");
                }
                for(int angle=0;angle<360;angle++){
                    double a=Math.toRadians(angle),radius=c.edge(a)-22;
                    check(window.road((int)Math.round(c.x()+radius*Math.cos(a)),(int)Math.round(c.z()+radius*Math.sin(a)))!=null,"Ring road gap");
                }
            }
            check(!MortalCityAtlas.buildable(seed,new MortalCityLayout.Rect(c.x()+MortalCityAtlas.MAX_RADIUS-10,c.z(),c.x()+MortalCityAtlas.MAX_RADIUS+30,c.z()+40)),"Building cuts city boundary");
            check(MortalCityAtlas.at(seed,c.x()+1500,c.z())==null,"Countryside belongs to city");
        }
        // 种子 32 的出生城面海，检查偏移后的接头在沿线区块都能查到相同路段。
        var coast=MortalCityAtlas.city(32,0,0);
        check(coast.shape()==MortalCityAtlas.Shape.COAST,"Coastal fixture changed");
        for(var other:MortalCityAtlas.neighbors(32,coast)){
            for(var point:MortalCityHighways.route(32,coast,other).points){
                int x=(int)Math.floor(point.x()),z=(int)Math.floor(point.z());
                var surface=new MortalCityAtlas.Window(32,x&~15,z&~15).road(x,z);
                check(surface!=null && surface!=MortalCityRoadStyle.Surface.SIDEWALK,"Missing highway at "+x+","+z);
            }
        }
        try(var stream=MortalCityAtlasTest.class.getResourceAsStream("/data/qisplan2/city_names/the_mortal_city.json")) {
            check(stream!=null,"Missing name pool resource");
            var data=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
            var a=MortalCityNames.generate(data,42);
            check(a.equals(MortalCityNames.generate(data,42)),"City names are unstable");
            check(!a.text("zh_cn").isBlank()&&!a.text("en_us").isBlank(),"Missing bilingual name");
            check(a.text("unknown").equals(a.text("en_us")),"Locale fallback broken");
        }catch(java.io.IOException e){throw new AssertionError(e);}
        System.out.println("Finite city bounds, stable identities, ring/intercity roads and bilingual names passed");
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
