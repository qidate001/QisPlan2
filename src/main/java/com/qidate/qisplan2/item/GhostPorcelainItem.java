package com.qidate.qisplan2.item;

import com.qidate.qisplan2.ghost.module.host.item.GhostModuleItemSupport;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModuleRuntime;
import com.qidate.qisplan2.ghost.module.event.GhostUseEvent;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.*;

/** 方块物品与普通模块物品共享生命周期；交互目标不会被解释为物品宿主。 */
public final class GhostPorcelainItem extends BlockItem implements GhostModuleItemSupport, GeoItem {
    private final AnimatableInstanceCache animationCache=GeckoLibUtil.createInstanceCache(this);
    /** 物品使用同一模型资源，不把方块宿主当成物品的运行数据。 */
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
    /** 返回物品动画缓存，由 Geo 库按物品实例管理。 */
    @Override public AnimatableInstanceCache getAnimatableInstanceCache(){return animationCache;}

    public GhostPorcelainItem(Block block,Properties properties){super(block,properties);}
    @Override public void inventoryTick(ItemStack stack,Level level,Entity entity,int slot,boolean selected){
        super.inventoryTick(stack,level,entity,slot,selected);tickModules(stack,level,entity);
    }
    @Override public InteractionResult interactLivingEntity(ItemStack stack,Player player,LivingEntity target,InteractionHand hand){
        if(!player.level().isClientSide)GhostModuleRuntime.dispatch(new GhostItemModuleHost(stack,player),new GhostUseEvent(player,target));
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){return useModules(level,player,hand);}
}
