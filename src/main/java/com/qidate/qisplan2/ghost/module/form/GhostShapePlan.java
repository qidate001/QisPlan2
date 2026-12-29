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
        var free = new LinkedHashSet<>(body.sockets());
        var assigned = new HashMap<GhostShape.Socket,Mount>();
        for (var entry : shapes.entrySet()) {
            var state = entry.getKey();
            for (var part : entry.getValue().parts()) {
                if (part.onlyWhenMounted() && state.equals(owner)) continue;
                int count = part.perAwake() ? Math.clamp(state.awake,1,part.copies()) : part.copies();
                int index = 0;
                for (var it=free.iterator(); it.hasNext() && count>0;) {
                    var socket = it.next();
                    if (!socket.accepts().equals(part.role())) continue;
                    boolean active = index<32 ? (state.mask & (1<<index))!=0 : state.active;
                    var asset = active && part.activeAsset()!=null ? part.activeAsset() : part.asset();
                    assigned.put(socket,new Mount(socket,part,asset));
                    index++;
                    it.remove();
                    count--;
                }
            }
        }
        // 绘制顺序由骨架定义，切换主声明不能让同一骨骼上的透明效果抢在实体部件前面。
        var mounts = new HashMap<String,List<Mount>>();
        for (var socket : body.sockets()) {
            var mount = assigned.remove(socket);
            if (mount != null) mounts.computeIfAbsent(socket.bone(),k -> new ArrayList<>()).add(mount);
        }
        mounts.replaceAll((k,v) -> List.copyOf(v));
        return new GhostShapePlan(body,Map.copyOf(mounts));
    }
}
