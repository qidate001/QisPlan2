package com.qidate.qisplan2.ghost.module.host.item;

import com.qidate.qisplan2.ghost.module.GhostControl;
import com.qidate.qisplan2.ghost.bearing.HostComposition;
import com.qidate.qisplan2.ghost.bearing.GhostBearing;

import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.ghost.module.data.GhostModuleContainer;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;

import java.util.List;
import java.util.Objects;

/**
 * 灵异物品数据访问接口。
 *
 * 统一管理 ItemStack 上保存的灵异模块实例数据。
 * 每个模块实例独立保存强度、复苏值、死机值和专属数据。
 *
 * ItemStack 的 Data Components 是唯一持久化数据源。
 * GhostModuleContainer 仅在单次操作期间使用，不长期缓存。
 */
public final class GhostItemData {

    public static GhostControl.Kind kind(ItemStack stack) {
        return stack.getItem() instanceof com.qidate.qisplan2.item.ModularGhostItem
                ? GhostControl.Kind.BODY
                : GhostControl.Kind.CONTAINER;
    }

    public static HostComposition composition(ItemStack stack) {
        return kind(stack) == GhostControl.Kind.BODY
                ? HostComposition.GHOST_BODY : HostComposition.UNIVERSAL;
    }

    private GhostItemData() {
    }

    /**
     * 获取物品携带的全部灵异模块。
     *
     * 返回不可修改的副本，避免调用方绕过数据组件直接修改列表。
     */
    public static List<GhostModuleData.Entry> getModules(ItemStack stack) {
        Objects.requireNonNull(stack, "stack");

        // 兼容旧创造栏模板：旧版本重复写入了 GHOST_MODULES 和 ENTITY_DATA。
        // 保留生成实体的数据，但不能把其中的模板模块当成当前物品的活跃厉鬼。
        if (stack.getItem() instanceof SpawnEggItem
                && stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().contains("GhostModule")
                && stack.getOrDefault(DataComponents.ENTITY_DATA, CustomData.EMPTY).copyTag().contains("QisPlan2GhostModules"))
            return List.of();

        return List.copyOf(
                stack.getOrDefault(
                        ModDataComponents.GHOST_MODULES.get(),
                        List.of()
                )
        );
    }

    /**
     * 判断物品是否携带指定模块。
     */
    public static boolean hasModule(
            ItemStack stack,
            ResourceLocation moduleId
    ) {
        Objects.requireNonNull(moduleId, "moduleId");

        return getModules(stack).stream()
                .anyMatch(entry -> entry.id().equals(moduleId));
    }

    /**
     * 添加模块或更新已有模块的强度。
     *
     * 已存在的模块保留复苏值、死机值和专属数据。
     * 新模块的复苏值和死机值默认为 0。
     */
    public static void addModule(
            ItemStack stack,
            ResourceLocation moduleId,
            double intensity
    ) {
        Objects.requireNonNull(stack, "stack");
        Objects.requireNonNull(moduleId, "moduleId");

        GhostModuleContainer container = createContainer(stack);

        container.addModule(moduleId, intensity);

        saveContainer(stack, container);
    }

    /**
     * 添加或替换完整的模块实例数据。
     *
     * 同一模块 ID 只保留一条数据。
     */
    public static void setModuleEntry(
            ItemStack stack,
            GhostModuleData.Entry newEntry
    ) {
        Objects.requireNonNull(stack, "stack");
        Objects.requireNonNull(newEntry, "newEntry");

        GhostModuleContainer container = createContainer(stack);

        if (!container.replaceEntries(mergeEntry(container.getModules(), newEntry))) return;

        saveContainer(stack, container);
    }

    /**
     * 批量替换物品携带的全部模块数据。
     *
     * 使用 GhostModuleContainer 统一校验和去重，
     * 最后一次性写回 ItemStack 的 Data Component。
     */
    static void setModules(
            ItemStack stack,
            List<GhostModuleData.Entry> modules
    ) {
        Objects.requireNonNull(stack, "stack");
        Objects.requireNonNull(modules, "modules");

        GhostBearing.validateChange(composition(stack), getModules(stack), modules);
        GhostModuleContainer container = new GhostModuleContainer(() -> composition(stack));
        container.loadEntries(modules);

        List<GhostModuleData.Entry> result = container.getModules();

        if (result.isEmpty()) {
            stack.remove(ModDataComponents.GHOST_MODULES.get());
        } else {
            stack.set(
                    ModDataComponents.GHOST_MODULES.get(),
                    List.copyOf(result)
            );
        }
    }

    /**
     * 移除指定模块及其全部属性数据。
     */
    public static void removeModule(
            ItemStack stack,
            ResourceLocation moduleId
    ) {
        Objects.requireNonNull(stack, "stack");
        Objects.requireNonNull(moduleId, "moduleId");

        GhostModuleContainer container = createContainer(stack);

        if (!container.hasModule(moduleId)) {
            return;
        }

        container.removeModule(moduleId);

        saveContainer(stack, container);
    }

    /**
     * 从 ItemStack 当前的数据组件创建临时容器。
     */
    private static GhostModuleContainer createContainer(ItemStack stack) {
        GhostModuleContainer container = new GhostModuleContainer(() -> composition(stack));
        container.loadEntries(getModules(stack));
        return container;
    }

    /**
     * 将容器中的模块列表写回 ItemStack。
     */
    private static void saveContainer(
            ItemStack stack,
            GhostModuleContainer container
    ) {
        List<GhostModuleData.Entry> modules = container.getModules();

        if (modules.isEmpty()) {
            stack.remove(ModDataComponents.GHOST_MODULES.get());
        } else {
            stack.set(
                    ModDataComponents.GHOST_MODULES.get(),
                    List.copyOf(modules)
            );
        }
    }

    /**
     * 原位更新已有条目，保证同强度主导者不会因写入状态而轮换。
     *
     * 使用完整条目替换，确保通用属性和专属数据均以新条目为准。
     */
    private static List<GhostModuleData.Entry> mergeEntry(
            List<GhostModuleData.Entry> existing,
            GhostModuleData.Entry newEntry
    ) {
        java.util.ArrayList<GhostModuleData.Entry> result =
                new java.util.ArrayList<>(existing);

        for (int i=0;i<result.size();i++) {
            if (!result.get(i).id().equals(newEntry.id())) continue;
            result.set(i,newEntry);
            return List.copyOf(result);
        }
        result.add(newEntry);

        return List.copyOf(result);
    }
}