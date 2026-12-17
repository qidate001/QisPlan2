package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 城市级公共设施预留。最低数量独立于随机权重，在普通建筑、支路和公园之前确定。 */
public final class MortalCityCivicSites {
    private MortalCityCivicSites() {}
    public record Spec(int template,int width,int depth,int minimum,String group) {
        public Spec {if(minimum<0||minimum>8)throw new IllegalArgumentException("min_per_city must be between 0 and 8: "+group);}
    }
    public record Site(int regionX,int regionZ,MortalCityLayout.Rect reserve,MortalCityLayout.Placement building,List<MortalCityLayout.Road> roads) {}
    private record Key(long seed,int cityX,int cityZ,List<Spec> specs) {}
    private record Candidate(int rx,int rz,int turn,MortalCityDistrictPlanner.District district,MortalCityLayout.Rect reserve,double score) {}
    private static final Map<Key,List<Site>> CACHE=new LinkedHashMap<>(64,0.75f,true);

    /** 固定邻域只返回会影响当前规划区的设施；不以已加载区块计数，因此探索顺序不会漏建医院。 */
    public static List<Site> near(long seed,int rx,int rz,List<Spec> specs){
        if(specs.isEmpty())return List.of();
        var region=new MortalCityLayout.Rect(rx*768-234,rz*768-234,rx*768+1002,rz*768+1002);
        var center=MortalCityAtlas.district(seed,rx*768+384,rz*768+384);List<Site> result=new ArrayList<>();
        for(int x=center.gridX()-1;x<=center.gridX()+1;x++)for(int z=center.gridZ()-1;z<=center.gridZ()+1;z++){
            var city=MortalCityAtlas.city(seed,x,z);
            if(!region.intersects(new MortalCityLayout.Rect(city.x()-MortalCityAtlas.MAX_RADIUS,city.z()-MortalCityAtlas.MAX_RADIUS,city.x()+MortalCityAtlas.MAX_RADIUS,city.z()+MortalCityAtlas.MAX_RADIUS)))continue;
            for(var site:plan(seed,city,specs))if(site.reserve().intersects(region))result.add(site);
        }return List.copyOf(result);
    }
    /** 相同种子与配置共享不可变预留结果；极端地形无法容纳设施时记录缺额，保留其余有效布局。 */
    public static synchronized List<Site> plan(long seed,MortalCityAtlas.City city,List<Spec> specs){
        var key=new Key(seed,city.gridX(),city.gridZ(),List.copyOf(specs));var old=CACHE.get(key);if(old!=null)return old;
        List<Site> sites=new ArrayList<>();
        // 组合建筑的不同变体共享组，只将一个完整变体计入最低数量。
        Map<String,Spec> required=new LinkedHashMap<>();
        for(var spec:specs)required.merge(spec.group(),spec,(a,b)->a.width()*a.depth()>=b.width()*b.depth()?a:b);
        // 优先安排短边最大的设施，并共享同一批街区几何，避免每栋楼重复求内接矩形。
        record DistrictSite(int rx,int rz,MortalCityDistrictPlanner.District district) {}
        var districts=new ArrayList<DistrictSite>();
        for(int rx=Math.floorDiv(city.x()-MortalCityAtlas.MAX_RADIUS-154,768);rx<=Math.floorDiv(city.x()+MortalCityAtlas.MAX_RADIUS,768);rx++)
            for(int rz=Math.floorDiv(city.z()-MortalCityAtlas.MAX_RADIUS-154,768);rz<=Math.floorDiv(city.z()+MortalCityAtlas.MAX_RADIUS,768);rz++)
                for(var logical:MortalCityStreetPattern.plan(seed,rx,rz).districts()){
                    if(logical.maxX()+154<city.x()-city.radius() || logical.x()>city.x()+city.radius()
                            || logical.maxZ()+154<city.z()-city.radius() || logical.z()>city.z()+city.radius())continue;
                    districts.add(new DistrictSite(rx,rz,MortalCityDistrictPlanner.district(seed,logical)));
                }
        var ordered=required.values().stream().sorted(Comparator.comparingInt((Spec s)->Math.min(s.width(),s.depth())).reversed()).toList();
        for(var spec:ordered)for(int ordinal=0;ordinal<spec.minimum();ordinal++){
            List<Candidate> candidates=new ArrayList<>();
            for(var location:districts){
                int rx=location.rx(),rz=location.rz();
                var district=location.district();var area=district.interior();
                for(int turn=0;turn<4;turn++){
                    int w=(turn%2==0?spec.width():spec.depth())+36,d=(turn%2==0?spec.depth():spec.width())+36;
                    if(w>area.width()||d>area.depth())continue;
                    for(int x:new int[]{area.x(),area.maxX()-w,Math.clamp(city.x()-w/2,area.x(),area.maxX()-w)})for(int z:new int[]{area.z(),area.maxZ()-d,Math.clamp(city.z()-d/2,area.z(),area.maxZ()-d)}){
                        var rect=new MortalCityLayout.Rect(x,z,x+w,z+d);
                        double distance=Math.hypot(x+w/2.0-city.x(),z+d/2.0-city.z());
                        if(city.inward(x+w/2.0,z+d/2.0)<54)continue;
                        if(x!=area.x()&&x+w!=area.maxX()&&z!=area.z()&&z+d!=area.maxZ())continue;
                        candidates.add(new Candidate(rx,rz,turn,district,rect,distance+Math.floorMod(MortalCityTerrain.hash(seed+ordinal+spec.template(),x,z),97)));
                    }
                }
            }
            candidates.sort(Comparator.comparingDouble(Candidate::score).thenComparingInt(c->c.reserve().x()).thenComparingInt(c->c.reserve().z()).thenComparingInt(Candidate::turn));
            Candidate selected=null;
            for(var c:candidates){
                if(sites.stream().anyMatch(s->s.reserve().intersects(c.reserve())))continue;
                if(MortalCityAtlas.buildable(seed,c.reserve())&&MortalCityTerrain.buildable(seed,c.reserve())){selected=c;break;}
            }
            if(selected==null){
                System.getLogger(MortalCityCivicSites.class.getName()).log(System.Logger.Level.WARNING,
                        "Cannot reserve {0} in {1}: placed {2} of {3}",spec.group(),city.id(),ordinal,spec.minimum());
                break;
            }
            var c=selected;var a=c.reserve();
            var plot=new MortalCityLayout.Rect(a.x()+18,a.z()+18,a.maxX()-18,a.maxZ()-18);
            var building=new MortalCityLayout.Placement(spec.template(),c.turn(),plot,MortalCityTerrain.hash(seed^spec.group().hashCode(),a.x(),a.z()));
            List<MortalCityLayout.Road> roads=List.of(
                    new MortalCityLayout.Road(new MortalCityLayout.Rect(a.x(),a.z(),a.x()+18,a.maxZ()),true,a.x()+9,false),
                    new MortalCityLayout.Road(new MortalCityLayout.Rect(a.maxX()-18,a.z(),a.maxX(),a.maxZ()),true,a.maxX()-9,false),
                    new MortalCityLayout.Road(new MortalCityLayout.Rect(a.x(),a.z(),a.maxX(),a.z()+18),false,a.z()+9,false),
                    new MortalCityLayout.Road(new MortalCityLayout.Rect(a.x(),a.maxZ()-18,a.maxX(),a.maxZ()),false,a.maxZ()-9,false));
            sites.add(new Site(c.rx(),c.rz(),a,building,roads.stream().map(road->MortalCityDistrictPlanner.connect(road,c.district())).toList()));
        }
        var result=List.copyOf(sites);CACHE.put(key,result);if(CACHE.size()>64)CACHE.remove(CACHE.keySet().iterator().next());return result;
    }
    /** 支路穿过公共院区时只剪掉院区内部部分，保留两端与院区环路接通，不能整条删路。 */
    public static List<MortalCityLayout.Road> clip(List<MortalCityLayout.Road> source,List<Site> sites){
        List<MortalCityLayout.Road> roads=new ArrayList<>(source);
        for(var site:sites){List<MortalCityLayout.Road> next=new ArrayList<>();var box=site.reserve();
            for(var road:roads){var a=road.bounds();if(!a.intersects(box)){next.add(road);continue;}
                if(road.vertical()){
                    add(next,new MortalCityLayout.Rect(a.x(),a.z(),a.maxX(),Math.min(a.maxZ(),box.z())),road);
                    add(next,new MortalCityLayout.Rect(a.x(),Math.max(a.z(),box.maxZ()),a.maxX(),a.maxZ()),road);
                }else{
                    add(next,new MortalCityLayout.Rect(a.x(),a.z(),Math.min(a.maxX(),box.x()),a.maxZ()),road);
                    add(next,new MortalCityLayout.Rect(Math.max(a.x(),box.maxX()),a.z(),a.maxX(),a.maxZ()),road);
                }
            }roads=next;
        }return roads;
    }
    /** 忽略被完全剪空的半开矩形。 */
    private static void add(List<MortalCityLayout.Road> out,MortalCityLayout.Rect r,MortalCityLayout.Road original){
        if(r.width()>0&&r.depth()>0)out.add(new MortalCityLayout.Road(r,original.vertical(),original.center(),original.arterialAccess()));
    }
}
