package com.qidate.qisplan2.ghost.module.ability.flow;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.resources.ResourceLocation;
import com.qidate.qisplan2.ghost.module.environment.BlockSpreadSpec;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;
import com.qidate.qisplan2.death.GhostAttackMode;
import com.qidate.qisplan2.ghost.curse.Curse;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import com.qidate.qisplan2.ghost.module.event.DoorKnockHeardEvent;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.environment.GhostDeathCurseAccess;
import com.qidate.qisplan2.ghost.module.environment.GhostDoorAccess;

/** 对世界中某存在的抽象引用。模块不能反解实体、方块或物品。 */
public interface GhostEffectTarget {
    /** 宿主可声明以自身力量承受效果；返回 true 表示已实际承受，本次不再重复执行。 */
    default boolean receive(double intensity){return false;}
    /** 目标的显示名称仅作文本，不泄漏物理类型。 */
    default String displayName(){return identity().toString();}
    /** 抽象袭击出口；没有该物理能力时返回失败。 */
    default boolean attack(ResourceKey<DamageType> type,double intensity){return false;}

    /** 通用结果端口；不具备对应能力的目标返回失败。 */
    default boolean affect(ResourceKey<DamageType> type,double intensity,GhostAttackMode mode){return false;}
    /** 对最终目标造成普通伤害；与灵异袭击的裁决流程区分。 */
    default boolean hurt(ResourceKey<DamageType> type,float amount){return false;}
    /** 在最终接触对象处播放命中反馈。 */
    default void contactFeedback(){}
    /** 由目标所在环境展示粒子与声音。 */
    default void feedback(SimpleParticleType particle,SoundEvent sound){}
    /** 以最终目标所在位置为中心请求通用蔓延。 */
    default void spread(BlockSpreadSpec spec,double intensity){}
    /** 向具备交互能力的最终目标打开声明的界面。 */
    default boolean openScreen(ResourceLocation screen){return false;}
    /** 向最终交互对象提供指定工作台功能。 */
    default boolean openWorkstation(ResourceLocation workstation){return false;}
    /** 把最终目标送入当前来源鬼域的指定层。 */
    default boolean setDomainLayer(int layer,double intensity){return false;}
    /** 按最终目标的现有层数增减，不再使用来源瞄准对象。 */
    default boolean changeDomainLayer(int delta,double intensity){return false;}
    /** 提供空间位置用于几何操作，不暴露物理载体。 */
    default Vec3 position(){return Vec3.ZERO;}
    /** 将来源的可插入载体附着于当前存在。 */
    default boolean canAttach(com.qidate.qisplan2.ghost.module.environment.GhostAttachmentKind kind) { return false; }
    default boolean attach(com.qidate.qisplan2.ghost.module.environment.GhostAttachmentKind kind) { return false; }
    /** 向当前交互对象请求文字输入。 */
    default boolean inscribe(){return false;}
    /** 通过既定目的地传送当前对象，路径查询属于目标之外的环境策略。 */
    default boolean travel(GhostDoorAccess.Destination destination,boolean voidRoute,double intensity){return false;}
    /** 给当前目标记录门传送冷却，防止相邻触碰重复传送。 */
    default void doorCooldown(){}
    /** 消费本模块在该目标上的追袭标记。 */
    default void clearDoorMark(){}
    /** 读取此存在承受的诅咒快照，不暴露物理宿主。 */
    default List<Curse> curses(){return List.of();}
    /** 新增与同步均由实际目标所在世界处理。 */
    default boolean addCurse(Curse curse){return false;}
    /** 将目标身上已有诅咒的数据变化交回统一同步流程。 */
    default void curseChanged(Curse curse){}
    /** 对所选表面执行敲击，听声事实由传播层产生。 */
    default boolean knock(double intensity,BooleanSupplier valid,Consumer<DoorKnockHeardEvent> heard){return false;}
    /** 目标可提供共享叠层端口，模块不获取其物理对象。 */
    default GhostDeathCurseAccess.Subject deathCurse(){return null;}
    /** 持续跟踪所需的感知和空间出口；不返回来源或目标载体。 */
    default boolean trackable(){return false;}
    /** 读取目标当前水平朝向，供行为确定固定跟踪方向。 */
    default float yaw(){return 0;}
    /** 查询目标是否具备听到当前来源声音的条件。 */
    default boolean hearsCall(){return false;}
    /** 查询当前来源是否真正进入该目标的可见范围。 */
    default boolean seesSource(){return false;}
    /** 让最终目标朝来源转动至多指定角度，返回实际转角。 */
    default float turnTowardSource(float degrees){return 0;}
    /** 向最终目标播放来源声明的喊名表现。 */
    default void hearCall(){}
    /** 请求来源移至给定位置，并朝向该最终目标。 */
    default void relocateSource(Vec3 position){}
    /** 由适配器构建实际看见事实，模块不解包目标实体。 */
    default GhostEvent sourceSeenEvent(){return null;}
    /** 稳定且不透明的身份，用于订阅和防止循环顶替。 */
    Object identity();
    /** 结果提交前重新验证，目标失效不能回退到原目标。 */
    boolean available();
}
