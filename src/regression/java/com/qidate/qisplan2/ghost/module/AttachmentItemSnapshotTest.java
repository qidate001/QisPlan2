package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.environment.GhostAttachmentKind;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;

import com.qidate.qisplan2.ghost.module.host.LegacyGhostHosts;
import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.client.GhostHeldItemUpdate;
import com.qidate.qisplan2.client.GhostShellModels;
import com.qidate.qisplan2.client.renderer.GhostShellLayout;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.BlockModelDefinition;
import net.minecraft.client.resources.model.BlockStateModelLoader.LoadedJson;
import java.util.HashMap;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.host.attachment.AttachedGhostHost;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachedItemSnapshot;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachmentRecord;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import com.qidate.qisplan2.ghost.module.implementation.CoffinNailModule;
import com.qidate.qisplan2.item.GhostPreset;
import com.qidate.qisplan2.ghost.module.implementation.GhostBookModule;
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
    private static GhostPreset preset(String path) {
        return GhostPreset.require(ResourceLocation.fromNamespaceAndPath("qisplan2",path));
    }

    /** 失败直接终止 Gradle 检查。 */
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    /** 使用真实的方块状态集合校验模型，避免新增外壳后出现紫黑缺图或变体冲突。 */
    private static void checkModels(ModularGhostBlock block) {
        var root = "/assets/qisplan2/";
        var files = new HashMap<ResourceLocation, List<LoadedJson>>();
        var items = new HashMap<ResourceLocation, BlockModel>();
        var fallback = asset(root + GhostShellModels.BLOCK.getPath());
        check(fallback.getAsJsonObject("variants").keySet().equals(java.util.Set.of("")), "通用方块只保留默认模型");
        files.put(GhostShellModels.BLOCK, List.of(new LoadedJson("base", fallback)));
        var base = BlockModel.fromString(asset(root + GhostShellModels.ITEM.getPath()).toString());
        check(base.getOverrides().isEmpty(), "通用物品不应枚举外壳");
        items.put(GhostShellModels.ITEM, base);
        var zh = asset(root + "lang/zh_cn.json");
        var en = asset(root + "lang/en_us.json");
        for (var preset : GhostPreset.values()) {
            var key = preset.translation();
            check(zh.has(key) && en.has(key), "缺少预设名称 " + key);
            if (preset == GhostPreset.EMPTY) continue;
            var model = GhostShellModels.itemFile(preset);
            if (AttachmentItemSnapshotTest.class.getResource(root + model.getPath()) != null)
                items.put(model, BlockModel.fromString(asset(root + model.getPath()).toString()));
            if (!preset.placeable() || preset == GhostPreset.EMPTY_BLOCK) continue;
            var path = GhostShellModels.blockFile(preset);
            var json = asset(root + path.getPath());
            files.put(path, List.of(new LoadedJson("base", json)));
            var layout = GhostShellLayout.parse(json.getAsJsonObject("qisplan2:display"));
            if (preset == preset("ghost_piano")) {
                var display = asset(root + model.getPath()).get("parent").getAsString().split(":",2);
                check(display[0].equals("qisplan2") && asset(root+"models/"+display[1]+".json")
                        .get("parent").getAsString().equals("builtin/entity"), "钢琴物品应使用形态渲染");
                check(layout.offscreen() && preset.block().renderShape()==net.minecraft.world.level.block.RenderShape.ENTITYBLOCK_ANIMATED,
                        "双格钢琴应由主格绘制完整模型");
            }
            for (var state : block.getStateDefinition().getPossibleStates()) {
                if (state.getValue(ModularGhostBlock.SHELL) != preset || !ModularGhostBlock.primary(state)) continue;
                var pose = new com.mojang.blaze3d.vertex.PoseStack();
                layout.apply(state, pose);
                var origin = pose.last().pose().transformPosition(new org.joml.Vector3f());
                var facing = state.getValue(ModularGhostBlock.FACING);
                if (preset == preset("ghost_door") && state.getValue(ModularGhostBlock.OPEN)) {
                    facing = state.getValue(ModularGhostBlock.HINGE) == net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT
                            ? facing.getClockWise() : facing.getCounterClockWise();
                }
                // 用朝向向量推算原点，独立于渲染器的矩阵变换。
                float depth = switch (preset.getSerializedName()) {
                    case "ghost_door" -> 6.5f;
                    case "ghost_piano" -> -1.5f;
                    case "ghost_door_plate" -> 7.5f;
                    case "ghost_tombstone" -> -5f;
                    default -> 0f;
                };
                float side = preset == preset("ghost_piano") ? 8f : 0f;
                float height = preset == preset("ghost_door_plate") ? 7f / 16 : 0;
                float x = .5f + (side * facing.getClockWise().getStepX() - depth * facing.getStepX()) / 16;
                float z = .5f + (side * facing.getClockWise().getStepZ() - depth * facing.getStepZ()) / 16;
                check(origin.distance(x, height, z) < .00001f, "挂点错位 " + state + " " + origin);
                if (preset == preset("ghost_piano")) {
                    // 基岩模型键盘朝局部 -Z，应位于放置者一侧。琴背高、键盘低，四个朝向分别检查。
                    var front = pose.last().pose().transformDirection(new org.joml.Vector3f(0,0,-1));
                    check(front.distance(-facing.getStepX(),0,-facing.getStepZ())<.00001f, "琴键朝向错误 "+state);
                    var boxes = state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,
                            net.minecraft.core.BlockPos.ZERO).toAabbs();
                    float dx = front.x()*.25f, dz = front.z()*.25f;
                    check(boxes.stream().anyMatch(b -> b.contains(.5-dx,1.9,.5-dz))
                            && boxes.stream().anyMatch(b -> b.contains(.5+dx,1.02,.5+dz))
                            && boxes.stream().noneMatch(b -> b.contains(.5+dx,1.04,.5+dz)),
                            "琴身与键盘碰撞错位 "+state);
                }
            }
        }

        var context = new BlockModelDefinition.Context();
        context.setDefinition(block.getStateDefinition());
        var variants = new java.util.HashSet<String>();
        for (var layer : GhostShellModels.blocks(files).get(GhostShellModels.BLOCK)) {
            var parsed = BlockModelDefinition.fromJsonElement(context, layer.data());
            for (String key : parsed.getVariants().keySet()) {
                if (!key.isEmpty()) check(variants.add(key), "模型变体重复 " + key);
            }
        }
        for (var state : block.getStateDefinition().getPossibleStates()) {
            var values = new java.util.HashSet<String>();
            for (var property : state.getProperties()) values.add(property.getName() + "=" + value(state, property));
            long matches = variants.stream().filter(key -> values.containsAll(List.of(key.split(",")))).count();
            int expected = state.getValue(ModularGhostBlock.SHELL) == GhostPreset.EMPTY_BLOCK ? 0 : 1;
            check(matches == expected, "方块外壳模型缺失或冲突 " + state);
        }

        // 局部资源包覆盖一个琴键方向时，其余方向及其他外壳的模型仍沿用原定义。
        var piano = GhostShellModels.blockFile(preset("ghost_piano"));
        var patch = com.google.gson.JsonParser.parseString("""
                {"variants":{"facing=north,half=upper":{"model":"minecraft:block/stone"}}}
                """);
        files.put(piano, List.of(files.get(piano).getFirst(), new LoadedJson("patch", patch)));
        var layers = GhostShellModels.blocks(files).get(GhostShellModels.BLOCK);
        var custom = layers.stream().filter(layer -> layer.source().equals("patch")).findFirst().orElseThrow();
        check(custom.data().getAsJsonObject().getAsJsonObject("variants").keySet()
                .equals(java.util.Set.of("shell=ghost_piano,facing=north,half=upper")), "局部资源覆盖越界");
        check(layers.size() == files.size() + 1, "覆盖不能吞掉原资源层");

        // 模拟没有专属物品展示文件的外壳。只增加谓词，不要求在通用模型里补名单。
        var defaults = new HashMap<ResourceLocation,BlockModel>();
        defaults.put(GhostShellModels.ITEM,BlockModel.fromString(asset(root + GhostShellModels.ITEM.getPath()).toString()));
        var generic = GhostShellModels.itemFile(GhostPreset.EMPTY);
        defaults.put(generic, BlockModel.fromString(asset(root + generic.getPath()).toString()));
        var routesWithoutFiles = GhostShellModels.items(defaults).get(GhostShellModels.ITEM).getOverrides();
        for (var preset : GhostPreset.creative()) {
            var predicate = preset.id().withPrefix("shell/");
            check(routesWithoutFiles.stream().anyMatch(route -> route.getModel().equals(GhostPreset.EMPTY.id().withPrefix("item/"))
                    && route.getPredicates().anyMatch(condition -> condition.getProperty().equals(predicate))),
                    "缺少默认形态展示 " + preset);
        }

        var overrides = GhostShellModels.items(items).get(GhostShellModels.ITEM).getOverrides();
        for (var preset : GhostPreset.values()) {
            if (preset == GhostPreset.EMPTY) continue;
            var predicate = preset.id().withPrefix("shell/");
            var routes = overrides.stream().filter(o -> o.getPredicates().anyMatch(p -> p.getProperty().equals(predicate))).toList();
            if (!items.containsKey(GhostShellModels.itemFile(preset))) continue;
            var local = items.get(GhostShellModels.itemFile(preset)).getOverrides();
            check(routes.size() == 1 + local.size(), "预设变体数量错误 " + predicate);
            check(routes.getFirst().getModel().equals(preset.id().withPrefix("item/")), "预设默认模型错误 " + preset);
            for (int i = 0; i < local.size(); i++) {
                var route = routes.get(i + 1);
                check(route.getModel().equals(local.get(i).getModel())
                        && route.getPredicates().skip(1).toList().equals(local.get(i).getPredicates().toList()),
                        "物品特殊状态丢失 " + preset);
            }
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
        GhostModuleRegistry.bootstrap();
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
        var sword = Registry.register(BuiltInRegistries.ITEM,ResourceLocation.parse("qisplan2:ghost_blank_sword"),
                new com.qidate.qisplan2.item.GhostBlankSword());
        checkModels(block);
        for (var state:block.getStateDefinition().getPossibleStates()) {
            check(ModularGhostBlock.door(state)==(state.getValue(ModularGhostBlock.SHELL)==preset("ghost_door")),
                    "普通结构不能被当作门");
        }
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        BalancePlanTest.debugStrengthRoundTrip(registries);
        BlockDomainTest.run(new net.minecraft.world.item.ItemStack(sword));
        var definition = new CoffinNailModule();

        // 原注册名可能只有组件差量，迁移要保留玩家的修改及主动清空。
        var legacy = new CompoundTag();
        legacy.putString("id", "qisplan2:coffin_nail");
        legacy.putInt("count", 1);
        var converted = LegacyGhostHosts.item(legacy, registries);
        check(GhostPreset.of(ItemStack.parseOptional(registries, converted)) == preset("coffin_nail"), "旧棺材钉还原外壳");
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
        check(state.is(block) && state.getValue(ModularGhostBlock.SHELL) == preset("ghost_piano")
                && !ModularGhostBlock.primary(state) && state.getValue(ModularGhostBlock.FACING)==net.minecraft.core.Direction.WEST,
                "旧钢琴副格保留方向及主副位置");
        check(preset("ghost_door").stack(List.of()).get(ModDataComponents.GHOST_MODULES.get()).isEmpty(), "空外壳不补回模块");

        var plain = preset("coffin_nail").stack();
        var old = (CompoundTag) plain.save(registries);
        check(old.getCompound("components").contains("qisplan2:ghost_modules"), "通用物品应显式保存预设模块");
        var saved = GhostAttachedItemSnapshot.save(plain, registries);
        check(saved.getCompound("components").contains("qisplan2:ghost_modules"), "默认棺材钉也必须显式保存模块");
        check(ItemStack.isSameItemSameComponents(plain, GhostAttachedItemSnapshot.restore(saved, registries)), "默认棺材钉组件完整往返");
        check(ItemStack.isSameItemSameComponents(plain, GhostAttachedItemSnapshot.restore(old, registries)), "预设物品往返");

        var previousSword = new ItemStack(item);
        previousSword.set(ModDataComponents.GHOST_SHELL.get(),"ghost_blank_sword");
        previousSword.set(ModDataComponents.GHOST_MODULES.get(),GhostItemData.getModules(plain));
        previousSword.set(DataComponents.CUSTOM_NAME,Component.literal("保留名称"));
        var upgraded = GhostAttachedItemSnapshot.restore(GhostAttachedItemSnapshot.save(previousSword,registries),registries);
        check(upgraded.getItem()==sword && !upgraded.has(ModDataComponents.GHOST_SHELL.get())
                && GhostItemData.getModules(upgraded).equals(GhostItemData.getModules(plain))
                && upgraded.getHoverName().getString().equals("保留名称"),"白板剑应迁回独立容器");
        var original = new ItemStack(sword);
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
        check(returned.getItem() == sword && GhostPreset.of(returned)==GhostPreset.EMPTY && returned.getCount() == 1, "取出必须仍为同类型白板剑，不能变成棺材钉");
        check(returned.getDamageValue() == 137 && returned.getHoverName().getString().equals("带棺材钉模块的白板剑"), "耐久与名称必须保留");
        check(GhostItemData.getModules(returned).equals(modules), "模块强度、复苏、沉睡、死机、customData及其他模块必须全部保留");
        check(!returned.has(DataComponents.ATTRIBUTE_MODIFIERS), "显式删除的默认组件不能复活");
        check(loaded.instance().equals(originId), "重载不更换附着来源身份");
        var wrap = new GhostAttachmentRecord(java.util.UUID.randomUUID(),loaded.item(),true,GhostAttachmentKind.WRAP);
        var peer = new GhostAttachmentRecord(java.util.UUID.randomUUID(),loaded.item(),true);
        check(!loaded.reaches(peer) && !peer.reaches(loaded),"同一宿主上的插入物彼此隔离");
        check(loaded.reaches(wrap) && peer.reaches(wrap) && !wrap.reaches(loaded),"所有插入物贯穿包裹层");
        check(GhostAttachmentRecord.load(wrap.save()).orElseThrow().kind()==GhostAttachmentKind.WRAP,"包裹类型持久化");
        stored.remove("kind");
        check(GhostAttachmentRecord.load(stored).orElseThrow().kind()==GhostAttachmentKind.INSERT,"旧附着记录默认插入");
        var host = new AttachedGhostHost(returned,loaded.kind(),GhostSuppressionState.NONE);
        check(!definition.getSuppressions(new GhostModuleContext(host, CoffinNailModule.ID)).isEmpty(),
                "白板剑上的棺材钉模块必须通过相同接口形成压制");
        var again = GhostAttachedItemSnapshot.restore(GhostAttachedItemSnapshot.save(returned, registries), registries);
        check(ItemStack.isSameItemSameComponents(returned, again), "多次保存重载不能改变组件");

        var empty = preset("coffin_nail").stack();
        empty.set(ModDataComponents.GHOST_MODULES.get(), List.of());
        check(GhostItemData.getModules(GhostAttachedItemSnapshot.restore(
                GhostAttachedItemSnapshot.save(empty, registries), registries)).isEmpty(), "空模块列表不得恢复物品默认棺材钉模块");
        var absent = saved.copy(); absent.getCompound("components").remove("qisplan2:ghost_modules");
        check(!GhostAttachedItemSnapshot.restore(absent, registries).has(ModDataComponents.GHOST_MODULES.get()),
                "完整快照中不存在的组件不能被物品默认值重新注入");
        System.out.println("Real coffin nail and blank sword full-component snapshot round-trip checks passed");
    }
}
