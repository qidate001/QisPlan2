package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.ability.flow.*;
import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModule;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostUmbrellaModule;

import com.qidate.qisplan2.ghost.module.implementation.calling.CallingGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.candle.WhiteGhostCandleModule;
import com.qidate.qisplan2.ghost.module.implementation.candle.RedGhostCandleModule;
import com.qidate.qisplan2.ghost.module.implementation.InvisibleGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostPianoModule;
import com.qidate.qisplan2.ghost.module.implementation.tombstone.GhostTombstoneModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostStoneBricksModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostShroudModule;
import com.qidate.qisplan2.ghost.module.implementation.CoffinNailModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostBookModule;
import com.qidate.qisplan2.ghost.module.implementation.porcelain.GhostPorcelainModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostCarpetModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostGrassModule;
import com.qidate.qisplan2.ghost.module.implementation.UntouchableGhostModule;
import com.qidate.qisplan2.client.screen.AbilityWheelLayout;
import com.qidate.qisplan2.client.screen.AbilityWheelCursor;
import com.qidate.qisplan2.client.screen.AbilityWheelProfileTest;
import com.qidate.qisplan2.client.screen.AbilityWheelSlots;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.environment.GhostWorldAccess;
import com.qidate.qisplan2.ghost.module.environment.GhostDomainAccess;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import com.google.gson.JsonParser;
import com.qidate.qisplan2.ghost.module.implementation.door.open.OpeningGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.door.close.ClosingGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.eye.GhostEyeModule;
import com.qidate.qisplan2.ghost.module.implementation.mist.GhostMistModule;
import com.qidate.qisplan2.ghost.module.implementation.door.knock.KnockingGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.nightwanderer.NightWandererModule;
import com.qidate.qisplan2.ghost.module.implementation.divinationslip.GhostDivinationSlipModule;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** 无需客户端窗口：验证轮盘命中、目录过滤及真正通过世界端口执行的主动媒介。 */
public final class AbilityWheelTest {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("qisplan2_test", "wheel");
    private static boolean allowed;
    private static int effects;
    private static class Host implements GhostModuleHost {
        /** 故意使用死机模块，确保主动渠道仍可使用。 */
        public List<GhostModuleData.Entry> getModules() {
            return List.of(new GhostModuleData.Entry(ID, 30, 5, true, false, new CompoundTag()));
        }
        /** 不提供任何玩家类型，证明主动能力定义只依赖抽象世界端口。 */
        public GhostWorldAccess moduleWorld(ResourceLocation id) {
            return (GhostWorldAccess)Proxy.newProxyInstance(GhostWorldAccess.class.getClassLoader(),
                    new Class<?>[]{GhostWorldAccess.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "canToggleDomain" -> allowed;
                        case "toggleDomain" -> { effects++; yield true; }
                        default -> throw new AssertionError("Unexpected world operation: " + method.getName());
                    });
        }
    }
    /** 执行一个断言并提供可定位的失败原因。 */
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    /** 覆盖一到十个槽位的方向、取消区和多圈切换，以及执行期媒介。 */
    public static void run() {
        verifyDefinitions();
        verifyUnlocks();
        verifyDomainShortcuts();
        for (int count = 1; count <= 10; count++) {
            for (int index = 0; index < count; index++) {
                double angle = -Math.PI / 2 + index * Math.PI * 2 / count;
                check(AbilityWheelLayout.index(Math.cos(angle)*80, Math.sin(angle)*80, 40, 120, count) == index,
                        "每个扇区中心应命中对应槽位");
            }
        }
        check(AbilityWheelLayout.index(0, 0, 40, 120, 10) == -1, "中心必须取消");
        check(AbilityWheelLayout.index(121, 0, 40, 120, 10) == -1, "圆环外必须取消");
        check(AbilityWheelLayout.index(80, 0, 40, 120, 0) == -1, "空目录不能命中");
        GhostModuleRegistry.register(new GhostModule() {
            /** 测试模块使用单独命名空间，不污染正式模块。 */
            public ResourceLocation getId() { return ID; }
            /** 任意模块直接声明十二个技能，框架不需要认识其 ID。 */
            public List<GhostAbility> getIntrinsicAbilities() {
                var list = new ArrayList<GhostAbility>();
                for (int i = 0; i < 12; i++) list.add(new DefinedGhostAbility(
                        ResourceLocation.fromNamespaceAndPath(ID.getNamespace(), "custom_" + i),
                        ResourceLocation.parse("minecraft:textures/item/ender_eye.png"),
                        c -> c.getModuleContext().world().canToggleDomain(),new GhostAbilityFlow<>(GhostAbilityBehavior.instant(), c -> List.of(GhostAbilityFlow.LOCAL), (c, resolvedTarget, resolvedIntensity) ->  c.getModuleContext().world().toggleDomain())));
                return list;
            }
        });
        var host = new Host();
        check(GhostAbilityCatalog.all(host).size() == 12, "列出全部模块声明能力且死机不隐藏技能");
        check(GhostAbilityCatalog.wheel(host).size() == 12, "轮盘应保留所有公开技能");
        verifySlots(GhostAbilityCatalog.all(host));
        verifySpiral(GhostAbilityCatalog.wheel(host));
        AbilityWheelProfileTest.run(GhostAbilityCatalog.wheel(host));
        var first = GhostAbilityCatalog.wheel(host).getFirst();
        var call = new GhostAbilityContext(host, ID, first.ability().getId(), GhostAbilityContext.Source.POSSESSION, null);
        allowed = false;
        check(!GhostAbilityExecutor.tryExecuteWithResult(call) && effects == 0, "媒介不符不能产生效果");
        allowed = true;
        check(GhostAbilityExecutor.tryExecuteWithResult(call) && effects == 1, "死机仍可通过媒介主动释放");
        var deferred = GhostAbilityExecutor.prepareDeferred(call);
        check(deferred != null, "媒介满足时应可准备延迟能力");
        allowed = false;
        deferred.run();
        check(effects == 1, "实际执行前必须重新校验媒介");
        System.out.println("Ability catalog, media and wheel geometry regression checks passed");
    }
    /** 主圈连续旋转与外圈独立导航。 */
    private static void verifySpiral(List<GhostAbilityCatalog.Entry> catalog) {
        var pins = new AbilityWheelSlots(catalog.stream().map(AbilityWheelSlots.Key::of).toList());
        var slots = pins.resolve(catalog);
        check(slots.equals(catalog), "十槽后按声明顺序追加");
        pins.assign(0, AbilityWheelSlots.Key.of(catalog.get(11)));
        check(pins.resolve(catalog).get(0) == catalog.get(11) && new HashSet<>(pins.resolve(catalog)).size()==12,
                "自定义首圈不能导致遗漏或重复");
        var wheel = new AbilityWheelCursor(slots,catalog);
        check(wheel.spiral() && wheel.visibleCount()==10, "打开即显示螺旋，前景保留十个方向");
        int initial = wheel.first();
        check(wheel.spiralDistance(3)==-4.5 && wheel.spiralDistance(-6)==4.5, "交界位于右下方");
        wheel.move(-Math.sin(AbilityWheelCursor.STEP), -Math.cos(AbilityWheelCursor.STEP), 0);
        check(wheel.target()==catalog.getLast(), "从中心直接指向左上应命中末槽");
        wheel.move(0,-1,0);
        check(wheel.target()==catalog.getFirst(), "末槽顺时针回到首槽");
        wheel.move(-Math.sin(AbilityWheelCursor.STEP), -Math.cos(AbilityWheelCursor.STEP), 0);
        check(wheel.target()==catalog.getLast(), "首槽逆时针回到末槽");
        wheel = new AbilityWheelCursor(slots,catalog);
        wheel.move(0,-.579,0);
        check(wheel.target()==null, "装饰圈内取消");
        wheel.move(0,-.59,0);
        check(wheel.target()==catalog.getFirst() && wheel.first()==initial, "装饰圈外按方向选中，首次悬停不换布局");
        double startDistance = wheel.spiralDistance(0);
        double quarter = AbilityWheelCursor.STEP / 4;
        wheel.move(Math.sin(quarter), -Math.cos(quarter), 1);
        check(Math.abs(wheel.spiralDistance(0)-startDistance-.25)<1e-8, "同一扇区内顺时针也会逐渐放大");
        wheel.move(Math.sin(quarter*4), -Math.cos(quarter*4), 2);
        check(wheel.first()==initial+1 && Math.abs(wheel.spiralDistance(0)-startDistance-1)<1e-8,
                "淡出交界跟着指针走，原槽继续变大");
        wheel.move(0,-1,3);
        check(wheel.first()==initial && wheel.spiralDistance(0)==startDistance, "反向转动还原大小");
        for (int i=0; i<53; i++) {
            int step = i<=21 ? i : 42-i;
            double angle = step * AbilityWheelCursor.STEP;
            wheel.move(Math.sin(angle), -Math.cos(angle), i);
            check(wheel.target()==catalog.get(Math.floorMod(step,12)), "跨圈与反向选择 "+step);
        }
        check(wheel.first()==initial-10, "反向转过一圈时交界同步转动");
        int before = wheel.first();
        wheel.move(0,0,60);
        check(wheel.target()==null && wheel.spiral() && wheel.first()==before, "回中心取消但保留螺旋位置");
        wheel = new AbilityWheelCursor(slots,catalog);
        wheel.move(0,-1,0);
        long delay = AbilityWheelCursor.HOVER_NS;
        check(wheel.reveal(delay-1)==0 && wheel.reveal(delay+1)>0, "外圈应在停留门槛之后开始展开");
        wheel.move(0,-1.6,delay/2);
        long later = delay + 200_000_000L;
        wheel.move(0,-1.6,later);
        check(wheel.secondary()<0 && wheel.target()==catalog.getFirst() && wheel.reveal(later)==0,
                "快速甩出后停在外圈不会误选");
        wheel.move(0,-1,later+1);
        long switched = later + 1 + delay;
        wheel.move(1,0.25,switched);
        long opened = switched + delay + 200_000_000L;
        check(wheel.reveal(switched+delay/2)==0 && wheel.reveal(opened)==1, "切换主槽重新计时");
        int anchor = wheel.selected();
        check(wheel.count()==9 && wheel.total()==11, "外圈排除自身并限制可见数量");
        for (int i=0; i<wheel.count(); i++) {
            double a = wheel.fanAngle(i);
            wheel.move(1.5*Math.cos(a),1.5*Math.sin(a),opened+i);
            check(wheel.selected()==anchor && wheel.secondary()==i && wheel.target()!=slots.get(anchor),
                    "外圈移动保留父槽并选中对应技能");
        }
        wheel.scroll(2,opened+10);
        check(wheel.target()==catalog.getLast(), "外圈滚动可达最后一项");
        wheel.move(0,2,opened+20);
        check(wheel.target()==catalog.get(5), "移出外沿仍按方向选择");
        wheel = new AbilityWheelCursor(slots,catalog);
        wheel.move(0,-3,64);
        check(wheel.target()==catalog.getFirst(), "快速甩向远处保持主槽");
        wheel.move(0,-3,65);
        check(wheel.target()==catalog.getFirst(), "重复采样不得误入二级扇面");
        wheel.move(0,-1,65);
        wheel.scroll(-1,66);
        check(wheel.target()==catalog.getLast() && wheel.direction()==0, "滚轮反转保持焦点");
        check(wheel.scrollTravel(66)==-1 && wheel.scrollTravel(75_000_066)<0
                && wheel.scrollTravel(150_000_066)==0, "滚轮切换有连续角度过渡");
        wheel.scroll(1,150_000_067);
        check(wheel.target()==catalog.getFirst(), "滚轮前进还原");
        var other = new GhostAbilityCatalog.Entry(GhostEyeModule.ID, catalog.get(2).ability());
        var mixed = List.of(catalog.get(0), other, catalog.get(1));
        var single = new AbilityWheelCursor(new AbilityWheelSlots(mixed.stream()
                .map(AbilityWheelSlots.Key::of).toList()).resolve(mixed), mixed);
        single.move(0,-1,68);
        check(single.total()==1 && single.sibling(0)==mixed.getLast(), "同模块外圈不得混入其他模块");
        single.move(0,-1.5,opened);
        check(single.target()==mixed.getLast(), "单项外圈居中");
        single.move(0,1,opened+1);
        check(single.target()==null && single.total()==0, "空槽不可释放");
    }

    /** 跨圈交换、清空、缺失与恢复。 */
    private static void verifySlots(List<GhostAbilityCatalog.Entry> entries) {
        var keys = entries.stream().map(AbilityWheelSlots.Key::of).toList();
        var slots = new AbilityWheelSlots(keys);
        check(slots.snapshot().size() == 12 && slots.pages() == 2, "完整目录应保留第二圈");
        var migrated = new AbilityWheelSlots(keys.subList(0, 10));
        migrated.include(entries);
        check(migrated.snapshot().equals(keys), "旧十槽布局追加新技能");
        migrated.assign(11,keys.get(10));
        migrated.assign(1,keys.get(10));
        migrated.clear(10);
        migrated.include(entries);
        check(migrated.get(1).equals(keys.get(10)) && migrated.get(11).equals(keys.get(1))
                && migrated.get(10)==null, "第二圈排序、跨圈交换和移除后刷新");
        migrated.assign(19,keys.get(11));
        check(migrated.resolve(entries).get(19)==entries.get(11), "末圈空位支持放置");
        migrated.clear(3);
        var compact = migrated.resolveForWheel(entries);
        check(compact.size()==12 && compact.get(3)==null && compact.get(10)==entries.get(1)
                && compact.get(11)==entries.get(11), "首圈保留快捷键空位，后续圈跳过所有空位并保持顺序");
        var cursor = new AbilityWheelCursor(compact,entries);
        cursor.move(0,-1,0);
        cursor.scroll(-1,1);
        check(cursor.target()==entries.get(11), "逆向跨圈直接选中末技能");
        migrated.clear(11);
        var locked = migrated.resolveForWheel(entries.subList(0,11));
        check(locked.size()==10 && !new AbilityWheelCursor(locked,entries).spiral(), "后续圈全部为空或未解锁时只显示首圈");
        check(migrated.resolve(entries).get(19)==entries.get(11), "实战跳过空槽不改变配置和重新解锁的位置");
        slots.assign(0, keys.get(1));
        check(slots.snapshot().get(1).equals(keys.get(0)), "已有能力应交换槽位");
        slots.assign(0, keys.get(11));
        check(slots.resolve(entries).get(0).equals(entries.get(11)), "第十二项也可通过编辑装备");
        slots.clear(1);
        check(slots.snapshot().get(1) == null && slots.snapshot().get(2).equals(keys.get(2)), "清空不得移动后续槽位");
        check(slots.resolve(List.of()).stream().allMatch(java.util.Objects::isNull), "丢失能力只能解析为空");
        check(slots.resolve(entries).get(0).equals(entries.get(11)), "重新拥有能力应恢复原位置");
        var restored = new AbilityWheelSlots(slots.snapshot());
        check(restored.snapshot().equals(slots.snapshot()), "保存的空槽应原位恢复");
        var direct = AbilityWheelSlots.Key.restore(GhostEyeModule.ID, GhostEyeModule.ID.withSuffix("/domain_up"));
        check(direct.ability().equals(GhostEyeModule.ID.withSuffix("/stack")), "原叠加槽位迁移");
        var prefix = ResourceLocation.parse("qisplan2:inherited/qisplan2/ghost_eye/qisplan2/ghost_eye");
        var inherited = AbilityWheelSlots.Key.restore(GhostFireModule.ID, prefix.withSuffix("/domain_down"));
        check(inherited.module().equals(GhostFireModule.ID) && inherited.ability().equals(prefix.withSuffix("/unstack")), "融合轮盘保留来源路径");
        var painting = GhostPaintingModule.ID;
        for (var old : List.of("/enter", "/leave")) {
            var mapped = AbilityWheelSlots.Key.restore(painting, painting.withSuffix(old));
            check(mapped.ability().equals(painting.withSuffix("/travel")), "旧进出槽位合并为穿行");
        }
        var fused = ResourceLocation.parse("qisplan2:inherited/qisplan2/ghost_painting/qisplan2/ghost_painting");
        for (var old : List.of("/entrance", "/exit")) {
            var mapped = AbilityWheelSlots.Key.restore(GhostFireModule.ID, fused.withSuffix(old));
            check(mapped.ability().equals(fused.withSuffix("/produce")), "融合后旧制画槽位保留来源");
        }
        var duplicate = new AbilityWheelSlots(List.of(keys.get(0), keys.get(0), keys.get(2)));
        check(duplicate.snapshot().get(1) == null && duplicate.snapshot().get(2).equals(keys.get(2)), "重复项不挤占后续槽位");
        var before = slots.snapshot();
        slots.assign(-1, keys.get(0)); slots.clear(20);
        check(before.equals(slots.snapshot()), "无效槽位不能修改配置");
    }

    /** 快捷键只复用模块元数据，不能改变能力目录或产生另一份技能实现。 */
    private static void verifyDomainShortcuts() {
        var painting = new GhostPaintingModule(server -> List.of());
        var eye = new GhostEyeModule();
        for (var module : List.of(eye, new GhostMistModule(), new GhostFireModule(), painting, new GhostUmbrellaModule())) {
            var shortcuts = new HashSet<GhostDomainShortcut>();
            for (var ability : module.getAbilities()) {
                check(!ability.getId().getPath().contains("/config/"), "不应保留旧的升降层技能");
                if (ability.domainShortcut() == null) continue;
                check(shortcuts.add(ability.domainShortcut()), "同一鬼域不可重复提供同一快捷操作");
                check(ability.isPublicSkill(), "通用技能应可加入轮盘");
            }
            var expected = module == eye ? java.util.EnumSet.allOf(GhostDomainShortcut.class)
                    : module instanceof GhostUmbrellaModule ? java.util.EnumSet.of(GhostDomainShortcut.TOGGLE)
                    : java.util.EnumSet.of(GhostDomainShortcut.TOGGLE, GhostDomainShortcut.TELEPORT);
            check(shortcuts.equals(expected), module.getId() + " 实际通用操作 " + shortcuts);
        }
        check(painting.getAbilities(GhostPaintingModule.ticket("city")).stream().noneMatch(a -> a.domainShortcut() != null),
                "非源头鬼画没有鬼域通用技能");

        if (GhostModuleRegistry.get(painting.getId()) == null) GhostModuleRegistry.register(painting);
        var domain = new GhostDomainAccess() {
            boolean open;
            int teleports;
            public boolean exists() { return open; }
            public boolean teleportToAim() { teleports++; return true; }
        };
        var host = new Host() {
            double progress = 4.99;
            public List<GhostModuleData.Entry> getModules() { return List.of(new GhostModuleData.Entry(painting.getId(), 50, progress)); }
            public GhostWorldAccess moduleWorld(ResourceLocation id) {
                return (GhostWorldAccess) Proxy.newProxyInstance(GhostWorldAccess.class.getClassLoader(),
                        new Class<?>[]{GhostWorldAccess.class}, (proxy, method, args) -> switch (method.getName()) {
                            case "canToggleDomain" -> true;
                            case "toggleDomain" -> { domain.open = !domain.open; yield true; }
                            case "domain" -> domain;
                            default -> throw new AssertionError(method.getName());
                        });
            }
        };
        var panel = GhostModuleComposition.panel(host, painting);
        var teleport = painting.getId().withSuffix("/teleport");
        check(panel.buttons().contains(teleport) && panel.common().keySet().equals(java.util.Set.of("toggle")),
                "鬼画配置提供化虹与开关，没有升降层按钮");
        var call = new GhostAbilityContext(host, painting.getId(), teleport, GhostAbilityContext.Source.POSSESSION, null);
        check(!GhostAbilityExecutor.tryExecuteWithResult(call) && domain.teleports == 0, "鬼域未开不能化虹");
        var toggle = new GhostAbilityContext(host, painting.getId(), panel.common().get("toggle"),
                GhostAbilityContext.Source.POSSESSION, null);
        check(GhostAbilityCatalog.all(host).isEmpty() && !GhostAbilityExecutor.tryExecuteWithResult(toggle)
                && !domain.open, "鬼画低于 5% 时轮盘和直接调用均锁定");
        host.progress = 5;
        check(!GhostAbilityCatalog.all(host).isEmpty(), "达到 5% 时轮盘显示能力");
        check(GhostAbilityExecutor.tryExecuteWithResult(toggle) && domain.open, "通用技能应能开启关闭中的鬼画");
        check(GhostAbilityExecutor.tryExecuteWithResult(call) && domain.teleports == 1, "鬼画通过通用技能化虹一次");
        check(GhostAbilityExecutor.tryExecuteWithResult(toggle) && !domain.open, "通用技能应能关闭展开中的鬼画");
    }

    private static void verifyUnlocks() {
        var zero = new GhostRevival(0, 100);
        var dormant = new GhostRevival(-0.001, 100);
        for (GhostModule module : List.of(new GhostShroudModule(), new WhiteGhostCandleModule(),
                new RedGhostCandleModule(), new GhostStoneBricksModule(), new GhostBookModule(),
                new CoffinNailModule(), new GhostPorcelainModule())) {
            check(module.unlockPercent() == 0 && module.actualStrength(30, zero) == 1,
                    "零复苏应可分配目标 " + module.getId());
            check(module.actualStrength(.5, zero) == .5 && module.actualStrength(30, dormant) == 0,
                    "起步强度不得突破本质强度或休眠限制 " + module.getId());
        }
        var mist = new GhostMistModule();
        check(mist.unlockedDomainLayers(new GhostRevival(9.99, 200)) == 0
                && mist.unlockedDomainLayers(new GhostRevival(10, 200)) == 1, "按复苏上限的 5% 解锁");
        check(!new GhostRevival(Math.nextDown(5.0), 100).atPercent(5)
                && !new GhostRevival(-1e-14, 100).atPercent(0), "未达到门槛时必须保持锁定");
    }

    /** 检查正式模块能力 ID 唯一、主动声明有效，中英文语言资源完整。 */
    private static void verifyDefinitions() {
        try (var zhStream = AbilityWheelTest.class.getResourceAsStream("/assets/qisplan2/lang/zh_cn.json");
             var enStream = AbilityWheelTest.class.getResourceAsStream("/assets/qisplan2/lang/en_us.json")) {
            check(zhStream != null && enStream != null, "语言资源必须被打包");
            var zh = JsonParser.parseReader(new InputStreamReader(zhStream, StandardCharsets.UTF_8)).getAsJsonObject();
            var en = JsonParser.parseReader(new InputStreamReader(enStream, StandardCharsets.UTF_8)).getAsJsonObject();
            for (GhostModule module : List.of(new GhostEyeModule(), new GhostMistModule(), new OpeningGhostModule(),
                    new ClosingGhostModule(), new KnockingGhostModule(), new NightWandererModule(), new GhostDivinationSlipModule(),
                    new UntouchableGhostModule(), new GhostGrassModule(), new GhostCarpetModule(), new GhostShroudModule(), new GhostStoneBricksModule(), new GhostTombstoneModule(), new GhostPianoModule(), new InvisibleGhostModule(), new RedGhostCandleModule(), new WhiteGhostCandleModule(), new CallingGhostModule())) {
                var ids = new HashSet<ResourceLocation>();
                for (var ability : module.getAbilities()) {
                    check(ids.add(ability.getId()), "模块内部能力 ID 重复: " + ability.getId());
                    check(zh.has(ability.translationKey()) && en.has(ability.translationKey()), "缺少技能译名: " + ability.getId());
                    check(ability.iconTexture() != null, "能力缺少图标: " + ability.getId());
                    if (ability.iconTexture().getNamespace().equals("qisplan2"))
                        check(AbilityWheelTest.class.getResource("/assets/qisplan2/" + ability.iconTexture().getPath()) != null,
                                "能力图标不存在: " + ability.iconTexture());
                }
            }
        } catch (IOException error) { throw new AssertionError("无法读取语言文件", error); }
    }

}
