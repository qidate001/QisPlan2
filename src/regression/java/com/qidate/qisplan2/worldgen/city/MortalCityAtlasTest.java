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
            for(int angle=0;angle<360;angle++)check(c.edge(Math.toRadians(angle))<=800,"City exceeds 100 chunk diameter");
            var next=MortalCityAtlas.city(seed,gx+1,gz);
            double distance=Math.hypot(next.x()-c.x(),next.z()-c.z());
            check(distance>=2816&&distance<3350,"Intercity distance outside bounds");
            var window=new MortalCityAtlas.Window(seed,c.x(),c.z());
            // 每段城际道路中心都能走到下一座环城路；用另一个区块窗口反查同一段不能改变结果。
            var other=new MortalCityAtlas.Window(seed,next.x(),next.z());
            for(int step=0;step<=200;step++){
                double t=step/200.0;int x=(int)Math.round(c.x()+(next.x()-c.x())*t),z=(int)Math.round(c.z()+(next.z()-c.z())*t);
                if(c.inward(x,z)>40||next.inward(x,z)>40)continue;
                var road=window.road(x,z);
                check(road!=null&&road!=MortalCityRoadStyle.Surface.SIDEWALK,"Intercity road center blocked");
                check(road==other.road(x,z),"Road changed with chunk window");
            }
            for(int angle=0;angle<360;angle++){
                double a=Math.toRadians(angle),r=c.edge(a)-22;
                check(window.road((int)Math.round(c.x()+r*Math.cos(a)),(int)Math.round(c.z()+r*Math.sin(a)))!=null,"Ring road gap");
            }
            check(!MortalCityAtlas.buildable(seed,new MortalCityLayout.Rect(c.x()+790,c.z(),c.x()+830,c.z()+40)),"Building cuts city boundary");
            check(MortalCityAtlas.at(seed,c.x()+1500,c.z())==null,"Countryside belongs to city");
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
