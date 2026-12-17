package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Comparator;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** 纯坐标城市规划器：先规划道路和街区，再确定临街建筑，不访问世界或邻区块。 */
public final class MortalCityLayout {
    public static final int REGION_SIZE = 768;
    public static final int ARTERIAL_HALF = MortalCityRoadStyle.HALF_WIDTH;
    public static final int SECONDARY_HALF = 9;

    /** 半开矩形；最大边界不占用方块，避免相邻街区重叠一列。 */
    public record Rect(int x, int z, int maxX, int maxZ) {
        public int width() { return maxX - x; }
        public int depth() { return maxZ - z; }
        public boolean contains(int px, int pz) { return px >= x && px < maxX && pz >= z && pz < maxZ; }
        public boolean intersects(Rect other) {
            return x < other.maxX && maxX > other.x && z < other.maxZ && maxZ > other.z;
        }
    }
    /** 模板完整占地与其原始正门朝向；朝向编码为南、西、北、东。 */
    public record Footprint(int width, int depth, int front, double weight, double chance, int minDistance, String group, int variant, MortalCityRoadNetwork.Metric networkMetric, int preferredParity) {
        public Footprint(int width,int depth,int front,double weight,double chance,int minDistance,String group,int variant) {
            this(width,depth,front,weight,chance,minDistance,group,variant,null,-1);
        }
        /** 预留路网变形需要的空间，建筑实际尺寸保持原样。 */
        public int plotWidth(int turn) { int w=turn%2==0?width:depth,d=turn%2==0?depth:width;return networkMetric==null?w:networkMetric.width(w,d); }
        public int plotDepth(int turn) { int w=turn%2==0?width:depth,d=turn%2==0?depth:width;return networkMetric==null?d:networkMetric.depth(w,d); }
        /** 旧调用默认普通建筑；同一组合建筑的完整与降级方案共享 group。 */
        public Footprint(int width, int depth, int front) { this(width, depth, front, 10, 1, 0, width + ":" + depth + ":" + front, 0); }
        public Footprint {
            if (width <= 0 || depth <= 0 || front < 0 || front > 3 || !Double.isFinite(weight) || weight < 0
                    || !Double.isFinite(chance) || chance < 0 || chance > 1 || minDistance < 0 || minDistance > 2048)
                throw new IllegalArgumentException("Invalid city footprint or generation policy");
        }
    }
    /** 道路中心线与完整路权范围；人行道属于道路，不属于建筑。
     * arterialAccess 表示允许形成贯通主干道花坛的完整路口；否则支路只接通近侧车道。 */
    public record Road(Rect bounds, boolean vertical, int center, boolean arterialAccess,
                       boolean extendStart,boolean extendEnd) {
        public Road(Rect bounds,boolean vertical,int center,boolean arterialAccess){
            this(bounds,vertical,center,arterialAccess,true,true);
        }
        /** 兼容显式声明的集散道路；新生成的内部路段必须主动关闭主干道接入。 */
        public Road(Rect bounds, boolean vertical, int center) { this(bounds, vertical, center, true); }
    }
    /** rotation 为从原始模板起顺时针旋转的次数，bounds 为旋转后的完整占地。 */
    public record Placement(int template, int rotation, Rect bounds, long seed) {}
    /** 一份大街区规划是不可变值，生成结果只由种子、坐标和模板清单决定。 */
    public record Plan(List<Road> roads,List<Rect> blocks,List<Placement> buildings,List<Road> networkRoads) {
        public Plan(List<Road> roads,List<Rect> blocks,List<Placement> buildings){this(roads,blocks,buildings,List.of());}
    }

    private record CandidateKey(long seed, int x, int z, List<Footprint> templates, List<MortalCityCivicSites.Spec> civic) {}
    private static final Map<CandidateKey, Plan> CANDIDATES = new LinkedHashMap<>(256, 0.75f, true);
    private MortalCityLayout() {}

    /**
     * 先产生确定性候选，再按同类建筑的稳定优先级检查邻区候选，最后用普通建筑填补被拒绝的地块。
     * 不读取已生成区块，不递归查询最终规划，因此无论先生成哪侧边界都得到相同结果。
     */
    public static Plan plan(long seed, int rx, int rz, List<Footprint> sourceTemplates) {
        return plan(seed,rx,rz,sourceTemplates,null);
    }

    /** 同组最小短边已经保证的中心距无需另设地标名额，普通楼仍可参与补位。 */
    private static int spacing(List<Footprint> templates,Footprint f) {
        int distance=0,minimum=Integer.MAX_VALUE;
        for(var g:templates)if(g.group().equals(f.group())){
            distance=Math.max(distance,g.minDistance());
            minimum=Math.min(minimum,Math.min(g.width(),g.depth()));
        }
        return distance>minimum?distance:0;
    }

    /** 有限城市和查找命令共用最终规划，保留独立的纯路网规划入口供几何测试。 */
    public static Plan planCity(long seed,int rx,int rz,List<Footprint> templates,List<MortalCityCivicSites.Spec> specs) {
        var civic=MortalCityCivicSites.near(seed,rx,rz,specs);
        var original=plan(seed,rx,rz,templates,List.copyOf(specs));
        List<Placement> buildings=new ArrayList<>();
        List<Rect> lots=new ArrayList<>();
        for(var candidate:original.buildings()){
            var r=candidate.bounds();
            if(!MortalCityAtlas.buildable(seed,r) || !MortalCityTerrain.buildable(seed,r)
                    || civic.stream().anyMatch(site->site.reserve().intersects(r)))continue;
            var lot=original.blocks().stream().filter(b->b.contains(r.x(),r.z())&&b.contains(r.maxX()-1,r.maxZ()-1)).findFirst().orElseThrow();
            buildings.add(candidate);lots.add(lot);
        }
        var roads=new ArrayList<>(MortalCityCivicSites.clip(original.roads(),civic));
        for(int i=0;i<roads.size();i++)
            roads.set(i,MortalCityBuildableLand.connect(seed,roads.get(i),buildings,civic,original.networkRoads(),roads));
        for(var site:civic)if(site.regionX()==rx && site.regionZ()==rz){
            buildings.add(site.building());lots.add(site.building().bounds());roads.addAll(site.roads());
        }
        // 院区周边允许紧邻建筑，支路用于打通人行道的额外九格不能伸进相邻楼内。
        roads.replaceAll(road->MortalCityBuildableLand.protectEnds(road,buildings));
        return new Plan(List.copyOf(roads),List.copyOf(lots),List.copyOf(buildings),original.networkRoads());
    }

    private static Plan plan(long seed,int rx,int rz,List<Footprint> sourceTemplates,List<MortalCityCivicSites.Spec> civic) {
        List<Footprint> templates=plain(sourceTemplates);
        Plan own = candidates(seed, rx, rz, sourceTemplates,civic);
        Map<Long, Plan> neighbors = new HashMap<>();
        neighbors.put(regionKey(rx, rz), own);
        List<Placement> accepted = new ArrayList<>();
        List<Road> roads = new ArrayList<>(own.roads());
        List<Rect> blocks = new ArrayList<>();
        List<Integer> ordinary = new ArrayList<>();
        for (int i = 0; i < templates.size(); i++) {
            Footprint f = templates.get(i);
            if (f.weight() > 0 && f.chance() > 0 && spacing(templates,f)==0) ordinary.add(i);
        }
        MortalCityPacking refill = new MortalCityPacking(ordinary.stream().map(templates::get).toList());
        for (Placement candidate : own.buildings()) {
            Footprint definition = templates.get(candidate.template());
            boolean rejected = false;
            int requiredDistance = spacing(templates,definition);
            if (requiredDistance > 0) {
                int radius = (requiredDistance + REGION_SIZE - 1) / REGION_SIZE + 1;
                for (int x = rx - radius; x <= rx + radius && !rejected; x++) for (int z = rz - radius; z <= rz + radius && !rejected; z++) {
                    // 相邻规划区最远偏移 154 格，超出间距的区域无需提前规划。
                    int margin=requiredDistance+(int)Math.ceil(MortalCityRoadNetwork.SHIFT);
                    Rect r=candidate.bounds();
                    if(r.maxX()<x*REGION_SIZE-margin || r.x()>(x+1)*REGION_SIZE+margin
                            || r.maxZ()<z*REGION_SIZE-margin || r.z()>(z+1)*REGION_SIZE+margin)continue;
                    final int nx = x, nz = z;
                    Plan neighbor = neighbors.computeIfAbsent(regionKey(x, z), k -> candidates(seed, nx, nz, sourceTemplates,civic));
                    for (Placement other : neighbor.buildings()) {
                        if (candidate.equals(other) || !definition.group().equals(templates.get(other.template()).group())) continue;
                        double dx = ((double) candidate.bounds().x() + candidate.bounds().maxX() - other.bounds().x() - other.bounds().maxX()) / 2;
                        double dz = ((double) candidate.bounds().z() + candidate.bounds().maxZ() - other.bounds().z() - other.bounds().maxZ()) / 2;
                        int distance = requiredDistance;
                        if (dx * dx + dz * dz < (double) distance * distance && precedes(other, candidate)) { rejected = true; break; }
                    }
                }
            }
            Rect lot = own.blocks().stream().filter(b -> b.contains(candidate.bounds().x(), candidate.bounds().z())
                    && b.contains(candidate.bounds().maxX() - 1, candidate.bounds().maxZ() - 1)).findFirst().orElseThrow();
            if (!rejected) { accepted.add(candidate); blocks.add(lot); }
            else {
                // 被拒绝的是建筑，不是一个必须保留的大框；连同内部道路一起重新切分。
                pack(seed ^ candidate.seed(), lot, templates, ordinary, refill, roads, blocks, accepted);

            }
        }
        for (Rect empty : own.blocks()) if (own.buildings().stream().noneMatch(b -> empty.contains(b.bounds().x(), b.bounds().z())))
            pack(seed, empty, templates, ordinary, refill, roads, blocks, accepted);
        // 间距裁决后的补填也可能产生新支路，必须再次把边缘接头延伸到真实街边。
        if (!own.networkRoads().isEmpty()) {
            for (Rect district : MortalCityStreetPattern.plan(seed,rx,rz).districts()) {
                var shape=MortalCityDistrictPlanner.district(seed,district);
                for(int i=0;i<roads.size();i++)roads.set(i,MortalCityDistrictPlanner.connect(roads.get(i),shape));
            }
        }
        return new Plan(List.copyOf(roads), List.copyOf(blocks), List.copyOf(accepted),own.networkRoads());
    }

    /** 内部街区按真实建筑尺寸规划，不能把区域最坏变形量复制到每一栋楼。 */
    private static List<Footprint> plain(List<Footprint> source) {
        return source.stream().map(f->new Footprint(f.width(),f.depth(),f.front(),f.weight(),f.chance(),f.minDistance(),f.group(),f.variant(),null,f.preferredParity())).toList();
    }

    /** 无符号优先级相同时按坐标打破平局，避免互相淘汰或双方都通过。 */
    private static boolean precedes(Placement a, Placement b) {
        int cmp = Long.compareUnsigned(a.seed(), b.seed());
        return cmp < 0 || cmp == 0 && (a.bounds().x() < b.bounds().x() || a.bounds().x() == b.bounds().x() && a.bounds().z() < b.bounds().z());
    }

    private static long regionKey(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    /** 候选缓存以种子、坐标和完整配置为键；邻区裁决不会重复运行昂贵的二维搜索。 */
    private static Plan candidates(long seed, int rx, int rz, List<Footprint> sourceTemplates,List<MortalCityCivicSites.Spec> civic) {
        boolean network=sourceTemplates.stream().anyMatch(f->f.networkMetric()!=null);
        List<Footprint> templates=plain(sourceTemplates);
        CandidateKey key = new CandidateKey(seed, rx, rz, List.copyOf(sourceTemplates),civic);
        synchronized (CANDIDATES) { Plan cached = CANDIDATES.get(key); if (cached != null) return cached; }
        if (templates.isEmpty()) throw new IllegalArgumentException("City requires footprints");
        int collectorHalf=network?MortalCityRoadStyle.COLLECTOR_HALF_WIDTH:SECONDARY_HALF;
        int x = rx * REGION_SIZE, z = rz * REGION_SIZE;
        int minX = x + ARTERIAL_HALF, minZ = z + ARTERIAL_HALF;
        int maxX = x + REGION_SIZE - ARTERIAL_HALF, maxZ = z + REGION_SIZE - ARTERIAL_HALF;
        // 同一经向/纬向通道使用一致入口，邻区不会各开一个相距几格的新路口。
        int cx = x + REGION_SIZE / 2 + ((rx & 1) == 0 ? 16 : -16);
        int cz = z + REGION_SIZE / 2 + ((rz & 1) == 0 ? -16 : 16);
        List<Road> roads = new ArrayList<>();
        roads.add(new Road(new Rect(cx-collectorHalf,minZ,cx+collectorHalf,maxZ),true,cx,true));
        roads.add(new Road(new Rect(minX,cz-collectorHalf,maxX,cz+collectorHalf),false,cz,true));
        List<Rect> districts = List.of(new Rect(minX,minZ,cx-collectorHalf,cz-collectorHalf),
                new Rect(cx+collectorHalf,minZ,maxX,cz-collectorHalf),
                new Rect(minX,cz+collectorHalf,cx-collectorHalf,maxZ),
                new Rect(cx+collectorHalf,cz+collectorHalf,maxX,maxZ));
        if(network) {
            var pattern=MortalCityStreetPattern.plan(seed,rx,rz);
            roads=new ArrayList<>(pattern.roads());districts=pattern.districts();
        }
        List<Road> networkRoads=network?List.copyOf(roads):List.of();
        List<MortalCityDistrictPlanner.District> shaped=new ArrayList<>();
        if(network) {
            for(var district:districts)shaped.add(MortalCityDistrictPlanner.district(seed,district));
            districts=shaped.stream().map(MortalCityDistrictPlanner.District::interior).toList();
            roads.clear();
        }
        List<Rect> blocks = new ArrayList<>(); List<Placement> buildings = new ArrayList<>();
        List<Integer> enabled = new ArrayList<>();
        for (int i=0;i<templates.size();i++) if (templates.get(i).weight()>0 && templates.get(i).chance()>0) enabled.add(i);
        List<Integer> ordinary = enabled.stream().filter(i -> spacing(templates,templates.get(i))==0).toList();
        List<Integer> background = ordinary.isEmpty() ? enabled : ordinary;
        MortalCityPacking packing = new MortalCityPacking(background.stream().map(templates::get).toList());
        if(network && civic!=null){
            var sites=MortalCityCivicSites.near(seed,rx,rz,civic);
            int minimum=background.stream().map(templates::get).mapToInt(f->Math.min(f.width(),f.depth())).min().orElse(64);
            List<Rect> available=new ArrayList<>();
            List<MortalCityDistrictPlanner.District> owners=new ArrayList<>();
            for(var district:shaped){
                for(var r:MortalCityBuildableLand.parcels(seed,district.interior(),sites,minimum,roads)){
                    available.add(r);
                    owners.add(district);
                }
            }
            districts=available;
            shaped=owners;
        }
        Rect landmarkDistrict = districts.stream().max(Comparator.comparingInt(r -> r.width()*r.depth())).orElse(null);
        int landmark = landmarkDistrict==null?-1:landmark(seed,rx,rz,templates,enabled,landmarkDistrict);
        for (Rect district : districts) {
            int roadStart=roads.size();
            // 不同街区先挑选不同的适配模板组合，再按该组合尺寸划地，打破同尺寸最优解的重复。
            List<Integer> palette=network?districtPalette(seed,district,templates,background,3):background;
            MortalCityPacking districtPacking=network?new MortalCityPacking(palette.stream().map(templates::get).toList()):packing;
            if(network) {
                double baseline=packing.solve(district.width(),district.depth()).occupied();
                for(int count=4;count<=background.size() && districtPacking.solve(district.width(),district.depth()).occupied()<baseline*0.95;count++) {
                    palette=districtPalette(seed,district,templates,background,count);
                    districtPacking=new MortalCityPacking(palette.stream().map(templates::get).toList());
                }
            }
            if (district.equals(landmarkDistrict) && landmark >= 0)
                reserve(seed,district,landmark,templates,palette,districtPacking,roads,blocks,buildings);
            else pack(seed,district,templates,palette,districtPacking,roads,blocks,buildings);
            if(network)for(int i=roadStart;i<roads.size();i++)roads.set(i,MortalCityDistrictPlanner.connect(roads.get(i),shaped.get(districts.indexOf(district))));
        }
        Plan result = new Plan(List.copyOf(roads),List.copyOf(blocks),List.copyOf(buildings),networkRoads);
        synchronized (CANDIDATES) {
            CANDIDATES.put(key,result);
            if (CANDIDATES.size()>256) CANDIDATES.remove(CANDIDATES.keySet().iterator().next());
        }
        return result;
    }

    /** 按组进行稳定的加权抽样；仅从能完整放入街区的普通建筑中选择，稀有建筑仍走间距裁决。 */
    private static List<Integer> districtPalette(long seed,Rect district,List<Footprint> templates,List<Integer> available,int count) {
        Map<String,Double> order=new HashMap<>();
        for(int i:available) {
            var f=templates.get(i);
            if(!(f.width()<=district.width()&&f.depth()<=district.depth()||f.depth()<=district.width()&&f.width()<=district.depth()))continue;
            long hash=MortalCityTerrain.hash(seed^f.group().hashCode(),district.x(),district.z());
            double u=((hash>>>11)+1.0)/9007199254740993.0;
            order.putIfAbsent(f.group(),-Math.log(u)/Math.max(0.001,f.weight()*f.chance()));
        }
        var selected=order.entrySet().stream().sorted(Map.Entry.<String,Double>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .limit(count).map(Map.Entry::getKey).collect(Collectors.toSet());
        var result=available.stream().filter(i->selected.contains(templates.get(i).group())).toList();
        return result.isEmpty()?available:result;
    }

    /** 地标使用独立抽选池，普通建筑数量及权重不能稀释公共设施。每个规划区至多预留一处，仍由后续间距裁决限制密度；完整与降级方案不重复计权。 */
    private static int landmark(long seed,int rx,int rz,List<Footprint> templates,List<Integer> enabled,Rect district) {
        Map<String,Integer> representatives=new TreeMap<>();
        for (int i:enabled) {
            Footprint f=templates.get(i);
            if (spacing(templates,f)==0) continue;
            if (!(f.plotWidth(0)<=district.width() && f.plotDepth(0)<=district.depth() || f.plotWidth(1)<=district.width() && f.plotDepth(1)<=district.depth())) continue;
            representatives.merge(f.group(),i,(a,b)->templates.get(a).variant()>=templates.get(b).variant()?a:b);
        }
        Random random=new Random(seed ^ ((long)rx*341873128712L) ^ ((long)rz*132897987541L) ^ 0x762abd31L);
        double total=representatives.values().stream().mapToDouble(i->templates.get(i).weight()*templates.get(i).chance()).sum();
        double roll=random.nextDouble()*total;
        for(int i:representatives.values()) {
            Footprint f=templates.get(i); roll-=f.weight()*f.chance();
            if(roll<0) return i;
        }
        return -1;
    }

    /** 为已选中的地标安排紧凑角地，余下的 L 形区域拆成两个矩形继续填充，不保留一整个空框。 */
    private static void reserve(long seed,Rect area,int index,List<Footprint> templates,List<Integer> enabled,MortalCityPacking packing,
                                List<Road> roads,List<Rect> blocks,List<Placement> buildings) {
        Footprint f=templates.get(index);
        double best=-1; int rotation=0; boolean vertical=true;
        for(int turn=0;turn<4;turn++) for(boolean firstVertical:new boolean[]{true,false}) {
            int w=f.plotWidth(turn),d=f.plotDepth(turn);
            if(w>area.width()||d>area.depth())continue;
            int rw=area.width()-w-18,rd=area.depth()-d-18;
            double score=(double)w*d;
            if(firstVertical) { if(rw>0) score+=packing.solve(rw,area.depth()).occupied(); if(rd>0)score+=packing.solve(w,rd).occupied(); }
            else { if(rd>0)score+=packing.solve(area.width(),rd).occupied(); if(rw>0)score+=packing.solve(rw,d).occupied(); }
            if(score>best){best=score;rotation=turn;vertical=firstVertical;}
        }
        int w=f.plotWidth(rotation),d=f.plotDepth(rotation);
        // 不够再容纳道路的细条合并为建筑退界，其余单独作为待规划用地。
        int lw=area.width()-w>18?w:area.width(),ld=area.depth()-d>18?d:area.depth();
        Rect lot=new Rect(area.x(),area.z(),area.x()+lw,area.z()+ld);
        blocks.add(lot); buildings.add(position(new int[]{index,rotation,w,d},templates,lot,
                new Random(seed ^ ((long)area.x()<<32)^area.z()).nextLong()));
        if(vertical) {
            if(lw<area.width()) { int edge=area.x()+lw;
                roads.add(new Road(new Rect(edge,area.z(),edge+18,area.maxZ()),true,edge+9,false));
                pack(seed,new Rect(edge+18,area.z(),area.maxX(),area.maxZ()),templates,enabled,packing,roads,blocks,buildings); }
            if(ld<area.depth()) { int edge=area.z()+ld;
                roads.add(new Road(new Rect(area.x(),edge,area.x()+lw,edge+18),false,edge+9,false));
                pack(seed,new Rect(area.x(),edge+18,area.x()+lw,area.maxZ()),templates,enabled,packing,roads,blocks,buildings); }
        } else {
            if(ld<area.depth()) { int edge=area.z()+ld;
                roads.add(new Road(new Rect(area.x(),edge,area.maxX(),edge+18),false,edge+9,false));
                pack(seed,new Rect(area.x(),edge+18,area.maxX(),area.maxZ()),templates,enabled,packing,roads,blocks,buildings); }
            if(lw<area.width()) { int edge=area.x()+lw;
                roads.add(new Road(new Rect(edge,area.z(),edge+18,area.z()+ld),true,edge+9,false));
                pack(seed,new Rect(edge+18,area.z(),area.maxX(),area.z()+ld),templates,enabled,packing,roads,blocks,buildings); }
        }
    }

    /** 用地可同时横向和纵向拆分；拆出来的道路接通内部路网，抵达主干道时仅接通近侧车道，不切断中央花坛。 */
    private static void pack(long seed, Rect area, List<Footprint> templates, List<Integer> enabled, MortalCityPacking packing,
                             List<Road> roads, List<Rect> blocks, List<Placement> buildings) {
        emit(seed, area, packing.solve(area.width(),area.depth()), templates, enabled, roads, blocks, buildings);
    }

    /** 将选定的分割树转成道路、地块和建筑；叶子按实际可用模板选择，不能用小建筑糊住大地块。 */
    private static void emit(long seed, Rect area, MortalCityPacking.Node node, List<Footprint> templates, List<Integer> enabled,
                             List<Road> roads, List<Rect> blocks, List<Placement> buildings) {
        if (node.split()) {
            int cut = node.cut(), width = MortalCityPacking.ROAD_WIDTH;
            boolean reverse = ((seed ^ ((long)area.x()*341873128712L) ^ ((long)area.z()*132897987541L)) & 1L) != 0;
            if (reverse) cut=(node.vertical()?area.width():area.depth())-width-cut;
            Rect a, b;
            if (node.vertical()) {
                int edge = area.x()+cut;
                a=new Rect(area.x(),area.z(),edge,area.maxZ()); b=new Rect(edge+width,area.z(),area.maxX(),area.maxZ());
                roads.add(new Road(new Rect(edge,area.z(),edge+width,area.maxZ()),true,edge+SECONDARY_HALF,false));
            } else {
                int edge=area.z()+cut;
                a=new Rect(area.x(),area.z(),area.maxX(),edge); b=new Rect(area.x(),edge+width,area.maxX(),area.maxZ());
                roads.add(new Road(new Rect(area.x(),edge,area.maxX(),edge+width),false,edge+SECONDARY_HALF,false));
            }
            emit(seed,a,reverse?node.second():node.first(),templates,enabled,roads,blocks,buildings);
            emit(seed,b,reverse?node.first():node.second(),templates,enabled,roads,blocks,buildings);
            return;
        }
        List<int[]> choices = new ArrayList<>(); double best = 0;
        Map<String,Integer> variants = new HashMap<>();
        for (int index : enabled) {
            Footprint f=templates.get(index);
            if (new Random(seed ^ ((long)area.x()<<32) ^ area.z() ^ f.group().hashCode()).nextDouble()>=f.chance()) continue;
            for (int turn=0;turn<4;turn++) {
                int w=f.plotWidth(turn), d=f.plotDepth(turn);
                if (w>area.width() || d>area.depth()) continue;
                choices.add(new int[]{index,turn,w,d}); best=Math.max(best,(double)w*d);
                variants.merge(f.group(),f.variant(),Math::max);
            }
        }
        choices.removeIf(v->templates.get(v[0]).variant()<variants.get(templates.get(v[0]).group()));
        // 同一建筑有可用的匹配方向时优先沿斜街放置；不通过额外道路迎合建筑。
        var matching=choices.stream().filter(v->templates.get(v[0]).preferredParity()>=0
                &&v[1]%2==templates.get(v[0]).preferredParity()).map(v->templates.get(v[0]).group()).collect(Collectors.toSet());
        choices.removeIf(v->matching.contains(templates.get(v[0]).group())&&v[1]%2!=templates.get(v[0]).preferredParity());
        // 概率不允许以很低的实际利用率换取小建筑：在占地接近的候选中按权重和邻近重复程度选择，避免最大面积模板垄断。
        double threshold=best*0.78;
        choices.removeIf(v->(double)v[2]*v[3]<threshold);
        if (choices.isEmpty()) { blocks.add(area); return; }
        Random random=new Random(seed ^ ((long)area.x()*341873128712L) ^ ((long)area.z()*132897987541L));
        int[] chosen=choose(choices,templates,area,random,buildings);
        blocks.add(area); buildings.add(position(chosen,templates,area,random.nextLong()));
    }

    /** 权重是合适候选中的相对权重，占地率仍参与评分，避免小建筑长期占据大地块。 */
    private static int[] choose(List<int[]> choices, List<Footprint> templates, Rect lot, Random random,List<Placement> placed) {
        double total = 0;
        for (int[] v : choices) total += score(v, templates, lot,placed);
        double roll = random.nextDouble() * total;
        for (int[] v : choices) { roll -= score(v, templates, lot,placed); if (roll <= 0) return v; }
        return choices.getLast();
    }
    /** 根据同组数量和空间距离抑制扎堆，同时保留模板权重和土地利用率的作用。 */
    private static double score(int[] v, List<Footprint> templates, Rect lot,List<Placement> placed) {
        String group=templates.get(v[0]).group();int count=0;double nearby=0;
        double x=(lot.x()+lot.maxX())/2.0,z=(lot.z()+lot.maxZ())/2.0;
        for(var building:placed)if(templates.get(building.template()).group().equals(group)){
            count++;double distance=Math.hypot(x-(building.bounds().x()+building.bounds().maxX())/2.0,z-(building.bounds().z()+building.bounds().maxZ())/2.0);
            nearby+=Math.max(0,1-distance/360);
        }
        // 保留模板权重，但同一规划区域已经大量出现、尤其紧邻的模板应让位给其他适配候选。
        return templates.get(v[0]).weight()*Math.pow((double)v[2]*v[3]/((double)lot.width()*lot.depth()),3)
                /Math.pow(1+count,1.4)/(1+nearby*4);

    }
    /** 选中的整个组合占地贴齐主入口侧，子模板再在组合内部变换。 */
    private static Placement position(int[] chosen, List<Footprint> templates, Rect block, long seed) {
        int index = chosen[0], rotation = chosen[1], w = chosen[2], d = chosen[3];
        int facing = (templates.get(index).front() + rotation) % 4;
        int x = facing == 1 ? block.x() : facing == 3 ? block.maxX() - w : block.x() + (block.width() - w) / 2;
        int z = facing == 2 ? block.z() : facing == 0 ? block.maxZ() - d : block.z() + (block.depth() - d) / 2;
        return new Placement(index, rotation, new Rect(x, z, x + w, z + d), seed);
    }

    /** 保留几何查询入口：铺装、车道、人行道、标线、花坛边缘、花坛。 */
    public static int surface(Plan plan, int x, int z) {
        return switch (MortalCityRoadStyle.sample(plan.roads(), x, z)) {
            case PAVING -> 0; case ROAD -> 1; case SIDEWALK -> 2; case MARKING -> 3; case MEDIAN_EDGE -> 4; case MEDIAN -> 5; case HEDGE -> 6; case HEDGE_EDGE -> 7; case CENTER -> 8; case MEDIAN_WALK -> 9;
        };
    }
}
