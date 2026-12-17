package com.qidate.qisplan2.worldgen.city;

/** 连续坐标地形场：规划与区块生成共享同一结果，不依赖邻区块是否加载。 */
public final class MortalCityTerrain {
    public static final int SEA_LEVEL = 60;
    public static final int CITY_HEIGHT = 64;
    private MortalCityTerrain() {}

    /** halfHeight 为地表顶面的两倍，沙滩以半格台阶量化；距离为正表示位于陆地。 */
    public record Column(int halfHeight, double coastDistance, double riverDistance, boolean beach) {
        public boolean urban() { return coastDistance >= 110 && riverDistance >= 32; }
        public boolean dryBeach() { return beach && halfHeight > SEA_LEVEL * 2; }
    }

    /** 大尺度陆块叠加低频海湾，河道采用连续弯曲的中心线；出生点周围保留陆地。 */
    public static Column sample(long seed, int x, int z) {
        // 在大陆噪声的中心控制点保留陆地，再扭曲采样坐标；不再叠加圆形距离场。
        double wx=x+noise(seed+31,x/850.0,z/850.0)*240;
        double wz=z+noise(seed+32,x/850.0,z/850.0)*240;
        double coast = continent(seed, wx / 2200.0, wz / 2200.0) * 1400
                + noise(seed + 1, x / 700.0, z / 700.0) * 180
                + noise(seed + 2, x / 190.0, z / 190.0) * 35 + 180;
        var city=MortalCityAtlas.district(seed,x,z);
        double inward=city.inward(x,z);
        // 沿海城市的长边与海湾共用同一弯曲基线。两端和远海淡出到大陆噪声，
        // 保证跨规划单元连续，同时给环路留出平地，沙滩不会被旧的陆地保底覆盖。
        double seaside=0;
        if(city.shape()==MortalCityAtlas.Shape.COAST){
            double u=city.along(x,z),v=city.across(x,z);
            double out=v-city.bend(u)-city.radius()*0.51;
            seaside=smooth(clamp((city.radius()*0.92+160-Math.abs(u))/360))
                    *smooth(clamp((out+200)/170))*smooth(clamp((1330-v)/320));
            double seaLine=94+12*noise(seed+151,u/180,city.gridZ())+6*noise(seed+152,u/76,city.gridX());
            double bay=(seaLine-out)*1.15;
            coast=Math.max(coast,(inward+105)*1.25);
            coast+=(bay-coast)*seaside;
        } else coast=Math.max(coast,(inward+105)*1.25);
        double shift = noise(seed + 7, 0, z / 950.0) * 280
                + noise(seed + 8, 0, z / 270.0) * 40;
        // 整条河道使用同一侧绕行，避免河心贴着城市中心摆动，切断公共设施用地。
        // 两侧河流分别求距离，河道平移后在分水线上仍然连续。
        double axis=1300+2800*Math.floor((x-1300)/2800.0);
        double river = Math.min(Math.abs(x-riverCenter(axis,shift)),Math.abs(x-riverCenter(axis+2800,shift)))
                - (28 + 12 * (noise(seed + 9, 0, z / 500.0) + 1));
        // 城外低洼处形成湖泊；用连续距离场接入岸坡，不在城区内部挖湖。
        double lake=(0.57-noise(seed+71,x/330.0,z/330.0))*420+Math.max(0,inward+220);
        river=Math.min(river,lake);
        // 岸型以低频场连续变化：宽沙滩、窄草岸和陡岸分别占据成片岸线。
        double shore = smooth(Math.max(0,Math.min(1,(noise(seed+41,x/430.0,z/430.0)+0.25)/0.65)));
        shore=Math.max(shore,seaside*0.97);
        double width = 5 + shore*85;
        double coastTop = coast < 0 ? SEA_LEVEL - Math.min(34, -coast * 0.075)
                : SEA_LEVEL + 4 * Math.min(1, coast / width);
        double riverTop = river < 0 ? SEA_LEVEL - Math.min(9, -river * 0.24)
                : SEA_LEVEL + 4 * Math.min(1, river / (8+shore*20));
        double top=Math.min(coastTop,riverTop);
        double rural=smooth(clamp(-inward/300));
        double inland=smooth(clamp((coast-95)/170))*smooth(clamp((river-30)/95));
        double hills=8+14*(noise(seed+81,x/170.0,z/170.0)+1)+5*noise(seed+82,x/65.0,z/65.0);
        double mountain=smooth(clamp((noise(seed+83,x/600.0,z/600.0)+0.15)/0.65));
        double ridge=1-Math.abs(noise(seed+84,x/230.0,z/230.0));
        top+=rural*inland*(hills+105*mountain*ridge*ridge);
        // 海底细尺度起伏打散等距深度条带，临水线渐隐，避免水面出现噪声孔洞。
        if(top<SEA_LEVEL) top += noise(seed+43,x/23.0,z/23.0)*0.65*Math.min(1,(SEA_LEVEL-top)/3);
        top=Math.max(26,top);
        boolean nearCoast=coast>=-35 && coast<width+8;
        boolean nearRiver=river>=-8 && river<30;
        double edge=nearCoast ? (width-coast)/14 : (28-river)/10;
        double sandChance=Math.max(0,Math.min(1,edge))*Math.max(0,Math.min(1,(shore-0.28)/0.4));
        boolean sand=(nearCoast || nearRiver) && (hash(seed+45,x,z)>>>11)*0x1.0p-53<sandChance;
        int half=(int)Math.floor(top*2);
        // 草岸使用完整草方块；沙滩和水下沙砾继续保持半格坡面。
        if(!sand && half>=SEA_LEVEL*2) half=Math.min(416,(half+1)/2*2);
        return new Column(half, coast, river, sand);

    }

    /** 临近中心的河流沿城区侧面流过，仍保留原有曲流。 */
    private static double riverCenter(double axis,double shift){
        double center=Math.rint(axis/MortalCityAtlas.SPACING)*MortalCityAtlas.SPACING;
        double offset=axis-center;
        double sign=Math.copySign(1,offset);
        double shifted=Math.abs(offset)+sign*shift;
        return center+sign*(shifted<820?510+Math.max(0,shifted+320)*310/1140:shifted);
    }

    /** 滨海环路外侧设置连续木步道，分出通往沙滩的短栈道。 */
    static boolean boardwalk(long seed,int x,int z) {
        var city=MortalCityAtlas.district(seed,x,z);
        if(city.shape()!=MortalCityAtlas.Shape.COAST)return false;
        double u=city.along(x,z);
        if(Math.abs(u)>city.radius()*0.92-250)return false;
        double out=city.across(x,z)-city.bend(u)-city.radius()*0.51;
        if(out< -1 || out>66)return false;
        if(out<7)return true;
        // 每段各有一个错位的下滩口。末端拓宽为休憩平台，留出临水的湿沙带。
        int section=Math.floorDiv((int)u+72,144);
        long h=hash(city.nameSeed(),section,71);
        int shift=section==0?0:Math.floorMod(h,55)-27;
        int distance=Math.abs((int)u-144*section-shift);
        int end=43+Math.floorMod(h>>>12,20);
        return out<=end && (distance<=2 || out>end-8 && distance<=5);
    }

    /** 建筑完整占地必须落在可建设带内；细网格加安全余量避免海湾从检查点之间穿入。 */
    public static boolean buildable(long seed, MortalCityLayout.Rect bounds) {
        for (int x = bounds.x(); x <= bounds.maxX(); x += 8)
            for (int z = bounds.z(); z <= bounds.maxZ(); z += 8)
                if (!safe(sample(seed, x, z))) return false;
        for (int x = bounds.x(); x <= bounds.maxX(); x += 8)
            if (!safe(sample(seed, x, bounds.maxZ()))) return false;
        for (int z = bounds.z(); z <= bounds.maxZ(); z += 8)
            if (!safe(sample(seed, bounds.maxX(), z))) return false;
        return safe(sample(seed, bounds.maxX(), bounds.maxZ()));
    }

    /** 为采样间距与建筑边缘留出额外缓冲。 */
    private static boolean safe(Column c) { return c.coastDistance >= 126 && c.riverDistance >= 48; }

    /** 可重复坐标散列，也用于组件的稳定随机选址。 */
    public static long hash(long seed, int x, int z) {
        long v = seed ^ (x * 341873128712L) ^ (z * 132897987541L);
        v = (v ^ (v >>> 30)) * 0xbf58476d1ce4e5b9L;
        v = (v ^ (v >>> 27)) * 0x94d049bb133111ebL;
        return v ^ (v >>> 31);
    }

    /** 只约束大陆层原点的控制点，出生陆地仍遵循同一套插值与海湾噪声。 */
    private static double continent(long seed,double x,double z) {
        int ix=(int)Math.floor(x),iz=(int)Math.floor(z);
        double tx=smooth(x-ix),tz=smooth(z-iz);
        double a=landValue(seed,ix,iz),b=landValue(seed,ix+1,iz);
        double c=landValue(seed,ix,iz+1),d=landValue(seed,ix+1,iz+1);
        return (a+(b-a)*tx)*(1-tz)+(c+(d-c)*tx)*tz;
    }
    /** 出生点对应的控制点固定为高陆地，其余控制点完全由种子决定。 */
    private static double landValue(long seed,int x,int z) { return x==0 && z==0 ? 0.8 : value(seed,x,z); }

    /** 平滑值噪声，使用世界坐标保证正负坐标和区块边缘连续。 */
    public static double noise(long seed, double x, double z) {
        int ix = (int)Math.floor(x), iz = (int)Math.floor(z);
        double tx = smooth(x - ix), tz = smooth(z - iz);
        double a = value(seed, ix, iz), b = value(seed, ix + 1, iz);
        double c = value(seed, ix, iz + 1), d = value(seed, ix + 1, iz + 1);
        return (a + (b-a)*tx)*(1-tz) + (c+(d-c)*tx)*tz;
    }
    /** 将散列映射到 [-1, 1)。 */
    private static double value(long seed, int x, int z) { return (hash(seed,x,z) >>> 11) * 0x1.0p-52 - 1; }
    /** 限制过渡因子，保证城区和水岸不被山地抬高。 */
    private static double clamp(double value){return Math.max(0,Math.min(1,value));}

    /** 三次平滑插值，使海岸及河道不出现格网折角。 */
    private static double smooth(double t) { return t*t*(3-2*t); }
}
