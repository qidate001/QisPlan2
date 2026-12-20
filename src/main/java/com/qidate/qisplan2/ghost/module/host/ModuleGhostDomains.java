package com.qidate.qisplan2.ghost.module.host;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.module.composition.GhostComponentDomains;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;

import com.qidate.qisplan2.ghost.module.domain.GhostDomainSettings;
import com.qidate.qisplan2.ghost.domain.*;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.ghost.module.host.block.PositionedGhostBlockHost;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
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
        if(reference!=null && reference.get()==domain)entries.remove(id);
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

    /** 有效展开必须满足承载、压制、沉睡和物理暴露条件。死机只关闭规则，不关闭已启动能力。 */
    public static boolean enabled(GhostModuleHost host, ResourceLocation id) {
        if(host instanceof GhostCompositionView child)return enabled(child.parent(),child.rootId());
        var module = GhostModuleRegistry.get(id);
        var definition=GhostModuleComposition.domain(host,id);
        if (definition.isEmpty() || !host.carriesModule(id)) return false;
        var entry = host.getModules().stream().filter(e -> e.id().equals(id)).findFirst().orElse(null);
        if (entry == null || (entry.sleeping() && !host.controlsIntrinsicModules())
                || !host.suppression(id).canUseAbility(host.controlsIntrinsicModules())
                || !host.moduleEnvironment(id).exposed()) return false;
        var data = entry.customDataKeys("domainOpen");
        return data.contains("domainOpen") ? data.getBoolean("domainOpen")
                : definition.orElseThrow().automatic() && host.allowsAutomaticAbilities() && !entry.deadlocked();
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
            var module = GhostModuleRegistry.get(entry.id());
            if (GhostModuleComposition.domain(host,entry.id()).isPresent()) sync(host, entry.id());
        }
    }

    /** 创建或收回模块身体；已存在时不重复创建，也不覆盖其运行时层数。 */
    public static void sync(GhostModuleHost host, ResourceLocation id) {
        var level = level(host);
        if (level == null || !(host instanceof GhostModuleCustomDataModifier modifier)) return;
        var existing = current(host,id);
        if (!enabled(host,id)) { closeRuntime(host,id); return; }
        var resolved=GhostModuleComposition.domain(host,id).orElseThrow();
        if(existing!=null&&existing.getBehavior() instanceof ModuleGhostDomainBehavior behavior&&!behavior.sameGeometry(resolved)){
            closeRuntime(host,id);existing=null;
        }
        var entry = GhostComponentDomains.root(host, id);
        var key = GhostModuleComposition.dominantDomain(host,id).orElse(id);
        double strength = GhostComponentDomains.domainStrength(entry, key);
        int stacks = GhostComponentDomains.layers(entry, key);
        if (existing != null) {
            boolean changed = existing.getStrength() != strength;
            if (changed) existing.setStrength(strength);
            var manager = GhostDomainManager.get(level);
            if (existing.getLayer() != stacks) manager.updateLayer(existing.getId(), stacks);
            else if (changed) manager.syncUpdate(existing);
            return;
        }
        var definition = resolved;
        var data = state(host,id,definition);
        modifier.setModuleCustomData(id,data);
        var position = host.moduleWorld(id).position();
        var radius = finite(data.getDouble("domainRadius"),definition.radius());
        var domain = new GhostDomain(UUID.randomUUID(), sourceId(host), id,
                strength, stacks,
                radius, level.dimension(),position.x,position.y,position.z, definition.shape().apply(radius),
                GhostDomainUpdateMode.DISTANCE, 0, new ModuleGhostDomainBehavior(host,id,definition));
        INDEX.computeIfAbsent(key(host),ignored -> new HashMap<>()).put(id,new WeakReference<>(domain));
        GhostDomainManager.get(level).add(domain);
    }

    /** 过滤存档中的非有限值，避免污染空间索引。 */
    private static double finite(double value,double fallback) { return Double.isFinite(value) && value >= 0 ? value : fallback; }

    /** 开关只修改当前模块的 customData，不依赖驭鬼专用状态。 */
    public static boolean toggle(GhostModuleHost host, ResourceLocation id) {
        if(host instanceof GhostCompositionView child)return toggle(child.parent(),child.rootId());
        if (!(host instanceof GhostModuleCustomDataModifier modifier) || level(host) == null) return false;
        var module = GhostModuleRegistry.get(id);
        if (GhostModuleComposition.domain(host,id).isEmpty() || !host.hasModule(id)) return false;
        var data = state(host,id,GhostModuleComposition.domain(host,id).orElseThrow());
        boolean open=data.contains("domainOpen")?data.getBoolean("domainOpen"):enabled(host,id);
        if (open) data.putInt("domainLayer", 1);
        data.putBoolean("domainOpen", !open);
        modifier.setModuleCustomData(id,data);
        sync(host,id);
        return true;
    }

    /** 清理运行时资源，不删除保存的开关、层数和范围。 */
    public static void closeRuntime(GhostModuleHost host, ResourceLocation id) {
        var domain = current(host,id);
        if (domain != null) GhostDomainManager.get(level(host)).remove(domain.getId());
    }

}
