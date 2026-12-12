package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;

/** 融合后的平铺声明清单。仅主模块是实例，组成没有 UUID、属性或独立存档。 */
public final class GhostModuleComponents {
    public static final String KEY="qisplan2:components";
    public static final String SHARED_STRENGTH="qisplan2:shared_strength";
    private static final String LEGACY="qisplan2:children";
    public static final int MAX_COMPONENTS=32;
    private GhostModuleComponents() {}
    private static final ReferenceQueue<GhostModuleData.Entry> QUEUE=new ReferenceQueue<>();
    private static final Map<SnapshotKey,Map<ResourceLocation,GhostModuleData.Entry>> VIEWS=new HashMap<>();
    /** 快照身份键避免每次查缓存遍历 NBT；被替换的主快照自动回收。 */
    private static final class SnapshotKey extends WeakReference<GhostModuleData.Entry> {
        private final int hash;
        SnapshotKey(GhostModuleData.Entry entry){super(entry,QUEUE);hash=System.identityHashCode(entry);}
        @Override public int hashCode(){return hash;}
        @Override public boolean equals(Object other){return this==other||other instanceof SnapshotKey key&&get()!=null&&get()==key.get();}
    }
    /** 运行投影仅选择定义，不是持久化实例；同一快照不反复复制 NBT。 */
    public static synchronized GhostModuleData.Entry project(GhostModuleData.Entry root,ResourceLocation definition) {
        if(root==null)return null;
        SnapshotKey expired;while((expired=(SnapshotKey)QUEUE.poll())!=null)VIEWS.remove(expired);
        var key=new SnapshotKey(root);
        var views=VIEWS.computeIfAbsent(key,ignored->new HashMap<>());
        if(views.containsKey(definition))return views.get(definition);
        var value=read(root).contains(definition)?root.withDefinition(definition):null;
        views.put(definition,value);return value;
    }

    /** 只复制短小的类型清单，不读取整份业务 NBT。 */
    public static List<ResourceLocation> read(GhostModuleData.Entry entry) {
        return readIds(entry.customDataKeys(KEY),entry.id());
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
        return host.getModules().stream().filter(e->e.id().equals(id)).findFirst().orElse(null);
    }
    /**
     * 旧树在 Entry 的持久化边界迁移。父数值是唯一权威，不累加旧贡献、复苏或死机。
     * 独有业务字段并入主数据，同名字段主优先；递归 compound 合并保留不同规则的状态。
     * 队列有界且不调用 Entry CODEC，避免迁移过程中再次递归构造实例。
     */
    public static void migrate(ResourceLocation primary,CompoundTag data) {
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
                mergeBusiness(data,custom);
            }
        }
        putIds(data,ids);data.putBoolean(SHARED_STRENGTH,true);
    }
    /** 迁移与融合都不导入被吸收实例的通用账本、空间配置或承载状态。 */
    private static boolean shared(String key) {
        return key.equals(KEY)||key.equals(LEGACY)||key.equals(SHARED_STRENGTH)
                || key.equals("qisplan2:combat")||key.equals("spiritualPower")
                || key.equals("revivalReserve")||key.equals("qisplan2:player")
                || key.startsWith("domain")||key.equals("qisplan2:domain_settings")
                || key.equals("qisplan2:relation_identity");
    }
    /** 将能力业务内容交给主数据；冲突时保留主值，不保留子存档或副本。 */
    private static void mergeBusiness(CompoundTag target,CompoundTag source) {
        for(var key:source.getAllKeys()) {
            if(shared(key))continue;
            var value=source.get(key);
            if(!target.contains(key))target.put(key,value.copy());
            else if(value instanceof CompoundTag from && target.get(key) instanceof CompoundTag to)
                mergeMissing(to,from);
        }
    }
    /** 合并不同规则 ID 对应的状态，不覆盖主模块已有规则阶段。 */
    private static void mergeMissing(CompoundTag target,CompoundTag source) {
        for(var key:source.getAllKeys()) {
            var value=source.get(key);
            if(!target.contains(key))target.put(key,value.copy());
            else if(value instanceof CompoundTag from && target.get(key) instanceof CompoundTag to)mergeMissing(to,from);
        }
    }
    /**
     * 消耗两个已安装实例，生成一个主实例。类型合集平铺去重，强度只相加一次。
     * 失败时回滚主数据；不留下一个既被融合、又独立安装的实例。
     */
    public static boolean fuse(GhostModuleHost host,ResourceLocation primary,ResourceLocation absorbed) {
        if(primary.equals(absorbed)||!(host instanceof GhostModuleCustomDataModifier data)
                ||!(host instanceof GhostModuleDataModifier state))return false;
        var a=root(host,primary);var b=root(host,absorbed);
        if(a==null||b==null||!host.carriesModule(primary)||!host.carriesModule(absorbed))return false;
        var ids=new LinkedHashSet<>(read(a));ids.add(absorbed);ids.addAll(read(b));ids.remove(primary);
        double total=a.intensity()+b.intensity();
        if(ids.size()>MAX_COMPONENTS||!Double.isFinite(total))return false;
        var custom=a.customData();mergeBusiness(custom,b.customData());putIds(custom,ids);
        custom.putBoolean(SHARED_STRENGTH,true);
        if(!data.setModuleCustomData(primary,custom))return false;
        if(total!=a.intensity()&&!state.setIntensity(primary,total)){data.setModuleCustomData(primary,a.customData());return false;}
        if(state.removeModule(absorbed))return true;
        state.setIntensity(primary,a.intensity());data.setModuleCustomData(primary,a.customData());return false;
    }
}
