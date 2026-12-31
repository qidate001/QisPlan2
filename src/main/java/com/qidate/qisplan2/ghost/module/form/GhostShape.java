package com.qidate.qisplan2.ghost.module.form;

import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Map;

/** 声明自身的外形、能接收的部位和能提供的部件。这里没有宿主、其他模块或客户端类型。 */
public record GhostShape(Body body, String stateKey, Body activeBody, List<Part> parts,
                         String selectionKey, Selection selection, Variant variant) {
    /** 表现变体只能解释自己的一个字符串字段，返回可同步的资源标识。 */
    public record Variant(String key, java.util.function.Function<String,ResourceLocation> select) {}

    public GhostShape(Body body, String stateKey, Body activeBody, List<Part> parts,
                      String selectionKey, Selection selection) {
        this(body,stateKey,activeBody,parts,selectionKey,selection,null);
    }

    public GhostShape withVariant(String key, java.util.function.Function<String,ResourceLocation> select) {
        return new GhostShape(body,stateKey,activeBody,parts,selectionKey,selection,new Variant(key,select));
    }

    /** 模块只解释自己的选择值和共享层数。每一位表示同类部件是否使用激活外观。 */
    @FunctionalInterface
    public interface Selection {
        int mask(int awake, boolean active, int layers, int saved);
    }

    public GhostShape(Body body, String stateKey, Body activeBody, List<Part> parts) {
        this(body,stateKey,activeBody,parts,"",(awake,active,layers,saved) -> active ? -1 : 0);
    }

    public static final ResourceLocation HUMANOID = id("humanoid"), GEO = id("geo"),
            BAKED = id("baked"), GARMENT = id("garment"), PICTURE = id("picture"),
            ITEM = id("item"), FLAME = id("flame"), RIGID = id("rigid_geo");
    public static final ResourceLocation GRIP = id("grip"), FLESH = id("flesh"), RIM = id("rim"),
            CHAMBER = id("chamber"), WICK = id("wick"), PANEL = id("panel"),
            PIERCE = id("pierce"), TORSO = id("torso"), REST = id("rest");

    /** 性质是开放的语义标签。一个区域就是一道传播边界，不能沿父骨骼跳到相邻材质。 */
    public record Region(ResourceLocation property, int limit, List<Socket> points) {
        public Region {
            points = List.copyOf(points);
            if (limit <= 0 || points.isEmpty()) throw new IllegalArgumentException("Empty region");
        }
        public static Region local(ResourceLocation property, Socket point) {
            return new Region(property, 1, List.of(point));
        }
        public static Region cover(ResourceLocation property, Socket... points) {
            return new Region(property, points.length, List.of(points));
        }
    }

    public static final ResourceLocation SURFACE = id("surface"), ENERGY = id("energy");
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("qisplan2", path); }

    /** 坐标单位为模型像素。Geo 使用骨骼静止时的模型坐标，原版人形使用部位局部坐标。 */
    public record Socket(ResourceLocation accepts, String bone, float x, float y, float z, float size) {
        public Socket {
            if (!(size > 0) || !Float.isFinite(size)) throw new IllegalArgumentException("Invalid socket size");
        }
    }

    /** 原版烘焙模型以 (8,8,8) 为局部中心。先绕中心转向，再把中心移到形态坐标中。 */
    public record Piece(ResourceLocation asset, float x, float y, float z, float yaw) {}

    /** 结构优先级相同时保留主声明。动画键与能力请求使用相同的动作名。 */
    public record Body(ResourceLocation renderer, ResourceLocation asset, int priority, int color,
                       List<Socket> sockets, Map<String, Motion> actions, List<Region> regions,
                       List<Piece> pieces) {
        public Body(ResourceLocation renderer, ResourceLocation asset, int priority, int color,
                    List<Socket> sockets, Map<String, Motion> actions, List<Region> regions) {
            this(renderer,asset,priority,color,sockets,actions,regions,List.of());
        }
        /** 一个结构可以由多片原版模型拼成，挂点统一相对于整个结构的脚底。 */
        public static Body baked(int priority, List<Socket> sockets, Region zone, Piece first, Piece... rest) {
            var pieces = new java.util.ArrayList<Piece>();
            pieces.add(first);
            pieces.addAll(List.of(rest));
            return new Body(BAKED,first.asset(),priority,0xffffff,sockets,Map.of(),List.of(zone),pieces);
        }
        public Body(ResourceLocation renderer, ResourceLocation asset, int priority, int color,
                    List<Socket> sockets, Map<String, Motion> actions) {
            this(renderer,asset,priority,color,sockets,actions,List.of());
        }
        public Body withAsset(ResourceLocation value) {
            return new Body(renderer,value,priority,color,sockets,actions,regions,pieces);
        }
        public Body withRegions(Region... zones) {
            return new Body(renderer,asset,priority,color,sockets,actions,List.of(zones),pieces);
        }
        /** 静态基岩资源的标识相对于 geo/ 和 textures/，与承载方式无关。 */
        public static Body rigid(ResourceLocation asset, List<Socket> sockets) {
            return new Body(RIGID,asset,80,0xffffff,sockets,Map.of());
        }
        public Body {
            pieces = List.copyOf(pieces);
            regions = List.copyOf(regions);
            sockets = List.copyOf(sockets);
            actions = Map.copyOf(actions);
        }
        public static Body geo(ResourceLocation asset, List<Socket> sockets, Map<String, Motion> actions) {
            return new Body(GEO, asset, 100, 0xffffff, sockets, actions);
        }
    }

    public enum Motion { ONCE, HOLD, LOOP }

    /** 数量可以跟随已复苏部分。onlyWhenMounted 表示本体已经表现此特征，挂到别处才需要生成。 */
    public record Part(ResourceLocation role, ResourceLocation renderer, ResourceLocation asset,
                       ResourceLocation activeAsset, int color, int copies, boolean perAwake, boolean onlyWhenMounted,
                       Map<ResourceLocation,Integer> affinities, float pivotY, float pivotZ, boolean structure) {
        public Part(ResourceLocation role, ResourceLocation renderer, ResourceLocation asset,
                    ResourceLocation activeAsset, int color, int copies, boolean perAwake, boolean onlyWhenMounted,
                    Map<ResourceLocation,Integer> affinities, float pivotY) {
            this(role,renderer,asset,activeAsset,color,copies,perAwake,onlyWhenMounted,affinities,pivotY,0,false);
        }

        /** 结构挂载使用完整子模型。多个结构声明是同一件物体的备选安装方式。 */
        public Part asStructure(float y, float z) {
            return new Part(role,renderer,asset,activeAsset,color,1,false,true,affinities,y,z,true);
        }

        /** 握点属于被拿起的模型，接收方只提供手的位置与相对尺寸。 */
        public static Part grip(ResourceLocation closed, ResourceLocation open, float height) {
            return new Part(GRIP,RIGID,closed,open,0xffffff,1,false,true,Map.of(),height).asStructure(height,0);
        }
        public Part(ResourceLocation role, ResourceLocation renderer, ResourceLocation asset,
                    ResourceLocation activeAsset, int color, int copies, boolean perAwake, boolean onlyWhenMounted,
                    Map<ResourceLocation,Integer> affinities) {
            this(role,renderer,asset,activeAsset,color,copies,perAwake,onlyWhenMounted,affinities,0);
        }
        public Part(ResourceLocation role, ResourceLocation renderer, ResourceLocation asset,
                    ResourceLocation activeAsset, int color, int copies, boolean perAwake, boolean onlyWhenMounted) {
            this(role,renderer,asset,activeAsset,color,copies,perAwake,onlyWhenMounted,Map.of());
        }
        public Part {
            affinities = Map.copyOf(affinities);
            if (!Float.isFinite(pivotY) || !Float.isFinite(pivotZ)) throw new IllegalArgumentException("Invalid part pivot");
            if (copies < 1) throw new IllegalArgumentException("Invalid part count");
        }
    }

    public static final Body STEVE = new Body(HUMANOID,id("textures/modules/_shared/humanoid.png"),0,0xffffff,List.of(
            new Socket(SURFACE,"head",0,6,-4.15f,.72f),
            new Socket(SURFACE,"body",-2,-3,-2.15f,.8f), new Socket(SURFACE,"body",2,-3,-2.15f,.8f),
            new Socket(SURFACE,"right_arm",1,-5,-2.15f,.78f), new Socket(SURFACE,"left_arm",-1,-5,-2.15f,.78f),
            new Socket(SURFACE,"body",0,-8,-2.15f,.9f),
            new Socket(SURFACE,"right_leg",0,-4,-2.15f,.8f), new Socket(SURFACE,"left_leg",0,-4,-2.15f,.8f),
            new Socket(SURFACE,"head",-2,3,-4.15f,.6f), new Socket(SURFACE,"head",2,3,-4.15f,.6f),
            new Socket(GRIP,"left_arm",0,-9,-3,.78f), new Socket(GRIP,"right_arm",0,-9,-3,.78f),
            new Socket(TORSO,"body",0,0,0,1), new Socket(PIERCE,"body",0,-5,-2,.7f),
            new Socket(PANEL,"body",0,-6,-3.6f,.54f),
            new Socket(ENERGY,"right_arm",1,-9,0,10), new Socket(ENERGY,"left_arm",-1,-9,0,10),
            new Socket(ENERGY,"body",0,-4,-2.5f,8)), Map.of());
    public static final GhostShape DEFAULT = new GhostShape(STEVE);
    public GhostShape(Body body) { this(body, "", null, List.of()); }
    public GhostShape { parts = List.copyOf(parts); }
}
