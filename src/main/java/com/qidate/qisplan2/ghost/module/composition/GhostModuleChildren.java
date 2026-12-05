package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import java.util.function.UnaryOperator;

/** 模块树的持久化边界。子实例保存完整数据，不进入宿主顶层安装列表与规则索引。 */
public final class GhostModuleChildren {
    public static final String KEY="qisplan2:children";
    public static final int MAX_DEPTH=8, MAX_NODES=32;
    private GhostModuleChildren(){}
    /** 实例身份不等于模块定义 ID；两个同种子模块仍有各自的状态。 */
    public record Child(UUID instance, GhostModuleData.Entry entry) {}
    /** 只解析当前一层；错误数据保留在原存档中，不生成半个有效模块。 */
    public static List<Child> read(GhostModuleData.Entry entry){
        var result=new ArrayList<Child>();var seen=new HashSet<UUID>();
        for(var raw:entry.customData().getList(KEY,Tag.TAG_COMPOUND)){
            var tag=(CompoundTag)raw;
            if(!tag.hasUUID("instance"))continue;
            var id=tag.getUUID("instance");
            GhostModuleData.Entry.CODEC.parse(NbtOps.INSTANCE,tag.getCompound("module")).result()
                .filter(e->seen.add(id)).ifPresent(e->result.add(new Child(id,e)));
        }
        return List.copyOf(result);
    }
    /** 写回完整子实例列表，父模块自己的状态不变。 */
    public static GhostModuleData.Entry write(GhostModuleData.Entry parent,List<Child> children){
        var list=new ListTag();
        for(var child:children){var tag=new CompoundTag();tag.putUUID("instance",child.instance());
            tag.put("module",GhostModuleData.Entry.CODEC.encodeStart(NbtOps.INSTANCE,child.entry()).getOrThrow());list.add(tag);}
        var data=parent.customData();if(list.isEmpty())data.remove(KEY);else data.put(KEY,list);
        return parent.withCustomData(data);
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
            if(next==null)children.remove(i);else children.set(i,new Child(child.instance(),next));
            return write(root,children);
        }return root;
    }
    /** 显式融合两个已安装实例。先持久化，再移除子模块顶层安装；失败则回滚父数据。 */
    public static boolean fuse(GhostModuleHost host,ResourceLocation parent,ResourceLocation child){
        if(parent.equals(child)||!(host instanceof GhostModuleCustomDataModifier data)||!(host instanceof GhostModuleDataModifier state))return false;
        var a=root(host,parent);var b=root(host,child);if(a==null||b==null||!host.carriesModule(parent)||!host.carriesModule(child))return false;
        var children=new ArrayList<>(read(a));children.add(new Child(UUID.randomUUID(),b));var next=write(a,children);
        if(!valid(next)||!data.setModuleCustomData(parent,next.customData()))return false;
        if(state.removeModule(child))return true;
        data.setModuleCustomData(parent,a.customData());return false;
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
        var fresh=root(host,parent);if(fresh!=null && data.setModuleCustomData(parent,update(fresh,List.of(instance),ignored->null).customData()))return true;
        state.removeModule(e.id());return false;
    }
}
