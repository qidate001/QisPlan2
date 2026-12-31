package com.qidate.qisplan2.block.entity;

import com.qidate.qisplan2.block.ModularGhostBlock;
import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.data.*;
import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;
import com.qidate.qisplan2.ghost.module.form.GhostTextSurface;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import java.util.List;

/** 每个可变结构只有一个实例和一次规则循环。外壳负责世界交互，不参与模块间裁决。 */
public final class ModularGhostBlockEntity extends AbstractModularGhostBlockEntity
        implements GhostTextSurface, GhostInscriptionCapability {
    private final java.util.function.Consumer<ServerLevel> tickShell;

    public ModularGhostBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.MODULAR_GHOST_BLOCK_ENTITY.get(), pos, state);
        if (ModularGhostBlock.primary(state)) getGhostModuleContainer().loadEntries(shell().initial());
        tickShell = shell().block().bind(this);
    }

    public GhostPreset shell() { return getBlockState().getValue(ModularGhostBlock.SHELL); }

    public void placed(List<GhostModuleData.Entry> entries) {
        getGhostModuleContainer().loadEntries(entries);
        if (level instanceof ServerLevel server) shell().block().placed(this, server);
        markModuleDataChanged();
        com.qidate.qisplan2.ghost.module.sound.GhostModuleSoundManager.syncHost(this);
    }

    /** 明确写过的空列表也有效，只有缺少整个字段的旧格式才补预设。 */
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        if (!ModularGhostBlock.primary(getBlockState())) getGhostModuleContainer().clear();
        else if (!tag.contains("QisPlan2GhostModules")) getGhostModuleContainer().loadEntries(shell().initial());
    }

    public void tickModules(ServerLevel server) {
        tickShell.accept(server);
        GhostModuleRuntime.dispatch(this, new ModuleTickEvent());
    }

    @Override public boolean canInscribe() { return shell().block().canInscribe(this); }
    @Override public boolean requestInscription(LivingEntity user) {
        return user instanceof ServerPlayer player && player.level() == level && shell().block().requestInscription(this, player);
    }
    @Override public String text() { return shell().block().text(this); }
    @Override public void text(String value) { shell().block().text(this, value); }
    @Override public BlockPos textPosition() { return worldPosition; }
    @Override public ResourceKey<Level> textDimension() { return level.dimension(); }
    @Override public Layout textLayout() {
        return shell().block().layout(180 - getBlockState().getValue(ModularGhostBlock.FACING).toYRot());
    }
}
