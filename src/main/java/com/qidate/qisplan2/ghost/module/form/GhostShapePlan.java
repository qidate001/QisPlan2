package com.qidate.qisplan2.ghost.module.form;

import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.GhostRevival;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.composition.GhostComponentDomains;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/** 从平铺组成生成独立的外观快照。只同步有视觉意义的离散状态，不同步业务 NBT 或每刻变化的复苏值。 */
public record GhostShapePlan(GhostShape.Body body, Map<String,List<Mount>> mounts,
                             List<ResourceLocation> materials) {
    public GhostShapePlan(GhostShape.Body body, Map<String,List<Mount>> mounts) {
        this(body,mounts,List.of());
    }
    public record Mount(GhostShape.Socket socket, GhostShape.Part part, ResourceLocation asset, GhostShapePlan child) {}
    public record State(ResourceLocation id, int awake, boolean active, int mask, ResourceLocation variant, int rank) {
        public State(ResourceLocation id, int awake, boolean active, int mask) {
            this(id,awake,active,mask,null,Integer.MAX_VALUE);
        }
    }
    public static final GhostShapePlan EMPTY = new GhostShapePlan(GhostShape.STEVE, Map.of());

    public static List<State> snapshot(List<GhostModuleData.Entry> entries) {
        var readings = new ArrayList<Reading>();
        for (var root : entries) {
            collect(readings, root, root.id());
            var components = GhostModuleComponents.read(root);
            if (!components.isEmpty()) {
                var ordered = new ArrayList<>(components);
                Collections.sort(ordered);
                for (var id : ordered) collect(readings, root, id);
            }
        }
        if (readings.isEmpty()) return List.of();
        // 顺序决定同分主体；另算实际强度排名，不把每刻变化的强度小数写入同步包。
        var ranked = new ArrayList<>(readings);
        ranked.sort(Comparator.comparingDouble(Reading::strength).reversed().thenComparing(Reading::source));
        int[] ranks = new int[ranked.size()];
        for (int index=0; index<ranked.size(); index++) ranks[ranked.get(index).index] = index;
        var states = new ArrayList<State>(readings.size());
        for (var reading : readings) {
            var s = reading.state;
            states.add(new State(s.id,s.awake,s.active,s.mask,s.variant,ranks[reading.index]));
        }
        return List.copyOf(states);
    }

    private record Reading(int index, ResourceLocation source, State state, double strength) {}

    private static void collect(List<Reading> readings, GhostModuleData.Entry root, ResourceLocation id) {
        var module = GhostModuleRegistry.get(id);
        if (module == null) return;
        var form = module.form();
        boolean own = id.equals(root.id());
        var data = own ? root : GhostModuleComponents.project(root,id);
        var options = data.hasCustomKey(GhostFormOverride.KEY) ? GhostFormOverride.read(data) : null;
        var model = options == null ? id : GhostFormOverride.model(id,options);
        var visual = model.equals(id) ? form : GhostModuleRegistry.get(model).form();
        var shape = visual.shape();
        if (shape == GhostShape.DEFAULT) return;
        int awake = options != null && options.contains("awake") ? Math.clamp(options.getInt("awake"),0,32)
                : visual.parts().awake(GhostRevival.of(root));
        // 借来的形态不能把原模块碰巧同名的业务字段解释为自己的状态。
        var key = shape.stateKey();
        boolean active = options != null && options.contains("active") ? options.getBoolean("active")
                : !key.isEmpty() && (model.equals(id) || GhostModuleComponents.shared(key)) && data.customFlag(key);
        int saved = !model.equals(id) || shape.selectionKey().isEmpty() ? 0 : data.customInt(shape.selectionKey());
        int mask = options != null && options.contains("mask") ? options.getInt("mask")
                : shape.selection().mask(awake,active,root.customInt("domainLayer"),saved);
        var variant = shape.variant();
        var asset = variant==null ? null : variant.select().apply(
                options != null && options.contains("variant") ? options.getString("variant")
                : model.equals(id) && data.hasCustomKey(variant.key()) ? data.customString(variant.key()) : null);
        // 材质竞争仍按原模块的实际强度排名，不能从模型提供者借用部件加成。
        int layers = 0;
        if (form.parts().stackWithDomain() && root.customFlag("domainOpen")) {
            String geometry = root.customString("domainGeometry");
            if (geometry.isEmpty() ? own : geometry.equals(id.toString()))
                layers = Math.clamp(root.customInt("domainLayer"),0,GhostComponentDomains.unlockedLayers(root,id));
        }
        double unit = GhostComponentDomains.strength(root,id);
        double actual = form.parts()==GhostParts.SINGLE ? unit
                : form.parts().resolve(GhostRevival.of(root),unit,layers).actual();
        readings.add(new Reading(readings.size(),id,new State(model,awake,active,mask,asset,0),actual));
    }

    /** 失去模块的物品、方块仍有空壳。补充默认几何只影响本次绘制，不创建业务模块。 */
    public static GhostShapePlan carried(List<GhostModuleData.Entry> entries, ResourceLocation shell) {
        return carriedSnapshot(snapshot(entries),shell,false);
    }

    private static GhostShapePlan carriedSnapshot(List<State> states, ResourceLocation shell, boolean fixed) {
        var anchor = fixed ? shell : null;
        if (states.stream().anyMatch(s -> s.id.equals(shell))) return resolve(states,anchor);
        var withShell = new ArrayList<State>();
        withShell.add(new State(shell,0,false,0));
        withShell.addAll(states);
        return resolve(withShell,anchor);
    }

    /** 每个物品或方块渲染器只缓存最近的离散快照。复苏小数、刻字变化不会重复计算传播。 */
    public static final class Carrier {
        private final ResourceLocation shell;
        private List<State> previous;
        private GhostShapePlan plan;
        private final boolean fixed;
        public Carrier(ResourceLocation shell) { this(shell,false); }
        /** 区块网格已经绘制本体时，其他结构只能贡献附件，避免错用另一套骨骼的坐标。 */
        public Carrier(ResourceLocation shell, boolean fixed) {
            this.shell = shell;
            this.fixed = fixed;
        }

        public GhostShapePlan update(List<GhostModuleData.Entry> entries) {
            var next = snapshot(entries);
            if (!next.equals(previous)) {
                plan = carriedSnapshot(next,shell,fixed);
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
            tag.putInt("rank",state.rank);
            if (state.variant!=null) tag.putString("variant",state.variant.toString());
            rows.add(tag);
        }
        var tag = new CompoundTag();
        tag.put("forms",rows);
        return tag;
    }

    public static GhostShapePlan decode(CompoundTag tag) {
        return decode(tag,null);
    }

    /** 已固定在世界表面的外壳保留自身坐标系，其他组成仍然参与挂点匹配。 */
    public static GhostShapePlan decode(CompoundTag tag, ResourceLocation shell) {
        var states = new ArrayList<State>();
        for (var row : tag.getList("forms", Tag.TAG_COMPOUND)) {
            var data = (CompoundTag)row;
            var id = ResourceLocation.tryParse(data.getString("id"));
            if (id != null) states.add(new State(id,data.getInt("awake"),data.getBoolean("active"),data.getInt("mask"),
                    data.contains("variant") ? ResourceLocation.tryParse(data.getString("variant")) : null,data.getInt("rank")));
        }
        return shell==null ? resolve(states) : carriedSnapshot(states,shell,true);
    }

    public static GhostShapePlan resolve(List<State> states) {
        return resolve(states,null);
    }

    private static GhostShapePlan resolve(List<State> states, ResourceLocation anchor) {
        return GhostShapeTree.assemble(states,anchor);
    }
}
