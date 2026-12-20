package com.qidate.qisplan2.ghost.domain;

import com.qidate.qisplan2.ghost.module.domain.GhostDomainGrowth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import java.util.*;

/**
 * 鬼域对抗的纯空间求解器。输入只有来源标识与位置、原始范围、形状和强度，
 * 不读取玩家、厉鬼、阵营或模块类型。每次都从原始范围求解，禁止迭代缩小。
 */
public final class GhostDomainConflict {
    private GhostDomainConflict() {}
    private static final double SHRINK_RATIO = 3;
    private static final double BREAK_RATIO = 9;

    private static final int LAST_GRADED = 6;
    /** 两方均在六级以内时按等级差，七级起只比较强度。 */
    private enum Contest { PEER, INVADE, SHRINK, BREAK }
    private static Contest contest(double strong, double weak) {
        if (strong <= weak) return Contest.PEER;
        int grade = GhostDomainGrowth.gradeFor(strong);
        if (grade <= LAST_GRADED) {
            return switch (grade - GhostDomainGrowth.gradeFor(weak)) {
                case 0 -> Contest.PEER;
                case 1 -> Contest.SHRINK;
                default -> Contest.BREAK;
            };
        }
        if (strong >= BREAK_RATIO * weak) return Contest.BREAK;
        return strong >= SHRINK_RATIO * weak ? Contest.SHRINK : Contest.INVADE;
    }
    public static boolean crushes(double strong, double weak) {
        return contest(strong, weak) == Contest.BREAK;
    }

    /** 球体为 1，圆柱为 0；与鬼域网络形状协议一致。 */
    public record Node(UUID id, Vec3 center, double radius, double strength, int shape, UUID source,
                       UUID region, List<AABB> isolation) {
        /** 不需要隔绝裁剪的旧几何调用。 */
        public Node(UUID id,Vec3 center,double radius,double strength,int shape,UUID source) {
            this(id,center,radius,strength,shape,source,null,null);
        }
        /** 适配层提供隔绝空间快照；null 为仅做分组的客户端节点。 */
        public Node inIsolation(UUID region,List<AABB> boxes) {
            return new Node(id,center,radius,strength,shape,source,region,boxes);
        }
        /** 不同隔绝空间完全不参与对抗，包括内外两个方向。 */
        public boolean sameSpace(Node other) { return Objects.equals(region,other.region); }
        /** 旧调用未提供来源时按独立来源处理，不能因缺省值互相豁免。 */
        public Node(UUID id,Vec3 center,double radius,double strength,int shape) {
            this(id,center,radius,strength,shape,id);
        }
        /** 来源由宿主适配层提供；不读取具体实体类型、模块种类或阵营。 */
        public boolean sameSource(Node other) { return source.equals(other.source); }
        public Node {
            Objects.requireNonNull(id);
            if (isolation != null) isolation=List.copyOf(isolation);
            if (source == null) source=id;
            if (!Double.isFinite(radius) || radius < 0 || !Double.isFinite(strength) || strength < 0)
                throw new IllegalArgumentException("Invalid domain conflict input");
        }
        /** 对给定范围执行真实几何包含查询，圆柱沿用框架的无限高度。 */
        public boolean contains(Vec3 point, double extent) {
            if (extent<=0) return false;
            if (isolation != null) {
                boolean inside=false;
                for(int i=0;i<isolation.size();i++)if(isolation.get(i).contains(point)){inside=true;break;}
                if (inside != (region != null)) return false;
            }
            double dx = point.x - center.x, dz = point.z - center.z, dy = shape == 1 ? point.y - center.y : 0;
            return dx * dx + dy * dy + dz * dz <= extent * extent;
        }
    }
    /** 以查询方为视角。半径取所有对手共同结算后的值，单挑关系只解释本对的作用。 */
    public enum Outcome { SHARED, INNER, OUTER, INVADING, INVADED, SHRINKING, SHRUNK, BREAKING, BROKEN }
    public record Duel(UUID opponent, Outcome outcome, boolean graded, double ratio,
                       boolean coversWeakSource, boolean stillOverlaps) {}

    /** 不可变结算结果同时供归属、边界、能力和客户端表现使用。 */
    public static final class Result {
        private final List<Node> nodes;
        private final Map<UUID,Double> radii;
        private final Map<UUID,Set<UUID>> cuts;
        private final Map<UUID,Double> cores;
        private Result(List<Node> nodes,Map<UUID,Double> radii,Map<UUID,Set<UUID>> cuts, Map<UUID,Double> cores) {
            this.cores = Map.copyOf(cores);
            this.nodes=List.copyOf(nodes);this.radii=Map.copyOf(radii);
            Map<UUID,Set<UUID>> copy=new HashMap<>();cuts.forEach((id,set)->copy.put(id,Set.copyOf(set)));this.cuts=Map.copyOf(copy);
        }
        public List<Node> nodes(){return nodes;}
        /** 仅由诊断按需读取。即使弱方缩小后已分离，仍要显示造成收缩的对手。 */
        public List<Duel> duels(UUID id) {
            Node self = null;
            for (var n : nodes) if (n.id().equals(id)) { self = n; break; }
            if (self == null) return List.of();
            var result = new ArrayList<Duel>();
            for (var other : nodes) {
                if (self.sameSource(other) || !self.sameSpace(other)) continue;
                boolean ahead = self.strength() >= other.strength();
                var strong = ahead ? self : other;
                var weak = ahead ? other : self;
                double outer = radius(strong.id()), inner = radius(weak.id());
                if (outer <= 0 || weak.radius() <= 0 || !overlaps(strong,outer,weak,weak.radius())) continue;
                boolean covered = strong.contains(weak.center(),outer);
                boolean touching = inner > 0 && overlaps(strong,outer,weak,inner);
                var mode = contest(strong.strength(),weak.strength());
                Outcome outcome;
                if (mode == Contest.BREAK && covered) {
                    outcome = ahead ? Outcome.BREAKING : Outcome.BROKEN;
                } else if (inner <= 0) continue;
                else if (mode == Contest.SHRINK || mode == Contest.BREAK) {
                    outcome = ahead ? Outcome.SHRINKING : Outcome.SHRUNK;
                } else if (!touching) continue;
                else if (strong.strength() == weak.strength() || (mode == Contest.INVADE && cuts(strong.id(),weak.id()))) {
                    outcome = cuts(id,other.id()) ? Outcome.OUTER : cuts(other.id(),id) ? Outcome.INNER : Outcome.SHARED;
                } else outcome = ahead ? Outcome.INVADING : Outcome.INVADED;
                result.add(new Duel(other.id(),outcome,GhostDomainGrowth.gradeFor(strong.strength()) <= LAST_GRADED,
                        weak.strength()==strong.strength()?1:strong.strength()/weak.strength(),covered,touching));
            }
            return List.copyOf(result);
        }

        /** 开域前只查当前有效范围，已被压爆的域、同源及隔绝另一侧均不参与。 */
        public double coveringStrength(UUID source, UUID region, Vec3 point) {
            double power = 0;
            for (var node : nodes) {
                if (!node.source().equals(source) && Objects.equals(node.region(), region)
                        && node.contains(point, radius(node.id()))) power = Math.max(power, node.strength());
            }
            return power;
        }

        /** 携带自身鬼域的来源可穿越相近或更弱的边界，普通过路者仍按进出设置判定。 */
        public boolean permitsSource(UUID boundary, UUID source, Vec3 from) {
            Node other = null;
            for (var node : nodes) if (node.id().equals(boundary)) { other = node; break; }
            if (other == null) return false;
            for (var own : nodes) {
                if (!own.source().equals(source) || !own.sameSpace(other) || !own.contains(from, radius(own.id()))) continue;
                var mode = contest(other.strength(),own.strength());
                if (mode == Contest.PEER || mode == Contest.INVADE) return true;
            }
            return false;
        }

        public double radius(UUID id){return radii.getOrDefault(id,0D);}
        /** 需要从本域中扣除的真实空间；不因相机或目标位于哪一侧改变。 */
        public boolean cuts(UUID owner,UUID other){return cuts.getOrDefault(owner,Set.of()).contains(other);}
        /** 双向裁剪仅出现在同级入侵。强方扣掉弱方核心，弱方只在核心外扣掉强方。 */
        public double core(UUID id){return cores.getOrDefault(id,0D);}
        public double cutRadius(Node owner, Node other){
            return owner.strength()>other.strength() && cuts(other.id(),owner.id()) ? core(other.id()) : radius(other.id());
        }
        public double protectedRadius(Node owner, Node other){
            return owner.strength()<other.strength() && cuts(other.id(),owner.id()) ? core(owner.id()) : 0;
        }
        private boolean excluded(Node owner,Node other,Vec3 point){
            return cuts(owner.id(),other.id()) && other.contains(point,cutRadius(owner,other))
                    && !owner.contains(point,protectedRadius(owner,other));
        }
        /** 几何覆盖与空间扣除后的归属，不使用“高等级全屏覆盖”。 */
        public boolean owns(UUID id,Vec3 point) {
            Node node=nodes.stream().filter(n->n.id().equals(id)).findFirst().orElse(null);
            if(node==null||!node.contains(point,radius(id)))return false;
            for(Node other:nodes)if(excluded(node,other,point))return false;
            return true;
        }
        /** 只在本域真实外边界检查进出；被其他域割出的内部边缘不是外域的囚笼。 */
        public int crossings(UUID id,Vec3 from,Vec3 to) {
            Node node=nodes.stream().filter(n->n.id().equals(id)).findFirst().orElse(null);
            if(node==null||radius(id)<=0)return 0;
            Vec3 movement=to.subtract(from),delta=movement,offset=from.subtract(node.center());
            if(node.shape()==0){delta=new Vec3(delta.x,0,delta.z);offset=new Vec3(offset.x,0,offset.z);}
            var points=new TreeSet<Double>();
            double a=delta.lengthSqr(),b=offset.dot(delta),c=offset.lengthSqr()-radius(id)*radius(id);
            double discriminant=b*b-a*c;
            if(a>=1e-16 && discriminant>0) {
                double root=Math.sqrt(discriminant);
                addCrossing(points,(-b-root)/a); addCrossing(points,(-b+root)/a);
            }
            // 隔绝边界也是真实边界。按所有长方体交点分段，内部拼接面不会制造进出。
            if(node.isolation()!=null)for(var box:node.isolation())boxCrossings(points,box,from,movement);
            var ordered=new ArrayList<>(points); int result=0;
            for(int i=0;i<ordered.size();i++) {
                double t=ordered.get(i);
                double left=i==0?(t>0?t/2:-1e-7):(ordered.get(i-1)+t)/2;
                double right=i+1==ordered.size()?(t<1?(t+1)/2:1+1e-7):(t+ordered.get(i+1))/2;
                boolean before=node.contains(from.add(movement.scale(left)),radius(id));
                boolean after=node.contains(from.add(movement.scale(right)),radius(id));
                if(before==after)continue;
                Vec3 point=from.add(movement.scale(t));
                boolean cut=false;
                for(Node other:nodes)if(excluded(node,other,point)){cut=true;break;}
                if(!cut)result|=after?1:2;
            }
            return result;
        }
        /** 等强交界由各个独立来源均分。 */
        public double weight(UUID id,Vec3 point) {
            if(!owns(id,point))return 0;
            Node self=nodes.stream().filter(n->n.id().equals(id)).findFirst().orElseThrow();
            int count=0;
            for (Node node:nodes)
                if((node.id().equals(self.id()) || !node.sameSource(self))
                        && node.sameSpace(self) && node.strength() == self.strength()
                        && owns(node.id(),point)) {

                    count++;
                }
            return 1D / Math.max(1, count);
        }
    }
    /** 成对独立求解并采用最严格的范围限制，结果与注册顺序无关。 */
    public static Result solve(Collection<Node> input) {
        List<Node> nodes=input.stream().sorted(Comparator.comparing(Node::id)).toList();
        Map<UUID,Double> radii=new HashMap<>();Map<UUID,Set<UUID>> cuts=new HashMap<>();
        Map<UUID,Double> cores=new HashMap<>();
        nodes.forEach(n -> { radii.put(n.id(), n.radius()); cuts.put(n.id(), new HashSet<>()); });
        // 强者先结算。中间域只在自身剩余范围内影响下一个域，不用原始半径隔空压爆源头。
        var ranked = nodes.stream().sorted(Comparator.comparingDouble(Node::strength).reversed()).toList();
        for (int j = 1; j < ranked.size(); j++) {
            var weak = ranked.get(j);
            for (int i = 0; i < j; i++) {
                var strong = ranked.get(i);
                double extent = radii.get(strong.id());
                if (extent <= 0 || !strong.sameSpace(weak) || strong.sameSource(weak)
                        || !overlaps(strong, extent, weak, weak.radius())) continue;
                var mode = contest(strong.strength(), weak.strength());
                if (mode == Contest.BREAK && strong.contains(weak.center(), extent)) {
                    radii.put(weak.id(), 0D);
                    break;
                }
                if (mode == Contest.SHRINK || mode == Contest.BREAK) {
                    double fraction = Math.min(1 / SHRINK_RATIO, weak.strength() / strong.strength());
                    limit(radii, weak, weak.radius() * fraction);
                }
            }
        }
        // 领地扣除只使用最终范围，既不重复缩小，也不让已破碎的域留下空洞。
        for (int i = 0; i < ranked.size(); i++) {
            var strong = ranked.get(i);
            double outer = radii.get(strong.id());
            if (outer <= 0) continue;
            for (int j = i + 1; j < ranked.size(); j++) {
                var weak = ranked.get(j);
                double inner = radii.get(weak.id());
                if (inner <= 0 || !strong.sameSpace(weak) || strong.sameSource(weak)
                        || !overlaps(strong, outer, weak, inner)) continue;
                if (strong.strength() == weak.strength()) {
                    if (encloses(strong, outer, weak, inner)) cuts.get(strong.id()).add(weak.id());
                    if (encloses(weak, inner, strong, outer)) cuts.get(weak.id()).add(strong.id());
                    continue;
                }
                var mode = contest(strong.strength(), weak.strength());
                if (mode == Contest.PEER) {
                    // 保留源头核心和交界外的全部领地。相交的多个同级强方共用一个核心。
                    cuts.get(weak.id()).add(strong.id());
                    double core = Math.min(outer,inner) * .5;
                    if (overlaps(strong,outer,weak,core)) {
                        cores.merge(weak.id(),core,Math::min);
                        cuts.get(strong.id()).add(weak.id());
                    }
                    continue;
                }
                boolean nested = encloses(strong, outer, weak, inner)
                        || (mode != Contest.INVADE && strong.contains(weak.center(), outer)
                            && (!weak.contains(strong.center(), inner) || inner <= outer));
                if (nested) cuts.get(strong.id()).add(weak.id());
                else cuts.get(weak.id()).add(strong.id());
            }
        }
        return new Result(nodes,radii,cuts,cores);
    }
    /** 只保留本次线段中的精确交点。 */
    private static void addCrossing(Set<Double> points,double t) { if(t>=0 && t<=1)points.add(t); }
    /** 射线与长方体的 slab 求交；不按固定步长采样，支持跨越薄墙和不规则区域。 */
    private static void boxCrossings(Set<Double> points,AABB box,Vec3 from,Vec3 delta) {
        double lo=Double.NEGATIVE_INFINITY,hi=Double.POSITIVE_INFINITY;
        double[] starts={from.x,from.y,from.z},steps={delta.x,delta.y,delta.z};
        double[] mins={box.minX,box.minY,box.minZ},maxs={box.maxX,box.maxY,box.maxZ};
        for(int axis=0;axis<3;axis++) {
            if(Math.abs(steps[axis])<1e-16) { if(starts[axis]<mins[axis]||starts[axis]>=maxs[axis])return; continue; }
            double x=(mins[axis]-starts[axis])/steps[axis],y=(maxs[axis]-starts[axis])/steps[axis];
            lo=Math.max(lo,Math.min(x,y));hi=Math.min(hi,Math.max(x,y));
            if(lo>=hi)return;
        }
        addCrossing(points,lo);addCrossing(points,hi);
    }
    private static void limit(Map<UUID,Double> radii,Node node,double value){radii.compute(node.id(),(id,old)->Math.min(old,value));}
    private static boolean encloses(Node a, double outer, Node b, double inner) {
        return outer > inner && (a.shape() == 0 || b.shape() == 1) && a.contains(b.center(), outer - inner);
    }
    /** 只需判定正体积交集。圆柱沿竖直方向无限延伸，两个球体才需比较高度。 */
    private static boolean overlaps(Node a, double ra, Node b, double rb) {
        double dx = a.center().x - b.center().x;
        double dy = a.shape() == 1 && b.shape() == 1 ? a.center().y - b.center().y : 0;
        double dz = a.center().z - b.center().z;
        double reach = ra + rb;
        return dx * dx + dy * dy + dz * dz < reach * reach;
    }
}
