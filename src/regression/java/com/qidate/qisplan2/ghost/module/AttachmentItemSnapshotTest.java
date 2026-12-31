package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.host.LegacyGhostHosts;
import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.client.GhostHeldItemUpdate;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.host.attachment.AttachedGhostHost;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachedItemSnapshot;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachmentRecord;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import com.qidate.qisplan2.ghost.module.implementation.CoffinNailModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostBookModule;
import com.qidate.qisplan2.item.GhostPreset;
import com.qidate.qisplan2.item.ModularGhostItem;
import com.qidate.qisplan2.block.ModularGhostBlock;
import net.minecraft.world.level.block.Block;
import java.util.List;
import java.util.Map;
import net.neoforged.fml.loading.LoadingModList;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 独立进程使用真实物品、组件 Codec 和注册表验证附着快照，不以手写 NBT 冒充物品往返。 */
public final class AttachmentItemSnapshotTest {
    /** 失败直接终止 Gradle 检查。 */
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    /** 使用真实的方块状态集合校验模型，避免新增外壳后出现紫黑缺图或变体冲突。 */
    private static void checkModels(ModularGhostBlock block) {
        var root = "/assets/qisplan2/";
        var variants = asset(root + "blockstates/modular_ghost_block.json").getAsJsonObject("variants");
        for (var state : block.getStateDefinition().getPossibleStates()) {
            var values = new java.util.HashSet<String>();
            for (var property : state.getProperties()) values.add(property.getName() + "=" + value(state, property));
            long matches = variants.keySet().stream().filter(key -> values.containsAll(List.of(key.split(",")))).count();
            check(matches == 1, "方块模型必须且只能匹配一次 " + state);
        }
        var overrides = asset(root + "models/item/modular_ghost_item.json").getAsJsonArray("overrides");
        var zh = asset(root + "lang/zh_cn.json");
        var en = asset(root + "lang/en_us.json");
        for (var preset : GhostPreset.values()) {
            var key = preset.translation();
            check(zh.has(key) && en.has(key), "缺少预设名称 " + key);
            if (preset == GhostPreset.EMPTY) continue;
            var predicate = preset.id().withPrefix("shell/").toString();
            boolean found = false;
            for (var override : overrides) {
                var conditions = override.getAsJsonObject().getAsJsonObject("predicate");
                if (conditions.size() == 1 && conditions.has(predicate)) found = true;
            }
            check(found, "缺少预设物品模型 " + predicate);
        }
    }

    private static <T extends Comparable<T>> String value(net.minecraft.world.level.block.state.BlockState state,
            net.minecraft.world.level.block.state.properties.Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static com.google.gson.JsonObject asset(String path) {
        try (var stream = AttachmentItemSnapshotTest.class.getResourceAsStream(path)) {
            check(stream != null, "资源不存在 " + path);
            return com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(stream,
                    java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException e) { throw new AssertionError(e); }
    }

    /** 仅在独立回归进程中注册两个通用载体和模块组件，不启动世界或修改正式注册流程。 */
    public static void main(String[] args) {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ((MappedRegistry<DataComponentType<?>>) BuiltInRegistries.DATA_COMPONENT_TYPE).unfreeze();
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, ResourceLocation.parse("qisplan2:ghost_modules"),
                DataComponentType.<List<GhostModuleData.Entry>>builder().persistent(GhostModuleData.CODEC).build());
        ((MappedRegistry<Item>) BuiltInRegistries.ITEM).unfreeze();
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, ResourceLocation.parse("qisplan2:ghost_shell"),
                DataComponentType.<String>builder().persistent(com.mojang.serialization.Codec.STRING).build());
        ((MappedRegistry<Block>) BuiltInRegistries.BLOCK).unfreeze();
        var block=Registry.register(BuiltInRegistries.BLOCK,ResourceLocation.parse("qisplan2:modular_ghost_block"),
                new ModularGhostBlock(Block.Properties.of().noOcclusion()));
        var item=Registry.register(BuiltInRegistries.ITEM,ResourceLocation.parse("qisplan2:modular_ghost_item"),
                new ModularGhostItem(block,new Item.Properties()));
        checkModels(block);
        for (var state:block.getStateDefinition().getPossibleStates()) {
            check(ModularGhostBlock.door(state)==(state.getValue(ModularGhostBlock.SHELL)==GhostPreset.GHOST_DOOR),
                    "普通结构不能被当作门");
        }
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        BalancePlanTest.debugStrengthRoundTrip(registries);
        BlockDomainTest.run(GhostPreset.GHOST_BLANK_SWORD.stack());
        var definition = new CoffinNailModule();
        GhostModuleRegistry.register(definition);
        GhostModuleRegistry.register(new GhostBookModule());

        // 原注册名可能只有组件差量，迁移要保留玩家的修改及主动清空。
        var legacy = new CompoundTag();
        legacy.putString("id", "qisplan2:coffin_nail");
        legacy.putInt("count", 1);
        var converted = LegacyGhostHosts.item(legacy, registries);
        check(GhostPreset.of(ItemStack.parseOptional(registries, converted)) == GhostPreset.COFFIN_NAIL, "旧棺材钉还原外壳");
        check(LegacyGhostHosts.item(converted, registries) == converted, "迁移后再次加载不重复处理");
        var patch = new CompoundTag();
        patch.put("!qisplan2:ghost_modules", new CompoundTag());
        legacy.put("components", patch);
        check(GhostItemData.getModules(GhostAttachedItemSnapshot.restore(legacy, registries)).isEmpty(), "保留主动移除的模块");
        var piano = new CompoundTag();
        piano.putString("Name", "qisplan2:ghost_piano");
        var props = new CompoundTag();
        props.putString("part", "right");
        props.putString("facing", "west");
        piano.put("Properties", props);
        var migrated = LegacyGhostHosts.state(piano);
        var state = net.minecraft.world.level.block.state.BlockState.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, migrated).getOrThrow();
        check(state.is(block) && state.getValue(ModularGhostBlock.SHELL) == GhostPreset.GHOST_PIANO
                && !ModularGhostBlock.primary(state) && state.getValue(ModularGhostBlock.FACING)==net.minecraft.core.Direction.WEST,
                "旧钢琴副格保留方向及主副位置");
        check(GhostPreset.GHOST_DOOR.stack(List.of()).get(ModDataComponents.GHOST_MODULES.get()).isEmpty(), "空外壳不补回模块");

        var plain = GhostPreset.COFFIN_NAIL.stack();
        var old = (CompoundTag) plain.save(registries);
        check(old.getCompound("components").contains("qisplan2:ghost_modules"), "通用物品应显式保存预设模块");
        var saved = GhostAttachedItemSnapshot.save(plain, registries);
        check(saved.getCompound("components").contains("qisplan2:ghost_modules"), "默认棺材钉也必须显式保存模块");
        check(ItemStack.isSameItemSameComponents(plain, GhostAttachedItemSnapshot.restore(saved, registries)), "默认棺材钉组件完整往返");
        check(ItemStack.isSameItemSameComponents(plain, GhostAttachedItemSnapshot.restore(old, registries)), "预设物品往返");

        var original = GhostPreset.GHOST_BLANK_SWORD.stack();
        original.setDamageValue(137);
        original.set(DataComponents.CUSTOM_NAME, Component.literal("带棺材钉模块的白板剑"));
        var custom = new CompoundTag(); custom.putString("test", "模块私有数据"); custom.putInt("progress", 91);
        var modules = List.of(new GhostModuleData.Entry(CoffinNailModule.ID, 73, 26, true, true, custom),
                new GhostModuleData.Entry(GhostBookModule.ID, 19, 8, false, false, new CompoundTag()));
        var egg=new ItemStack(Items.PIG_SPAWN_EGG);
        var marker=new CompoundTag();marker.putString("GhostModule",CoffinNailModule.ID.toString());
        var spawnData=ModularGhostEntity.createSpawnData(modules);
        egg.set(DataComponents.CUSTOM_DATA,CustomData.of(marker));
        egg.set(DataComponents.ENTITY_DATA,CustomData.of(spawnData));
        egg.set(ModDataComponents.GHOST_MODULES.get(),modules);
        check(GhostItemData.getModules(egg).isEmpty(),"旧刷怪蛋模板不能成为活跃物品模块");
        check(egg.get(DataComponents.ENTITY_DATA).copyTag().equals(spawnData),"过滤旧模板不得丢失待生成实体的模块数据");
        egg.remove(ModDataComponents.GHOST_MODULES.get());
        check(GhostItemData.getModules(egg).isEmpty(),"新刷怪蛋仅保存实体数据");
        original.set(ModDataComponents.GHOST_MODULES.get(), modules);
        var ticking = original.copy();
        ticking.set(ModDataComponents.GHOST_MODULES.get(),List.of(
                new GhostModuleData.Entry(CoffinNailModule.ID,73,26.1),modules.get(1)));
        check(GhostHeldItemUpdate.continuous(original,ticking),"复苏更新不触发换手");
        ticking.setDamageValue(138);
        check(!GhostHeldItemUpdate.continuous(original,ticking),"真实耐久变化保留原版判定");
        check(!GhostHeldItemUpdate.continuous(original,plain),"换物品必须保留动画");
        original.remove(DataComponents.ATTRIBUTE_MODIFIERS);
        var originId = UUID.randomUUID();
        var record = new GhostAttachmentRecord(originId, GhostAttachedItemSnapshot.save(original.copyWithCount(1), registries), true);
        var stored = record.save();
        original.setDamageValue(5); // 插入后的手中副本变化不能污染已保存来源。
        original.set(ModDataComponents.GHOST_MODULES.get(), List.of());
        var loaded = GhostAttachmentRecord.load(stored).orElseThrow();
        var returned = GhostAttachedItemSnapshot.restore(loaded.item(), registries);
        check(returned.getItem() == item && GhostPreset.of(returned)==GhostPreset.GHOST_BLANK_SWORD && returned.getCount() == 1, "取出必须仍为同类型白板剑，不能变成棺材钉");
        check(returned.getDamageValue() == 137 && returned.getHoverName().getString().equals("带棺材钉模块的白板剑"), "耐久与名称必须保留");
        check(GhostItemData.getModules(returned).equals(modules), "模块强度、复苏、沉睡、死机、customData及其他模块必须全部保留");
        check(!returned.has(DataComponents.ATTRIBUTE_MODIFIERS), "显式删除的默认组件不能复活");
        check(loaded.instance().equals(originId), "重载不更换附着来源身份");
        var host = new AttachedGhostHost(returned);
        check(!definition.getSuppressions(new GhostModuleContext(host, CoffinNailModule.ID)).isEmpty(),
                "白板剑上的棺材钉模块必须通过相同接口形成压制");
        var again = GhostAttachedItemSnapshot.restore(GhostAttachedItemSnapshot.save(returned, registries), registries);
        check(ItemStack.isSameItemSameComponents(returned, again), "多次保存重载不能改变组件");

        var empty = GhostPreset.COFFIN_NAIL.stack();
        empty.set(ModDataComponents.GHOST_MODULES.get(), List.of());
        check(GhostItemData.getModules(GhostAttachedItemSnapshot.restore(
                GhostAttachedItemSnapshot.save(empty, registries), registries)).isEmpty(), "空模块列表不得恢复物品默认棺材钉模块");
        var absent = saved.copy(); absent.getCompound("components").remove("qisplan2:ghost_modules");
        check(!GhostAttachedItemSnapshot.restore(absent, registries).has(ModDataComponents.GHOST_MODULES.get()),
                "完整快照中不存在的组件不能被物品默认值重新注入");
        System.out.println("Real coffin nail and blank sword full-component snapshot round-trip checks passed");
    }
}
