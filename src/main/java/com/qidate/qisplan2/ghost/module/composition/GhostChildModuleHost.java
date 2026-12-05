package com.qidate.qisplan2.ghost.module.composition;
import com.qidate.qisplan2.ghost.module.host.GhostPersistentSuppression;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import java.util.function.UnaryOperator;

/** 子模块的实例视图：只暴露自己的数据，世界位置与身体由真实宿主适配。 */
public record GhostChildModuleHost(GhostModuleHost parent,ResourceLocation rootId,List<UUID> path)
        implements GhostModuleDataModifier,GhostModuleCustomDataModifier {
    public GhostChildModuleHost{path=List.copyOf(path);if(path.isEmpty()||path.size()>GhostModuleChildren.MAX_DEPTH)throw new IllegalArgumentException("Invalid module path");}
    /** 物理归属只供中间层使用，厉鬼定义仍只使用环境端口。 */
    public static GhostModuleHost physical(GhostModuleHost host){return host instanceof GhostChildModuleHost child?physical(child.parent()):host;}
    /** 最新数据按路径读取；不存在的子实例不会被缓存复活。 */
    public GhostModuleData.Entry entry(){return GhostModuleChildren.find(GhostModuleChildren.root(parent,rootId),path);}
    @Override public List<GhostModuleData.Entry> getModules(){var e=entry();return e==null?List.of():List.of(e);}
    /** 作为父实例的一部分承载，不再次占用身体部位。 */
    @Override public boolean carriesModule(ResourceLocation id){return parent.carriesModule(rootId)&&hasModule(id)&&ancestorsAvailable();}
    @Override public boolean controlsIntrinsicModules(){return parent.controlsIntrinsicModules();}
    @Override public boolean allowsAutomaticAbilities(){return false;}
    @Override public boolean allowsRules(){return false;}
    @Override public boolean allowsAbilityRevivalStimulation(){return parent.allowsAbilityRevivalStimulation();}
    /** 自身受压与父能力受压都能阻止调用，不能用融合绕过被卡住的父身体。 */
    @Override public GhostSuppressionState suppression(ResourceLocation id){
        if(!hasModule(id))return GhostSuppressionState.EXTERNAL_COMPLETE;
        var result=GhostModuleCombatState.attackSuppression(this,id).merge(GhostPersistentSuppression.environment(this,id));
        if(path.size()==1)return result.merge(parent.suppression(rootId));
        var ancestor=new GhostChildModuleHost(parent,rootId,path.subList(0,path.size()-1));
        var entry=ancestor.entry();return entry==null?GhostSuppressionState.EXTERNAL_COMPLETE:result.merge(ancestor.suppression(entry.id()));
    }
    /** 正常父状态必须允许能力延续；子树中的沉睡祖先不能被孙能力绕开。 */
    public boolean ancestorsAvailable(){
        var root=GhostModuleChildren.root(parent,rootId);if(root==null)return false;
        for(int i=0;i<path.size();i++){
            var ancestor=GhostModuleChildren.find(root,path.subList(0,i));
            if(ancestor==null||(ancestor.sleeping()&&!controlsIntrinsicModules()))return false;
        }return true;
    }
    /** 写入时重读根数据，避免多个子能力相互覆盖。 */
    private boolean change(ResourceLocation id,UnaryOperator<GhostModuleData.Entry> operation){
        if(!(parent instanceof GhostModuleCustomDataModifier data)||!hasModule(id))return false;
        var root=GhostModuleChildren.root(parent,rootId);if(root==null)return false;
        var next=GhostModuleChildren.update(root,path,operation);return data.setModuleCustomData(rootId,next.customData());
    }
    @Override public boolean addModule(ResourceLocation id,double value){return false;}
    @Override public boolean removeModule(ResourceLocation id){return change(id,e->null);}
    @Override public boolean setIntensity(ResourceLocation id,double value){return Double.isFinite(value)&&value>=0&&change(id,e->new GhostModuleData.Entry(id,value,e.revival(),e.sleeping(),e.deadlocked(),e.customData()));}
    @Override public boolean setRevival(ResourceLocation id,double value){return Double.isFinite(value)&&value>=0&&change(id,e->new GhostModuleData.Entry(id,e.intensity(),value,e.sleeping(),e.deadlocked(),e.customData()));}
    @Override public boolean setSleeping(ResourceLocation id,boolean value){return change(id,e->e.withSleeping(value));}
    @Override public boolean setDeadlocked(ResourceLocation id,boolean value){return change(id,e->e.withDeadlocked(value));}
    @Override public CompoundTag getModuleCustomData(ResourceLocation id){var e=entry();return e!=null&&e.id().equals(id)?e.customData():new CompoundTag();}
    @Override public boolean setModuleCustomData(ResourceLocation id,CompoundTag value){return change(id,e->e.withCustomData(value));}
}
