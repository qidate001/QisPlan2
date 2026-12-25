package com.qidate.qisplan2.ghost.module.host;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.module.composition.GhostComponentDomains;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;

import com.qidate.qisplan2.ghost.module.environment.GhostDomainAccess;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModuleCustomDataModifier;
import com.qidate.qisplan2.ghost.domain.GhostDomain;
import com.qidate.qisplan2.ghost.domain.GhostDomainEntityTracker;
import com.qidate.qisplan2.ghost.domain.GhostDomainManager;
import com.qidate.qisplan2.ghost.domain.GhostDomainLayerHandler;
import com.qidate.qisplan2.ghost.domain.GhostDomainTeleportHandler;
import com.qidate.qisplan2.ghost.layer.GhostLayerHandler;
import com.qidate.qisplan2.ghost.reboot.GhostRebootManager;
import com.qidate.qisplan2.ghost.reboot.GhostRebootSources;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** 鬼域世界接口适配；不注册技能，也不按技能 ID 分支执行。 */
public final class GhostDomainAdapters {
    /** 工具类无需实例化。 */
    private GhostDomainAdapters() {}
    /** 将物理作用来源和模块范围封闭在接口内部。 */
    public static GhostDomainAccess bind(GhostModuleHost host, ResourceLocation moduleId) {
        if(host instanceof GhostCompositionView child)return bind(child.parent(),child.rootId(),host,moduleId);
        return bind(host,moduleId,host,moduleId);
    }
    /** 开关和状态仍指向主实例；目标范围保留调用能力所属的组成声明。 */
    private static GhostDomainAccess bind(GhostModuleHost host,ResourceLocation moduleId,GhostModuleHost component,ResourceLocation componentId){
        var source = GhostEnvironmentAdapters.bearer(host);
        var level = ModuleGhostDomains.level(host);
        if (level == null) return GhostDomainAccess.NONE;
        return new GhostDomainAccess() {
            /** 仅变更当前模块的开关，实际生命周期仍由统一管理器负责。 */
            public boolean setOpen(boolean open) {
                if(!host.hasModule(moduleId))return false;
                if(!(host instanceof GhostModuleCustomDataModifier modifier))return false;
                var data=modifier.getModuleCustomData(moduleId);
                boolean requested=data.contains("domainOpen")?data.getBoolean("domainOpen"):ModuleGhostDomains.enabled(host,moduleId);
                if(open && GhostModuleComposition.domain(host,moduleId).isEmpty())return false;
                if(requested==open){ModuleGhostDomains.sync(host,moduleId);return exists()==open;}
                return ModuleGhostDomains.toggle(host,moduleId);
            }
            /** 自动化与其他调用共用绝对分层出口，不允许作用于其他鬼域的目标。 */
            public boolean setTargetLayer(LivingEntity target,int value,double intensity) {
                if(current()==null || !current().getBehavior().supportsLayering() || value<1 || value>layer() || !contains(target))return false;
                if(!GhostTransformations.allowsMovement(intensity, GhostTransformations.movementOwner(host), target))return false;
                if(GhostLayerHandler.getLayer(target)!=value)GhostLayerHandler.setLayer(target,value);
                return true;
            }
            /** 有效覆盖集合考虑其他鬼域的竞争关系。 */
            public boolean contains(LivingEntity target) {
                var domain = current();
                return domain != null && target != null && target.level() == level
                        && GhostModuleComposition.domainAffectsLayer(component,componentId,GhostLayerHandler.getLayer(target))
                        && GhostDomainEntityTracker.get(level).getEffectiveEntities(domain).contains(target);
            }
            /** 返回实际鬼域强度。 */
            public double intensity() { return GhostComponentDomains.domainStrength(component,componentId); }
            public double activeStrength() {
                var domain=current();
                return domain==null ? 0 : domain.getStrength();
            }
            /** 每次重新取得运行时鬼域，避免保留已经移除的对象。 */
            private GhostDomain current() { return ModuleGhostDomains.current(host,moduleId); }
            /** 仅查询当前模块的鬼域。 */
            public boolean exists() { return current() != null; }
            public int layer() {
                var root = GhostComponentDomains.root(host, moduleId);
                return GhostModuleComposition.dominantDomain(host,moduleId)
                        .map(key -> GhostComponentDomains.layers(root, key)).orElse(0);
            }
            /** 写入鬼域层数；接口不规定某个技能的增减步长。 */
            public boolean setLayer(int value) {
                if (GhostModuleComposition.domain(host,moduleId).isEmpty()
                        || ModuleGhostDomains.viableLayer(host,moduleId,value,!exists()) == 0
                        || !GhostComponentDomains.setLayers(host,moduleId,value)) return false;
                ModuleGhostDomains.sync(host,moduleId);
                var domain=current();
                if(source!=null&&domain!=null&&domain.getBehavior().supportsLayering())
                    GhostLayerHandler.setLayer(source,Math.min(value,domain.maxOccupiedLayer()));
                return true;
            }
            /** 读取作用来源当前层数。 */
            public int occupiedLayer() { return source == null ? 0 : GhostLayerHandler.getLayer(source); }
            /** 设置来源所在层数。 */
            public boolean setOccupiedLayer(int value) {
                if (source == null || !exists() || !current().getBehavior().supportsLayering() || value < 1 || value > layer() || value == occupiedLayer()) return false;
                GhostLayerHandler.setLayer(source, value); return true;
            }
            /** 视线移动由具备输入的世界对象实现。 */
            public boolean teleportToAim() { return source instanceof ServerPlayer player && GhostDomainTeleportHandler.teleport(player, current()); }
            /** 调整当前鬼域实际覆盖的指向目标。 */
            public boolean shiftTargetLayer(int delta) { return current()!=null && current().getBehavior().supportsLayering() && source instanceof ServerPlayer player && GhostDomainLayerHandler.changeLayer(player, delta, current()); }
            /** 重启操作仍由统一重启系统实施，等级门槛由模块能力定义。 */
            public boolean toggleReboot() {
                if (!(source instanceof ServerPlayer player) || !exists()) return false;
                GhostRebootManager.toggleContinuousReboot(player, GhostRebootSources.ghost(source.getUUID(), moduleId));
                return true;
            }
        };
    }
}
