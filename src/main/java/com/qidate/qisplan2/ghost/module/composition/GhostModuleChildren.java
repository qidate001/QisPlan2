package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.function.UnaryOperator;

/** 模块树的持久化边界。子实例保存完整数据，不进入宿主顶层安装列表，运行时按独立来源订阅规则。 */
public final class GhostModuleChildren {
    public static final String KEY="qisplan2:children";
    public static final String SHARED_STRENGTH="qisplan2:shared_strength";
    public static final int MAX_DEPTH=8, MAX_NODES=32;
    private GhostModuleChildren(){}
    /** 按不可变快照的身份缓存解码；不能用 Entry.hashCode，否则仍会遍历整棵 NBT。 */
    private static final ReferenceQueue<GhostModuleData.Entry> QUEUE=new ReferenceQueue<>();
    private static final Map<SnapshotKey,List<Child>> DECODED=new HashMap<>();
    private static final Map<SnapshotKey,Map<List<UUID>,GhostModuleData.Entry>> PROJECTED=new HashMap<>();
    /** 同一根快照及路径只创建一次只读强度投影，避免每次许可查询复制子模块 NBT。 */
    public static synchronized GhostModuleData.Entry projected(GhostModuleData.Entry root,List<UUID> path){
        if(root==null)return null;
        var key=new SnapshotKey(root);var projections=PROJECTED.computeIfAbsent(key,k->new HashMap<>());
        var existing=projections.get(path);if(existing!=null)return existing;
        var entry=find(root,path);if(entry==null)return null;
        var value=new GhostModuleData.Entry(entry.id(),root.intensity(),entry.revival(),entry.sleeping()||root.sleeping(),
                entry.deadlocked()||root.deadlocked(),entry.customData());
        projections.put(List.copyOf(path),value);return value;
    }
    private static final class SnapshotKey extends WeakReference<GhostModuleData.Entry>{
        private final int hash;
        SnapshotKey(GhostModuleData.Entry entry){super(entry,QUEUE);hash=System.identityHashCode(entry);}
        @Override public int hashCode(){return hash;}
        @Override public boolean equals(Object other){return this==other||other instanceof SnapshotKey key&&get()!=null&&get()==key.get();}
    }
    /** 快照被替换后自动释放缓存；值不持有父快照或世界，不延长存档生命周期。 */
    private static synchronized List<Child> cached(GhostModuleData.Entry entry){
        SnapshotKey expired;while((expired=(SnapshotKey)QUEUE.poll())!=null){DECODED.remove(expired);PROJECTED.remove(expired);}
        return DECODED.get(new SnapshotKey(entry));
    }
    /** 写入时复用已经构建的子列表，下一次查询不必重新从 NBT 解码。 */
    private static synchronized void remember(GhostModuleData.Entry entry,List<Child> children){DECODED.put(new SnapshotKey(entry),List.copyOf(children));}

    /** 实例身份不等于模块定义 ID；两个同种子模块仍有各自的状态。 */
    public record Child(UUID instance, GhostModuleData.Entry entry,double contribution) {
        public Child(UUID instance,GhostModuleData.Entry entry){this(instance,entry,0);}
    }
    /** 只解析当前一层；错误数据保留在原存档中，不生成半个有效模块。 */
    public static List<Child> read(GhostModuleData.Entry entry){
        var previous=cached(entry);if(previous!=null)return previous;
        var result=new ArrayList<Child>();var seen=new HashSet<UUID>();
        for(var raw:entry.customData().getList(KEY,Tag.TAG_COMPOUND)){
            var tag=(CompoundTag)raw;
            if(!tag.hasUUID("instance"))continue;
            var id=tag.getUUID("instance");
            GhostModuleData.Entry.CODEC.parse(NbtOps.INSTANCE,tag.getCompound("module")).result()
                .filter(e->seen.add(id)).ifPresent(e->result.add(new Child(id,e,finiteContribution(tag.getDouble("contribution")))));
        }
        var snapshot=List.copyOf(result);remember(entry,snapshot);return snapshot;
    }
    /** 旧存档没有贡献字段时为零；拒绝非有限值污染强度。 */
    private static double finiteContribution(double value){return Double.isFinite(value)?Math.max(0,value):0;}
    /** 写回完整子实例列表，父模块自己的状态不变。 */
    public static GhostModuleData.Entry write(GhostModuleData.Entry parent,List<Child> children){
        var list=new ListTag();
        for(var child:children){var tag=new CompoundTag();tag.putUUID("instance",child.instance());tag.putDouble("contribution",child.contribution());
            tag.put("module",GhostModuleData.Entry.CODEC.encodeStart(NbtOps.INSTANCE,child.entry()).getOrThrow());list.add(tag);}
        var data=parent.customData();if(list.isEmpty())data.remove(KEY);else data.put(KEY,list);
        var result=parent.withCustomData(data);remember(result,children);return result;
    }
    /** 有界遍历，拒绝超深或过大的树，不允许客户端输入造成无限递归。 */
    public static boolean valid(GhostModuleData.Entry root){return count(root,0,new HashSet<>())<=MAX_NODES;}
    private static int count(GhostModuleData.Entry root,int depth,Set<UUID> seen){
        if(depth>MAX_DEPTH)return MAX_NODES+1;
        int total=1;for(var child:read(root)){
            if(!seen.add(child.instance()))return MAX_NODES+1;
            total+=count(child.entry(),depth+1,seen);if(total>MAX_NODES)return total;
        }return total;
    }
    /** 从真实宿主读取指定根实例；移除后返回 null，不能重建旧来源。 */
    public static GhostModuleData.Entry root(GhostModuleHost host,ResourceLocation id){
        return host.getModules().stream().filter(e->e.id().equals(id)).findFirst().orElse(null);
    }
    /** 按稳定实例路径查找，不按列表序号定位。 */
    public static GhostModuleData.Entry find(GhostModuleData.Entry root,List<UUID> path){
        if(root==null||path.size()>MAX_DEPTH)return null;
        var value=root;for(var id:path){value=read(value).stream().filter(c->c.instance().equals(id)).map(Child::entry).findFirst().orElse(null);if(value==null)return null;}
        return value;
    }
    /** 对一个子实例做不可变更新；null 表示只移除此子树。 */
    public static GhostModuleData.Entry update(GhostModuleData.Entry root,List<UUID> path,UnaryOperator<GhostModuleData.Entry> change){
        if(path.isEmpty())return change.apply(root);
        var children=new ArrayList<>(read(root));
        for(int i=0;i<children.size();i++)if(children.get(i).instance().equals(path.getFirst())){
            var child=children.get(i);var next=update(child.entry(),path.subList(1,path.size()),change);
            if(next==null)children.remove(i);else children.set(i,new Child(child.instance(),next,child.contribution()));
            return write(root,children);
        }return root;
    }
    /** 显式融合两个已安装实例。先持久化，再移除子模块顶层安装；失败则回滚父数据。 */
    public static boolean fuse(GhostModuleHost host,ResourceLocation parent,ResourceLocation child){
        if(parent.equals(child)||!(host instanceof GhostModuleCustomDataModifier data)||!(host instanceof GhostModuleDataModifier state))return false;
        var a=root(host,parent);var b=root(host,child);if(a==null||b==null||!host.carriesModule(parent)||!host.carriesModule(child))return false;
        var children=new ArrayList<>(read(a));children.add(new Child(UUID.randomUUID(),b,b.intensity()));var next=write(a,children);
        double total=a.intensity()+b.intensity();
        if(!Double.isFinite(total)||!valid(next))return false;
        var custom=next.customData();custom.putBoolean(SHARED_STRENGTH,true);
        if(!data.setModuleCustomData(parent,custom))return false;
        if(total!=a.intensity()&&!state.setIntensity(parent,total)){data.setModuleCustomData(parent,a.customData());return false;}
        if(state.removeModule(child))return true;
        state.setIntensity(parent,a.intensity());data.setModuleCustomData(parent,a.customData());return false;
    }
    /** 删除一个组成实例，同时回退沿途保存的贡献，防止耗尽后拆分凭空恢复已耗尽强度。 */
    private static GhostModuleData.Entry without(GhostModuleData.Entry root,List<UUID> path){
        var children=new ArrayList<>(read(root));
        for(int i=0;i<children.size();i++){
            var child=children.get(i);if(!child.instance().equals(path.getFirst()))continue;
            double removed;
            if(path.size()==1){removed=child.contribution();children.remove(i);}
            else {
                var next=without(child.entry(),path.subList(1,path.size()));
                removed=Math.max(0,child.entry().intensity()-next.intensity());
                children.set(i,new Child(child.instance(),next,Math.max(0,child.contribution()-removed)));
            }
            double strength=Math.max(0,root.intensity()-removed);
            var data=write(root,children).customData();data.putBoolean(SHARED_STRENGTH,true);
            return new GhostModuleData.Entry(root.id(),strength,root.revival(),root.sleeping(),root.deadlocked(),data);
        }
        return root;
    }
    /** 子模块耗尽和主动拆分共用事务；失败时恢复树，不把半次删除留在存档中。 */
    public static boolean remove(GhostModuleHost host,ResourceLocation rootId,List<UUID> path){
        if(path.isEmpty()||!(host instanceof GhostModuleCustomDataModifier data)||!(host instanceof GhostModuleDataModifier state))return false;
        var root=root(host,rootId);if(find(root,path)==null)return false;
        var next=without(root,path);
        if(!data.setModuleCustomData(rootId,next.customData()))return false;
        if(next.intensity()==root.intensity()||state.setIntensity(rootId,next.intensity()))return true;
        data.setModuleCustomData(rootId,root.customData());return false;
    }
    /** 子树拆出前先检查承载容量；保留全部强度、复苏、死机与自定义数据。 */
    public static boolean detach(GhostModuleHost host,ResourceLocation parent,UUID instance){
        if(!(host instanceof GhostModuleCustomDataModifier data)||!(host instanceof GhostModuleDataModifier state))return false;
        var a=root(host,parent);if(a==null)return false;
        var child=read(a).stream().filter(c->c.instance().equals(instance)).findFirst().orElse(null);
        if(child==null||host.hasModule(child.entry().id())||!host.canInstallModule(child.entry().id()))return false;
        var e=child.entry();if(!state.addModule(e.id(),e.intensity()))return false;
        state.setRevival(e.id(),e.revival());state.setSleeping(e.id(),e.sleeping());state.setDeadlocked(e.id(),e.deadlocked());
        data.setModuleCustomData(e.id(),e.customData());
        if(!e.equals(root(host,e.id()))){state.removeModule(e.id());return false;}
        if(remove(host,parent,List.of(instance)))return true;
        state.removeModule(e.id());return false;
    }
}
