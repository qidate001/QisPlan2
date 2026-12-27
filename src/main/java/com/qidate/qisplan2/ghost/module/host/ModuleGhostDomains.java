package com.qidate.qisplan2.ghost.module.host;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.module.composition.GhostComponentDomains;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;

import com.qidate.qisplan2.ghost.module.domain.GhostDomainSettings;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainGrowth;
import com.qidate.qisplan2.ghost.module.ability.GhostDomainShortcut;
import com.qidate.qisplan2.ghost.isolation.GhostIsolationSystem;
import net.minecraft.core.BlockPos;
import com.qidate.qisplan2.ghost.domain.*;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.ghost.module.host.block.PositionedGhostBlockHost;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.qidate.qisplan2.ghost.possession.manager.BalanceRecovery.Event;
import java.util.UUID;
import java.util.Map;
import java.util.HashMap;
import java.util.WeakHashMap;
import java.lang.ref.WeakReference;

/** 鬼域的统一宿主适配器。模块只声明能力，实体、物品和方块的位置差异封闭在这里。 */
public final class ModuleGhostDomains {
    // 弱键和弱值都不延长宿主或世界生命周期；实际鬼域仍由世界管理器持有。
    private static final Map<Object, Map<ResourceLocation, WeakReference<GhostDomain>>> INDEX = new WeakHashMap<>();
    // 没有实体 UUID 的静态宿主也必须共用来源身份，不能为每个模块各造一个来源。
    private static final Map<Object,UUID> STATIC_SOURCES=new WeakHashMap<>();
    private ModuleGhostDomains() {}

    /** 物理来源已有 UUID 时直接复用；静态来源按实际宿主分配生命周期内稳定的身份。 */
    private static UUID sourceId(GhostModuleHost host) {
        var bearer=GhostEnvironmentAdapters.bearer(host);
        return bearer==null?STATIC_SOURCES.computeIfAbsent(key(host),ignored->UUID.randomUUID()):bearer.getUUID();
    }

    /** 临时玩家适配器共享实际玩家身份，物品则按物品栈身份独立。 */
    private static Object key(GhostModuleHost host) {
        if(host instanceof GhostItemModuleHost item)return item.stack();
        var bearer = GhostEnvironmentAdapters.bearer(host);
        return bearer == null ? host : bearer;
    }

    /** 精确释放被删除的域，旧维度的清理不能撤销新维度已经重建的域。 */
    public static void forget(GhostModuleHost host,ResourceLocation id,GhostDomain domain) {
        var entries=INDEX.get(key(host));
        if(entries==null)return;
        var reference=entries.get(id);
        if(reference!=null && reference.get()==domain) {
            entries.remove(id);
            GhostBalanceUse.signal(host,id,Event.END);
        }
        if(entries.isEmpty())INDEX.remove(key(host));
    }

    /** 解析真实服务端世界；没有世界的纯数据宿主不能展开鬼域。 */
    public static ServerLevel level(GhostModuleHost host) {
        host=GhostCompositionView.physical(host);
        if(host instanceof PositionedGhostBlockHost block && block.level() instanceof ServerLevel server)return server;
        if(host instanceof GhostItemModuleHost item && item.anchor()!=null && item.anchor().level() instanceof ServerLevel server)return server;
        var bearer = GhostEnvironmentAdapters.bearer(host);
        if (bearer != null && bearer.level() instanceof ServerLevel server) return server;
        return host instanceof BlockEntity block && block.getLevel() instanceof ServerLevel server ? server : null;
    }

    /** 根据物品栈身份区分同一个携带者手中的多个同种鬼域。 */
    public static boolean same(GhostModuleHost a, GhostModuleHost b) {
        a=GhostCompositionView.physical(a);b=GhostCompositionView.physical(b);
        if (a instanceof GhostItemModuleHost x && b instanceof GhostItemModuleHost y) return x.stack() == y.stack() && x.anchor() == y.anchor();
        return a.equals(b);
    }

    /** 查询模块自己的运行时鬼域，不会借用携带者或另一物品上的同名模块。 */
    public static GhostDomain current(GhostModuleHost host, ResourceLocation id) {
        if(host instanceof GhostCompositionView child)return current(child.parent(),child.rootId());
        var level = level(host);
        if (level == null) return null;
        var entries=INDEX.get(key(host));
        var reference=entries==null ? null : entries.get(id);
        var domain=reference==null ? null : reference.get();
        return domain!=null && domain.getDimension().equals(level.dimension())
                && domain.getBehavior() instanceof ModuleGhostDomainBehavior behavior && behavior.belongsTo(host) ? domain : null;
    }

    /** 已展开的共享鬼域也使用主导组成的开域声明。压制不因此放开普通技能。 */
    static boolean permitsDomain(GhostModuleHost host, ResourceLocation id) {
        var state = host.suppression(id);
        boolean controlled = host.controlsIntrinsicModules();
        if (state.canUseAbility(controlled)) return true;
        var key = GhostModuleComposition.dominantDomain(host, id).orElse(null);
        if (key == null) return false;
        var estimate = GhostModuleRegistry.get(key).domainEstimate(GhostDomainShortcut.TOGGLE);
        return estimate != null && state.canUseAbility(controlled, estimate.forComponent(host, id, key));
    }

    /** 一次查询覆盖源头的最强有效鬼域。仅开域时可上探层数，撤层不允许落入必破档。 */
    static int viableLayer(GhostModuleHost host, ResourceLocation id, int requested, boolean opening) {
        if (requested < 1 || requested > GhostDomainGrowth.MAX_STACKS) return 0;
        var key = GhostModuleComposition.dominantDomain(host, id).orElse(null);
        var root = GhostComponentDomains.root(host, id);
        if (key == null || requested > GhostComponentDomains.unlockedLayers(root, key) || host.abilityStrengthFraction(root.id()) <= 0) return 0;
        var world = level(host);
        if (world == null) return 0;
        var conflict = GhostDomainManager.get(world).conflict();
        if (conflict.nodes().isEmpty()) return requested;
        var point = host.moduleWorld(id).position();
        var region = GhostIsolationSystem.getRegionId(world, BlockPos.containing(point));
        double opposing = conflict.coveringStrength(sourceId(host), region, point);
        if (opposing == 0) return requested;
        var owner = GhostModuleRegistry.get(key);
        var base = GhostComponentDomains.base(host, root, key);
        var estimate = owner.domainEstimate(GhostDomainShortcut.TOGGLE);
        double ceiling = opening && estimate != null && GhostModuleComposition.domain(host,id).orElseThrow().layered()
                ? estimate.forComponent(host, id, key) : 0;
        int viable = GhostDomainGrowth.firstViableLayer(base, requested, opposing, ceiling);
        return viable <= GhostComponentDomains.unlockedLayers(root, key) ? viable : 0;
    }

    /** 破域时撤销手动开关和叠加。自动鬼域没有手动开关，待压制解除再按自身规则展开。 */
    static void resetCrushed(GhostModuleHost host, ResourceLocation id) {
        if (!(host instanceof GhostModuleCustomDataModifier modifier) || !host.hasModule(id)) return;
        var root = GhostComponentDomains.root(host,id);
        if (root == null) return;
        var current = root.customDataKeys("domainOpen", "domainLayer");
        if (!current.getBoolean("domainOpen") && current.getInt("domainLayer") <= 1) return;
        var data = modifier.getModuleCustomData(id);
        if (data.contains("domainOpen")) data.putBoolean("domainOpen", false);
        data.putInt("domainLayer", 1);
        modifier.setModuleCustomData(id, data);
    }

    /** 有效展开必须满足承载、压制、沉睡和物理暴露条件。死机只关闭规则，不关闭已启动能力。 */
    public static boolean enabled(GhostModuleHost host, ResourceLocation id) {
        if(host instanceof GhostCompositionView child)return enabled(child.parent(),child.rootId());
        var definition=GhostModuleComposition.domain(host,id);
        if (definition.isEmpty() || !host.carriesModule(id)) return false;
        var entry = host.getModules().stream().filter(e -> e.id().equals(id)).findFirst().orElse(null);
        if (entry == null || entry.dormant() || host.abilityStrengthFraction(entry.id()) <= 0
                || GhostComponentDomains.unlockedLayers(entry, GhostModuleComposition.dominantDomain(host,id).orElseThrow()) == 0
                || (!host.controlsIntrinsicModules() && (entry.sleeping() || entry.deadlocked()))
                || !permitsDomain(host, id)
                || !host.moduleEnvironment(id).exposed()) return false;
        var data = entry.customDataKeys("domainOpen");
        return data.getBoolean("domainOpen");
    }

    /** 读取并补齐通用持久状态；沿用旧 customData 键，保留已有鬼域范围和成长数据。 */
    private static CompoundTag state(GhostModuleHost host, ResourceLocation id, GhostDomainDefinition definition) {
        var data = ((GhostModuleCustomDataModifier)host).getModuleCustomData(id);
        var entry = host.getModules().stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
        data.remove("domainStrength");
        var key = GhostModuleComposition.dominantDomain(host,id).orElse(id);
        var dominant = key.toString();
        String previous=data.getString("domainGeometry");
        if(!previous.equals(dominant) && (!previous.isEmpty() || !dominant.equals(id.toString()))) {
            data.putDouble("domainRadius",definition.radius());
        }
        data.putString("domainGeometry",dominant);
        if (!data.contains("domainRadius")) data.putDouble("domainRadius", definition.radius());
        if (!data.contains(GhostDomainSettings.KEY)) data = definition.defaultSettings().write(data);
        data.putInt("domainLayer", GhostComponentDomains.layers(entry, key));
        return data;
    }

    /** 在模块 tick 维护所有已声明鬼域；不维护按厉鬼名字分支的生命周期表。 */
    public static void sync(GhostModuleHost host) {
        for (var entry : host.getModules()) {
            if (GhostModuleComposition.domain(host,entry.id()).isPresent()) sync(host, entry.id());
        }
    }

    /** 创建或收回模块身体；已存在时不重复创建，也不覆盖其运行时层数。 */
    public static void sync(GhostModuleHost host, ResourceLocation id) {
        sync(host, id, false);
    }

    private static void sync(GhostModuleHost host, ResourceLocation id, boolean preflighted) {
        var level = level(host);
        if (level == null || !(host instanceof GhostModuleCustomDataModifier modifier)) return;
        var existing = current(host,id);
        // 登录时没有技能上下文。只有已请求展开且运行时缺失的鬼域需要按普通档重建。
        if (!preflighted && existing == null && host.controlsIntrinsicModules()) {
            var root = GhostComponentDomains.root(host,id);
            if (root != null && root.hasCustomKey("domainOpen") && root.customDataKeys("domainOpen").getBoolean("domainOpen")) {
                GhostBalanceUse.preview(host,id,() -> { syncRuntime(host,id,level,modifier,null,false); return null; });
                return;
            }
        }
        syncRuntime(host,id,level,modifier,existing,preflighted);
    }

    private static void syncRuntime(GhostModuleHost host, ResourceLocation id, ServerLevel level,
                                    GhostModuleCustomDataModifier modifier, GhostDomain existing, boolean preflighted) {
        if (!enabled(host,id)) {
            closeRuntime(host,id);
            var root = GhostComponentDomains.root(host,id);
            var owner = GhostModuleComposition.dominantDomain(host,id).orElse(null);
            if (owner != null && root != null && GhostComponentDomains.unlockedLayers(root,owner) == 0)
                resetCrushed(host,id);
            return;
        }
        var resolved=GhostModuleComposition.domain(host,id).orElseThrow();
        if(existing!=null&&existing.getBehavior() instanceof ModuleGhostDomainBehavior behavior&&!behavior.sameGeometry(resolved)){
            closeRuntime(host,id);existing=null;
        }
        var entry = GhostComponentDomains.root(host, id);
        var key = GhostModuleComposition.dominantDomain(host,id).orElse(id);
        double base = GhostComponentDomains.base(host, entry, key);
        int stacks = GhostComponentDomains.layers(entry, key);
        double strength = GhostDomainGrowth.stackedStrength(base, stacks);
        if (existing != null) {
            if (entry.customDataKeys("domainLayer").getInt("domainLayer") > stacks)
                GhostComponentDomains.setLayers(host,id,stacks);
            boolean changed = existing.getStrength() != strength;
            if (changed) existing.setStrength(strength);
            var manager = GhostDomainManager.get(level);
            if (existing.getLayer() != stacks) manager.updateLayer(existing.getId(), stacks);
            else if (changed) manager.syncUpdate(existing);
            return;
        }
        // 自动展开、恢复存档也走预判，避免在强域内每 tick 创建再移除。
        int viable = preflighted ? stacks : viableLayer(host, id, stacks, true);
        if (viable == 0) {
            resetCrushed(host, id);
            return;
        }
        if (viable != stacks) {
            stacks = viable;
            strength = GhostDomainGrowth.stackedStrength(base, stacks);
        }
        var definition = resolved;
        var data = state(host,id,definition);
        data.putInt("domainLayer", stacks);
        modifier.setModuleCustomData(id,data);
        var position = host.moduleWorld(id).position();
        var radius = finite(data.getDouble("domainRadius"),definition.radius());
        var domain = new GhostDomain(UUID.randomUUID(), sourceId(host), id,
                strength, stacks,
                radius, level.dimension(),position.x,position.y,position.z, definition.shape().apply(radius),
                GhostDomainUpdateMode.DISTANCE, 0, new ModuleGhostDomainBehavior(host,id,definition));
        var replaced = INDEX.computeIfAbsent(key(host),ignored -> new HashMap<>()).put(id,new WeakReference<>(domain));
        if (replaced == null) GhostBalanceUse.signal(host,id,Event.BEGIN);
        GhostDomainManager.get(level).add(domain);
    }

    /** 过滤存档中的非有限值，避免污染空间索引。 */
    private static double finite(double value,double fallback) { return Double.isFinite(value) && value >= 0 ? value : fallback; }

    /** 开关只修改当前模块的 customData，不依赖驭鬼专用状态。 */
    public static boolean toggle(GhostModuleHost host, ResourceLocation id) {
        if(host instanceof GhostCompositionView child)return toggle(child.parent(),child.rootId());
        if (!(host instanceof GhostModuleCustomDataModifier modifier) || level(host) == null) return false;
        if (GhostModuleComposition.domain(host,id).isEmpty() || !host.hasModule(id)) return false;
        var data = state(host,id,GhostModuleComposition.domain(host,id).orElseThrow());
        boolean open=data.contains("domainOpen")?data.getBoolean("domainOpen"):enabled(host,id);
        int stacks = open ? 1 : viableLayer(host, id, data.getInt("domainLayer"), true);
        if (stacks == 0) return false;
        data.putInt("domainLayer", stacks);
        data.putBoolean("domainOpen", !open);
        if (!modifier.setModuleCustomData(id,data)) return false;
        sync(host,id,true);
        return open || current(host,id) != null;
    }

    /** 清理运行时资源，不删除保存的开关、层数和范围。 */
    public static void closeRuntime(GhostModuleHost host, ResourceLocation id) {
        var domain = current(host,id);
        if (domain != null) GhostDomainManager.get(level(host)).remove(domain.getId());
    }

}
