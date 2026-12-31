package com.qidate.qisplan2.ghost.module.form;

import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

import static com.qidate.qisplan2.ghost.module.form.GhostShape.*;
import static com.qidate.qisplan2.ghost.module.form.GhostShapePlan.*;

/** 只对离散外观快照求解。形态树不改变逻辑融合关系，也不把其他组成暴露给模块。 */
final class GhostShapeTree {
    private GhostShapeTree() {}

    private record Form(State state, Body body, List<Part> parts) {}

    /** 临时节点只在求解期间可变。挂点和区域容量按节点独立，同一骨名不会串到别的模型。 */
    private static final class Node {
        final Form form;
        final int depth;
        final float scale;
        final Map<Socket,Node> children = new LinkedHashMap<>();
        final Map<Socket,Mount> slots = new HashMap<>();
        final Map<Region,Integer> used = new HashMap<>();

        Node(Form form, int depth, float scale) {
            this.form = form;
            this.depth = depth;
            this.scale = scale;
        }

        GhostShapePlan freeze(List<ResourceLocation> materials) {
            var order = new LinkedHashSet<>(form.body.sockets());
            for (var zone : form.body.regions()) order.addAll(zone.points());
            var byBone = new LinkedHashMap<String,List<Mount>>();
            for (var point : order) {
                var mount = slots.get(point);
                if (mount==null) continue;
                var child = children.get(point);
                if (child!=null)
                    mount = new Mount(point,mount.part(),mount.asset(),child.freeze(materials));
                byBone.computeIfAbsent(point.bone(),k -> new ArrayList<>()).add(mount);
            }
            byBone.replaceAll((bone,list) -> List.copyOf(list));
            return new GhostShapePlan(form.body,Collections.unmodifiableMap(byBone),materials);
        }
    }

    private record Fit(Form form, Part part, Node parent, Socket socket, double quality) {}
    private record Zone(Node node, Region region, int affinity) {}

    static GhostShapePlan assemble(List<State> states, ResourceLocation anchor) {
        var forms = new ArrayList<Form>();
        for (var state : states) {
            var module = GhostModuleRegistry.get(state.id());
            if (module==null) continue;
            var shape = module.form().shape();
            var body = state.active() && shape.activeBody()!=null ? shape.activeBody() : shape.body();
            if (shape.variant()!=null && state.variant()!=null) body = body.withAsset(state.variant());
            forms.add(new Form(state,body,shape.parts()));
        }
        // 分别尝试各个可行的根。每件完整结构最多加 6 分，总加分封顶，防止小物件反客为主。
        Tree best = null;
        for (var form : forms) {
            if (anchor!=null && !anchor.equals(form.state.id())) continue;
            if (best!=null && form.body.priority()+16 <= best.score()) continue;
            var tree = new Tree(form);
            tree.build(forms);
            if (best==null || tree.score()>best.score()) best = tree;
        }
        if (best==null) return EMPTY;
        // 先挂上的部件未必更靠近根。稳定排序后，同性质、同深度按接入顺序分配。
        best.nodes.sort(Comparator.comparingInt(node -> node.depth));
        best.decorate(forms);
        return best.finish(forms);
    }

    private static final class Tree {
        final List<Node> nodes = new ArrayList<>();
        final Set<Form> placed = Collections.newSetFromMap(new IdentityHashMap<>());
        double bonus;

        Tree(Form root) {
            nodes.add(new Node(root,0,1));
            placed.add(root);
        }

        double score() { return nodes.getFirst().form.body.priority()+Math.min(16,bonus); }

        /** 每轮只把未安置的结构接到已连接的节点上，天然无环。优先保留能继续接纳其他部件的结构。 */
        void build(List<Form> forms) {
            // 当几种小件争用同一个位置时，优先接入还能容纳其他小件的结构。
            var expandable = Collections.newSetFromMap(new IdentityHashMap<Form,Boolean>());
            for (var candidate : forms) {
                for (var point : candidate.body.sockets()) {
                    if (forms.stream().anyMatch(f -> f!=candidate && !placed.contains(f)
                            && f.parts.stream().anyMatch(p -> p.structure() && point.accepts().equals(p.role())))) {
                        expandable.add(candidate);
                        break;
                    }
                }
            }
            while (placed.size()<forms.size()) {
                Fit best = null;
                for (var form : forms) {
                    if (placed.contains(form)) continue;
                    for (var part : form.parts) {
                        if (!part.structure()) continue;
                        for (var node : nodes) {
                            if (node.depth>=12) continue;
                            for (var point : node.form.body.sockets()) {
                                if (!point.accepts().equals(part.role()) || node.slots.containsKey(point)) continue;
                                float scale = node.scale*point.size();
                                if (scale<.08f || scale>4) continue;
                                double quality = 6 - Math.abs(Math.log(scale)) - node.depth*.15;
                                if (best==null || quality>best.quality || quality==best.quality
                                        && expandable.contains(form) && !expandable.contains(best.form))
                                    best = new Fit(form,part,node,point,quality);
                            }
                        }
                    }
                }
                if (best==null) break;
                var parent = best.parent;
                var child = new Node(best.form,parent.depth+1,parent.scale*best.socket.size());
                parent.children.put(best.socket,child);
                parent.slots.put(best.socket,new Mount(best.socket,best.part,best.form.body.asset(),null));
                nodes.add(child);
                placed.add(best.form);
                bonus += best.quality;
            }
        }

        /** 先完成整棵结构，再搜索所有可达区域。同分保留浅层优先的稳定遍历顺序。 */
        Zone match(Part part) {
            Zone best = null;
            for (var node : nodes) {
                for (var region : node.form.body.regions()) {
                    var score = part.affinities().get(region.property());
                    if (score==null || best!=null && score<=best.affinity) continue;
                    if (region.points().stream().anyMatch(s -> s.accepts().equals(part.role())))
                        best = new Zone(node,region,score);
                }
            }
            return best;
        }

        /** 普通表面可以依次分布在多个节点。性质传播只能进入唯一最佳区域，满额后不外溢。 */
        void decorate(List<Form> forms) {
            for (var form : forms) {
                boolean mounted = placed.contains(form);
                for (var part : form.parts) {
                    if (part.structure() || mounted && part.onlyWhenMounted()) continue;
                    int count = part.perAwake() ? Math.clamp(form.state.awake(),1,part.copies()) : part.copies();
                    var zone = match(part);
                    int index = 0;
                    if (zone!=null) {
                        var node = zone.node;
                        int free = zone.region.limit()-node.used.getOrDefault(zone.region,0);
                        index = fill(node,zone.region.points(),form.state,part,0,Math.min(count,free));
                        node.used.merge(zone.region,index,Integer::sum);
                    } else {
                        for (var node : nodes) {
                            index = fill(node,node.form.body.sockets(),form.state,part,index,count);
                            if (index>=count) break;
                        }
                    }
                    if (index>0) placed.add(form);
                }
            }
        }

        int fill(Node node, List<Socket> points, State state, Part part, int index, int limit) {
            for (var point : points) {
                if (index>=limit) break;
                if (node.slots.containsKey(point) || !point.accepts().equals(part.role())) continue;
                boolean active = index<32 ? (state.mask() & (1<<index))!=0 : state.active();
                var asset = active && part.activeAsset()!=null ? part.activeAsset() : part.asset();
                node.slots.put(point,new Mount(point,part,asset,null));
                index++;
            }
            return index;
        }

        /** 只向客户端交付没有显现的模型资源，材质包决定哪些部位可以接纳它。 */
        GhostShapePlan finish(List<Form> forms) {
            var materials = forms.stream().filter(f -> !placed.contains(f))
                    .sorted(Comparator.comparingInt(f -> f.state.rank()))
                    .map(f -> f.body.asset()).distinct().toList();
            return nodes.getFirst().freeze(materials);
        }
    }
}
