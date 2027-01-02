package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.form.GhostParts;
import com.qidate.qisplan2.ghost.module.form.GhostFormOverride;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;

/** 融合后的平铺声明清单。仅主模块是实例，组成没有 UUID 或独立生命周期，仅保存强度、业务数据及鬼域数据。 */
public final class GhostModuleComponents {
    public static final String KEY="qisplan2:components";
    public static final String DATA="qisplan2:component_data";
    public static final String SHARED_STRENGTH="qisplan2:shared_strength";
    private static final String LEGACY="qisplan2:children";
    // 框架私有字段只在持久层与调度层流转。旧嵌套键也必须保护，防止写回时触发迁移。
    private static final List<String> PRIVATE_KEYS = List.of(KEY, DATA, SHARED_STRENGTH, LEGACY, GhostFormOverride.KEY, "qisplan2:player", "domainGeometry");

    /** 模块只能看到自己的业务数据。常规实例复用原有不可变快照，融合与玩家实例按快照缓存。 */
    public static GhostModuleData.Entry visible(GhostModuleData.Entry entry) {
        if (entry == null) return null;
        boolean filtered = false;
        for (var key : PRIVATE_KEYS) if (entry.hasCustomKey(key)) { filtered = true; break; }
        if (!filtered) return entry;
        var cache = views(entry);
        synchronized (cache) {
            if (cache.visible == null) cache.visible = entry.withCustomData(visibleData(entry.customData()));
            return cache.visible;
        }
    }

    /** 参数必须是已脱离存储的副本。 */
    public static CompoundTag visibleData(CompoundTag copy) {
        PRIVATE_KEYS.forEach(copy::remove);
        return copy;
    }

    /** 写回保留最新的私有状态，不信任调用者提供的同名键。 */
    public static CompoundTag mergeBusiness(CompoundTag current, CompoundTag requested) {
        var next = visibleData(requested.copy());
        for (var key : PRIVATE_KEYS) if (current.contains(key)) next.put(key, current.get(key).copy());
        return next;
    }

    public static final int MAX_COMPONENTS=32;
    private GhostModuleComponents() {}
    private static final ReferenceQueue<GhostModuleData.Entry> QUEUE=new ReferenceQueue<>();
    private static final class Views {
        private final List<ResourceLocation> ids;
        private final Map<ResourceLocation,GhostModuleData.Entry> entries = new HashMap<>();
        private GhostModuleData.Entry visible;
        Views(List<ResourceLocation> ids) { this.ids = ids; }
    }
    private static final Map<SnapshotKey,Views> VIEWS=new HashMap<>();
    /** 快照身份键避免每次查缓存遍历 NBT；被替换的主快照自动回收。 */
    private static final class SnapshotKey extends WeakReference<GhostModuleData.Entry> {
        private final int hash;
        SnapshotKey(GhostModuleData.Entry entry){super(entry,QUEUE);hash=System.identityHashCode(entry);}
        @Override public int hashCode(){return hash;}
        @Override public boolean equals(Object other){return this==other||other instanceof SnapshotKey key&&get()!=null&&get()==key.get();}
    }
    /** 强度、压制、能力共用同一份不可变组成清单，弱键缓存不持有主实例。 */
    private static synchronized Views views(GhostModuleData.Entry root) {
        SnapshotKey expired;
        while ((expired = (SnapshotKey) QUEUE.poll()) != null) VIEWS.remove(expired);
        return VIEWS.computeIfAbsent(new SnapshotKey(root), ignored -> new Views(
                root.hasCustomKey(KEY) ? readIds(root.customDataKeys(KEY), root.id()) : List.of()));
    }

    /** 运行投影仅选择定义，不是持久化实例；同一快照不反复复制 NBT。 */
    public static synchronized GhostModuleData.Entry project(GhostModuleData.Entry root,ResourceLocation definition) {
        if(root==null)return null;
        var snapshot = views(root);
        var views = snapshot.entries;
        if(views.containsKey(definition))return views.get(definition);
        GhostModuleData.Entry value=null;
        if(root.id().equals(definition)||snapshot.ids.contains(definition)) {
            var record=root.customDataPath(new String[]{DATA,definition.toString()});
            var type=GhostModuleRegistry.get(definition);
            double strength=record.contains("intensity")?record.getDouble("intensity")
                    :root.id().equals(definition)?root.intensity():type==null?0:type.getInitialData().intensity();
            var custom=root.id().equals(definition)?root.customDataKeys("domainRadius"):record.getCompound("customData").copy();
            if(root.id().equals(definition)&&!record.isEmpty())custom=record.getCompound("customData").copy();
            // 仅投影共用状态，绝不把复苏、死机、压制账本保存回组成数据。
            var shared=root.customDataKeys("domainOpen","domainLayer","qisplan2:combat","spiritualPower","revivalReserve");
            for(var name:shared.getAllKeys())custom.put(name,shared.get(name).copy());
            value=new GhostModuleData.Entry(definition,Math.max(0,strength),root.revival(),root.manualSleeping(),root.deadlocked(),custom);
        }
        views.put(definition,value);return value;
    }

    /** 只调整多部分形态的贡献。临时鬼域叠加只改变实际强度。 */
    public static double essence(GhostModuleData.Entry root) {
        double total = root.intensity() + extraEssence(root, root.id());
        if (root.hasCustomKey(KEY)) for (var id : read(root)) total += extraEssence(root, id);
        return Math.clamp(total, 0, Double.MAX_VALUE);
    }

    private static double extraEssence(GhostModuleData.Entry root, ResourceLocation id) {
        var parts = GhostModuleRegistry.parts(id);
        if (parts == GhostParts.SINGLE) return 0;
        return (parts.awake(GhostRevival.of(root)) - 1) * GhostComponentDomains.essence(root, id);
    }

    /** 无融合时跳过缓存和同步；有融合时复用快照清单。 */
    public static List<ResourceLocation> read(GhostModuleData.Entry entry) {
        return entry.hasCustomKey(KEY) ? views(entry).ids : List.of();
    }
    /** 类型去重，主声明不再次作为组成运行。 */
    private static List<ResourceLocation> readIds(CompoundTag data,ResourceLocation primary) {
        var ids=new LinkedHashSet<ResourceLocation>();
        for(var tag:data.getList(KEY,Tag.TAG_STRING)) {
            var id=ResourceLocation.tryParse(tag.getAsString());
            if(id!=null&&!id.equals(primary))ids.add(id);
        }
        return List.copyOf(ids);
    }
    /** 在唯一的主数据中写入定义 ID，不序列化运行视图。 */
    private static void putIds(CompoundTag data,Collection<ResourceLocation> ids) {
        var list=new ListTag();for(var id:ids)list.add(StringTag.valueOf(id.toString()));
        if(list.isEmpty())data.remove(KEY);else data.put(KEY,list);
        data.remove(LEGACY);
    }
    /** 读取唯一实例；声明视图由调用方显式转换为主模块。 */
    public static GhostModuleData.Entry root(GhostModuleHost host,ResourceLocation id) {
        return host.moduleEntry(id);
    }
    /**
     * 旧树在 Entry 的持久化边界迁移。父数值是唯一权威，不累加旧贡献、复苏或死机。
     * 各组成独立保留强度和业务字段，不导入旧生命周期。
     * 队列有界且不调用 Entry CODEC，避免迁移过程中再次递归构造实例。
     */
    public static void migrate(ResourceLocation primary,CompoundTag data) {
        // 平铺组成也可能保存旧编号。同步改写类型清单和业务记录，不能把衍生误读成源头。
        if(data.contains(KEY)){
            var list=data.getList(KEY,Tag.TAG_STRING);
            var parts=data.getCompound(DATA);
            for(int i=list.size()-1;i>=0;i--){
                String old=list.getString(i);
                if(!GhostModuleRegistry.isLegacy(old))continue;
                var part=parts.getCompound(old);
                var custom=part.getCompound("customData");
                var id=GhostModuleRegistry.migrate(ResourceLocation.parse(old),custom);
                parts.remove(old);
                if(id.equals(primary)||parts.contains(id.toString()))list.remove(i);
                else{
                    list.set(i,StringTag.valueOf(id.toString()));
                    part.put("customData",custom);
                    parts.put(id.toString(),part);
                }
                data.put(DATA,parts);
            }
        }
        if(!data.contains(LEGACY))return;
        var ids=new LinkedHashSet<>(readIds(data,primary));
        var queue=new ArrayDeque<CompoundTag>();queue.add(data);
        int visited=0;
        while(!queue.isEmpty()) {
            if(++visited>4096)throw new IllegalArgumentException("Legacy composition exceeds migration limit");
            var owner=queue.remove();
            for(var raw:owner.getList(LEGACY,Tag.TAG_COMPOUND)) {
                var module=((CompoundTag)raw).getCompound("module");
                var id=ResourceLocation.tryParse(module.getString("id"));
                if(id!=null&&!id.equals(primary))ids.add(id);
                var custom=module.getCompound("customData");
                ids.addAll(readIds(custom,primary));queue.add(custom);
                if(id!=null&&!id.equals(primary)) {
                    var parts=data.getCompound(DATA);
                    if(!parts.contains(id.toString())) {
                        var record=new CompoundTag();
                        if(module.contains("intensity"))record.putDouble("intensity",module.getDouble("intensity"));
                        record.put("customData",business(custom));parts.put(id.toString(),record);data.put(DATA,parts);
                    }
                }
            }
        }
        putIds(data,ids);data.putBoolean(SHARED_STRENGTH,true);
    }
    /** 迁移与融合都不导入被吸收实例的通用账本、空间配置或承载状态。 */
    /** 只由主实例持有的字段，不属于组成的可编辑业务数据。 */
    public static boolean shared(String key) {
        return key.equals(KEY)||key.equals(DATA)||key.equals(LEGACY)||key.equals(SHARED_STRENGTH)
                || key.equals("qisplan2:combat")||key.equals("spiritualPower")
                || key.equals("revivalReserve")||key.equals("qisplan2:player")
                || key.equals("domainLayer")|| key.equals("domainStrength")|| key.equals("domainOpen")||key.equals("domainGeometry");
    }
    /** 合并不同规则 ID 对应的状态，不覆盖主模块已有规则阶段。 */
    private static void mergeMissing(CompoundTag target,CompoundTag source) {
        for(var key:source.getAllKeys()) {
            var value=source.get(key);
            if(!target.contains(key))target.put(key,value.copy());
            else if(value instanceof CompoundTag from && target.get(key) instanceof CompoundTag to)mergeMissing(to,from);
        }
    }
    /** 去掉生命周期和组合容器，只保留该组成的业务与鬼域参数。 */
    private static CompoundTag business(CompoundTag data){
        var result=new CompoundTag();
        for(var key:data.getAllKeys())if(!shared(key))result.put(key,data.get(key).copy());
        return result;
    }
    /** 为某个组成取得可持久化记录，不导入投影中的共用生命周期。 */
    private static CompoundTag capture(GhostModuleData.Entry root,ResourceLocation id){
        var existing=root.customDataPath(new String[]{DATA,id.toString()});
        var projected=project(root,id);
        var record=new CompoundTag();record.putDouble("intensity",projected.intensity());
        var custom=id.equals(root.id())?business(root.customData()):business(projected.customData());
        // 再次融合时，顶层几何字段可能属于另一主导鬼域，不能带入当前组成。
        if(id.equals(root.id())&&!existing.isEmpty()){
            custom.remove("domainLayer");custom.remove("domainStrength");custom.remove("domainRadius");
        }
        if(id.equals(root.id()))for(var key:existing.getCompound("customData").getAllKeys())
            if(key.startsWith("domain")&&!shared(key))custom.put(key,existing.getCompound("customData").get(key).copy());
        record.put("customData",custom);return record;
    }
    /** 首次融合时保留主声明自己的鬼域参数，避免共享空间的值覆盖它。 */
    private static void seedPrimary(CompoundTag data,GhostModuleData.Entry root){
        var parts=data.getCompound(DATA);
        if(!parts.contains(root.id().toString())) {
            var record=new CompoundTag();record.putDouble("intensity",root.intensity());
            var domain=new CompoundTag();var original=root.customData();
            for(var key:original.getAllKeys())if(key.startsWith("domain")&&!shared(key))domain.put(key,original.get(key).copy());
            record.put("customData",domain);parts.put(root.id().toString(),record);data.put(DATA,parts);
        }
    }
    /** 修改组成业务数据，仅写主实例内的平铺段。共用状态不能由此写入口复制成第二份。 */
    public static boolean setCustom(GhostModuleHost host,ResourceLocation rootId,ResourceLocation id,CompoundTag value){
        var root=root(host,rootId);if(root==null||!(host instanceof GhostModuleCustomDataModifier modifier)
                ||(!id.equals(rootId)&&!read(root).contains(id)))return false;
        var custom=root.customData();seedPrimary(custom,root);var parts=custom.getCompound(DATA);
        var record=parts.contains(id.toString())?parts.getCompound(id.toString()):capture(root,id);
        record.put("customData",business(value));parts.put(id.toString(),record);custom.put(DATA,parts);
        return modifier.setModuleCustomData(rootId,custom);
    }
    /** 组成强度独立调整；总强度按差额更新，复苏/死机不参与这次写入。 */
    public static boolean setStrength(GhostModuleHost host,ResourceLocation rootId,ResourceLocation id,double value){
        var root=root(host,rootId);var old=root==null?null:project(root,id);
        if(old==null||!Double.isFinite(value)||value<0||!(host instanceof GhostModuleCustomDataModifier modifier)
                ||!(host instanceof GhostModuleDataModifier state))return false;
        double total=root.intensity()+value-old.intensity();if(!Double.isFinite(total)||total<0)return false;
        var custom=root.customData();seedPrimary(custom,root);var parts=custom.getCompound(DATA);
        var record=parts.contains(id.toString())?parts.getCompound(id.toString()):capture(root,id);
        record.putDouble("intensity",value);parts.put(id.toString(),record);custom.put(DATA,parts);
        if(!modifier.setModuleCustomData(rootId,custom))return false;
        if(state.setIntensity(rootId,total))return true;
        modifier.setModuleCustomData(rootId,root.customData());return false;
    }
    /**
     * 消耗两个已安装实例，生成一个主实例。类型合集平铺去重，强度只相加一次。
     * 失败时回滚主数据；不留下一个既被融合、又独立安装的实例。
     */
    public static boolean fuse(GhostModuleHost host,ResourceLocation primary,ResourceLocation absorbed) {
        var entry = root(host, absorbed);
        return entry != null && host.carriesModule(absorbed) && merge(host, primary, entry, true);
    }

    /** 管理命令可直接提供缺失的声明。已有实例仍必须走正常吸收路径。 */
    public static boolean fuseDefinition(GhostModuleHost host, ResourceLocation primary, ResourceLocation absorbed) {
        var definition = GhostModuleRegistry.get(absorbed);
        if (definition == null || host.hasModule(absorbed)) return false;
        return merge(host, primary, GhostModuleData.Entry.fromDefinition(absorbed, definition.getInitialData()), false);
    }

    private static boolean merge(GhostModuleHost host, ResourceLocation primary, GhostModuleData.Entry b, boolean consume) {
        var absorbed = b.id();
        if(primary.equals(absorbed)||!(host instanceof GhostModuleCustomDataModifier data)
                ||!(host instanceof GhostModuleDataModifier state))return false;
        var a=root(host,primary);
        if(a==null||!host.carriesModule(primary))return false;
        var ids=new LinkedHashSet<>(read(a));ids.add(absorbed);ids.addAll(read(b));ids.remove(primary);
        double total=a.intensity()+b.intensity();
        if(ids.size()>MAX_COMPONENTS||!Double.isFinite(total))return false;
        var custom=a.customData();seedPrimary(custom,a);var parts=custom.getCompound(DATA);
        var imported=new LinkedHashSet<ResourceLocation>();imported.add(absorbed);imported.addAll(read(b));
        for(var id:imported){
            var record=capture(b,id);
            if(parts.contains(id.toString())) {
                var previous=parts.getCompound(id.toString());
                record.putDouble("intensity",record.getDouble("intensity")+previous.getDouble("intensity"));
                var business=previous.getCompound("customData").copy();var incoming=record.getCompound("customData");
                mergeMissing(business,incoming);
                record.put("customData",business);
            }
            parts.put(id.toString(),record);
        }
        custom.put(DATA,parts);putIds(custom,ids);
        custom.putBoolean(SHARED_STRENGTH,true);
        if(!data.setModuleCustomData(primary,custom))return false;
        if(total!=a.intensity()&&!state.setIntensity(primary,total)){data.setModuleCustomData(primary,a.customData());return false;}
        if(!consume || state.removeModule(absorbed))return true;
        state.setIntensity(primary,a.intensity());data.setModuleCustomData(primary,a.customData());return false;
    }
}
