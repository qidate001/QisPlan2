package com.qidate.qisplan2.block.entity;

import com.qidate.qisplan2.ghost.module.form.GhostTextSurface;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;
import com.qidate.qisplan2.block.GhostPorcelainBlock;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.ghost.module.implementation.porcelain.GhostPorcelainModule;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import java.util.List;

/** 瓷像方块只负责保存模块快照；认证与保护均在模块中。 */
public final class GhostPorcelainBlockEntity extends AbstractModularGhostBlockEntity implements GhostTextSurface, GeoBlockEntity {
    private final AnimatableInstanceCache animationCache=GeckoLibUtil.createInstanceCache(this);
    /** 静态瓷像无需虚构动作，Geo 只负责呈现用户提供的骨骼模型。 */
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
    /** 每个方块实例独立缓存，不能跨宿主共享动画状态。 */
    @Override public AnimatableInstanceCache getAnimatableInstanceCache(){return animationCache;}

    /** 瓷像把模块产生的文字投影到胸前，不执行诅咒或保护逻辑。 */
    @Override public String text(){return getModules().stream().map(e->e.customData().getString("inscription")).filter(t->!t.isEmpty()).findFirst().orElse("");}
    @Override public void text(String value){for(var entry:getModules()){var data=entry.customData();data.putString("inscription",value);setModuleCustomData(entry.id(),data);}}
    @Override public BlockPos textPosition(){return getBlockPos();}
    @Override public ResourceKey<Level> textDimension(){return level.dimension();}
    @Override public Layout textLayout(){return new Layout(1.08,-.30,.012F,-getBlockState().getValue(GhostPorcelainBlock.FACING).toYRot()+180,0xFFFF7777,true);}

    /** 默认配置只在新实例构造时加入，读取空模块存档不会再次生成已经耗尽的厉鬼。 */
    public GhostPorcelainBlockEntity(BlockPos pos,BlockState state){
        super(ModBlocks.GHOST_PORCELAIN_BLOCK_ENTITY.get(),pos,state);
        getGhostModuleContainer().loadEntries(List.of(new GhostModuleData.Entry(GhostPorcelainModule.ID,30)));
    }
    /** 放置时完整接收物品快照，包含认证、力量与刻字；空列表也必须保存。 */
    public void restoreItem(List<GhostModuleData.Entry> entries){
        getGhostModuleContainer().loadEntries(entries);markModuleDataChanged();
    }
}
