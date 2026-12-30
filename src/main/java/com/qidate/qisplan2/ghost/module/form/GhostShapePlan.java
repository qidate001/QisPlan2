package com.qidate.qisplan2.ghost.module.form;

import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.GhostRevival;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/** 从平铺组成生成独立的外观快照。只同步有视觉意义的离散状态，不同步业务 NBT 或每刻变化的复苏值。 */
public record GhostShapePlan(GhostShape.Body body, Map<String,List<Mount>> mounts) {
    public record Mount(GhostShape.Socket socket, GhostShape.Part part, ResourceLocation asset) {}
    public record State(ResourceLocation id, int awake, boolean active, int mask) {}
    public static final GhostShapePlan EMPTY = new GhostShapePlan(GhostShape.STEVE, Map.of());

    public static List<State> snapshot(List<GhostModuleData.Entry> entries) {
        var states = new ArrayList<State>();
        for (var root : entries) {
            collect(states, root, root.id());
            var components = GhostModuleComponents.read(root);
            if (!components.isEmpty()) {
                var ordered = new ArrayList<>(components);
                Collections.sort(ordered);
                for (var id : ordered) collect(states, root, id);
            }
        }
        return List.copyOf(states);
    }

    private static void collect(List<State> states, GhostModuleData.Entry root, ResourceLocation id) {
        var module = GhostModuleRegistry.get(id);
        if (module == null) return;
        var form = module.form();
        var shape = form.shape();
        if (shape == GhostShape.DEFAULT) return;
        int awake = form.parts().awake(GhostRevival.of(root));
        var key = shape.stateKey();
        boolean own = id.equals(root.id());
        var data = own || (shape.selectionKey().isEmpty() && (key.isEmpty() || GhostModuleComponents.shared(key)))
                ? root : GhostModuleComponents.project(root,id);
        boolean active = !key.isEmpty() && data.customFlag(key);
        int saved = shape.selectionKey().isEmpty() ? 0 : data.customInt(shape.selectionKey());
        int mask = shape.selection().mask(awake,active,root.customInt("domainLayer"),saved);
        states.add(new State(id, awake, active, mask));
    }

    /** 失去模块的物品、方块仍有空壳。补充默认几何只影响本次绘制，不创建业务模块。 */
    public static GhostShapePlan carried(List<GhostModuleData.Entry> entries, ResourceLocation shell) {
        return carriedSnapshot(snapshot(entries),shell);
    }

    private static GhostShapePlan carriedSnapshot(List<State> states, ResourceLocation shell) {
        if (states.stream().anyMatch(s -> s.id.equals(shell))) return resolve(states);
        var withShell = new ArrayList<State>();
        withShell.add(new State(shell,0,false,0));
        withShell.addAll(states);
        return resolve(withShell);
    }

    /** 每个物品或方块渲染器只缓存最近的离散快照。复苏小数、刻字变化不会重复计算传播。 */
    public static final class Carrier {
        private final ResourceLocation shell;
        private List<State> previous;
        private GhostShapePlan plan;
        public Carrier(ResourceLocation shell) { this.shell = shell; }

        public GhostShapePlan update(List<GhostModuleData.Entry> entries) {
            var next = snapshot(entries);
            if (!next.equals(previous)) {
                plan = carriedSnapshot(next,shell);
                previous = next;
            }
            return plan;
        }
    }

    public static CompoundTag encode(List<State> states) {
        var rows = new ListTag();
        for (var state : states) {
            var tag = new CompoundTag();
            tag.putString("id",state.id.toString());
            tag.putInt("awake",state.awake);
            tag.putBoolean("active",state.active);
            tag.putInt("mask",state.mask);
            rows.add(tag);
        }
        var tag = new CompoundTag();
        tag.put("forms",rows);
        return tag;
    }

    public static GhostShapePlan decode(CompoundTag tag) {
        var states = new ArrayList<State>();
        for (var row : tag.getList("forms", Tag.TAG_COMPOUND)) {
            var data = (CompoundTag)row;
            var id = ResourceLocation.tryParse(data.getString("id"));
            if (id != null) states.add(new State(id,data.getInt("awake"),data.getBoolean("active"),data.getInt("mask")));
        }
        return resolve(states);
    }

    /** 只选择一个匹配区域。即使容量已经耗尽，也不能把剩余效果泄漏到低优先级区域。 */
    private static GhostShape.Region match(GhostShape.Body body, GhostShape.Part part) {
        GhostShape.Region best = null;
        int score = Integer.MIN_VALUE;
        for (var zone : body.regions()) {
            var affinity = part.affinities().get(zone.property());
            if (affinity == null || affinity <= score) continue;
            if (zone.points().stream().noneMatch(p -> p.accepts().equals(part.role()))) continue;
            best = zone;
            score = affinity;
        }
        return best;
    }

    /** 先选结构，再按语义逐一消耗插槽。一个位置最多一个部件，部件不查询其他声明。 */
    public static GhostShapePlan resolve(List<State> states) {
        if (states.isEmpty()) return EMPTY;
        var body = GhostShape.STEVE;
        State owner = null;
        var shapes = new LinkedHashMap<State,GhostShape>();
        for (var state : states) {
            var module = GhostModuleRegistry.get(state.id);
            if (module == null) continue;
            var shape = module.form().shape();
            shapes.put(state,shape);
            var candidate = state.active && shape.activeBody()!=null ? shape.activeBody() : shape.body();
            if (owner == null || candidate.priority() > body.priority()) {
                body = candidate;
                owner = state;
            }
        }
        var ordered = new LinkedHashSet<>(body.sockets());
        for (var zone : body.regions()) ordered.addAll(zone.points());
        var used = new HashMap<GhostShape.Region,Integer>();
        var assigned = new HashMap<GhostShape.Socket,Mount>();
        for (var entry : shapes.entrySet()) {
            var state = entry.getKey();
            for (var part : entry.getValue().parts()) {
                if (part.onlyWhenMounted() && state.equals(owner)) continue;
                int count = part.perAwake() ? Math.clamp(state.awake,1,part.copies()) : part.copies();
                var zone = match(body,part);
                var points = zone == null ? body.sockets() : zone.points();
                if (zone != null) count = Math.min(count,zone.limit()-used.getOrDefault(zone,0));
                int index = 0;
                for (var socket : points) {
                    if (count <= 0) break;
                    if (assigned.containsKey(socket) || !socket.accepts().equals(part.role())) continue;
                    boolean active = index<32 ? (state.mask & (1<<index))!=0 : state.active;
                    var asset = active && part.activeAsset()!=null ? part.activeAsset() : part.asset();
                    assigned.put(socket,new Mount(socket,part,asset));
                    index++;
                    count--;
                }
                if (zone != null) used.merge(zone,index,Integer::sum);
            }
        }
        // 绘制顺序由骨架定义，切换主声明不能让同一骨骼上的透明效果抢在实体部件前面。
        var mounts = new HashMap<String,List<Mount>>();
        for (var socket : ordered) {
            var mount = assigned.remove(socket);
            if (mount != null) mounts.computeIfAbsent(socket.bone(),k -> new ArrayList<>()).add(mount);
        }
        mounts.replaceAll((k,v) -> List.copyOf(v));
        return new GhostShapePlan(body,Map.copyOf(mounts));
    }
}
