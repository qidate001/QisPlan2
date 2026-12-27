package com.qidate.qisplan2.ghost.module.composition;
import com.qidate.qisplan2.ghost.module.GhostRevival;
import com.qidate.qisplan2.ghost.module.GhostHostProperties;

import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.GhostModuleCustomDataModifier;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import net.minecraft.resources.ResourceLocation;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainGrowth;

/** 组成鬼域的数值出口：层数只描述空间，等级由各自的有效展开强度派生。 */
public final class GhostComponentDomains {
    private GhostComponentDomains() {}
    /** 临时声明视图定位到唯一持久化主实例。 */
    public static GhostModuleData.Entry root(GhostModuleHost host,ResourceLocation id){
        return host instanceof GhostCompositionView view?GhostModuleComponents.root(view.parent(),view.rootId()):GhostModuleComponents.root(host,id);
    }
    /** 没有自身鬼域的主模块，其通用界面代理当前主导鬼域。 */
    public static ResourceLocation definitionId(GhostModuleHost host,ResourceLocation id){
        var type=GhostModuleRegistry.get(id);
        return type!=null&&GhostModuleComposition.declaredDomain(root(host,id),id).isPresent()?id:GhostModuleComposition.dominantDomain(host,id).orElse(id);
    }
    private static GhostDomainDefinition definition(ResourceLocation id){
        var type=GhostModuleRegistry.get(id);return type==null?null:type.domainDefinition().orElse(null);
    }
    /** 不含组成存档的普通实例直接使用原快照，避免额外业务复制。 */
    private static GhostModuleData.Entry entry(GhostModuleData.Entry root,ResourceLocation id){
        if(root==null)return null;
        return root.id().equals(id)&&GhostModuleComponents.read(root).isEmpty()?root:GhostModuleComponents.project(root,id);
    }
    public static double essence(GhostModuleData.Entry root, ResourceLocation id) {
        var component = entry(root, id);
        return component == null ? 0 : component.intensity();
    }

    /** 先按组成的复苏曲线换算一次，再按空间层数放大。 */
    public static double strength(GhostModuleData.Entry root, ResourceLocation id) {
        var type = GhostModuleRegistry.get(id);
        if (root == null || type == null) return 0;
        var progress = GhostRevival.of(root);
        if (GhostModuleRegistry.parts(id).awake(progress) == 0) return 0;
        return GhostHostProperties.unitStrength(type, essence(root,id), progress);
    }

    public static double base(GhostModuleHost host, GhostModuleData.Entry root, ResourceLocation id) {
        if (root == null || root.dormant()) return 0;
        if (host == null) return strength(root,id);
        double actual = host.allowsAbilityRevivalStimulation() ? strength(root,id) : essence(root,id);
        return actual * host.abilityStrengthFraction(root.id());
    }
    /** 旧存档里非分层鬼域的 domainLayer 曾代表等级，不能据此放大强度。 */
    public static int unlockedLayers(GhostModuleData.Entry root, ResourceLocation id) {
        var type = GhostModuleRegistry.get(id);
        if (type == null || root == null || root.dormant()) return 0;
        return Math.clamp(type.unlockedDomainLayers(GhostRevival.of(root)), 0, GhostDomainGrowth.MAX_STACKS);
    }
    public static int layers(GhostModuleData.Entry root, ResourceLocation id) {
        var definition = definition(id);
        if (definition == null || !definition.layered() || root == null) return 1;
        if (!root.id().equals(id) && !id.toString().equals(root.customString("domainGeometry"))) return 1;
        return Math.clamp(root.customInt("domainLayer"), 1, Math.max(1, unlockedLayers(root, id)));
    }

    public static double domainStrength(GhostModuleData.Entry root, ResourceLocation id) {
        return domainStrength(null, root, id);
    }

    public static double domainStrength(GhostModuleHost host, GhostModuleData.Entry root, ResourceLocation id) {
        return GhostDomainGrowth.stackedStrength(base(host, root, id), layers(root, id));
    }

    public static int grade(GhostModuleData.Entry root, ResourceLocation id) {
        return GhostDomainGrowth.gradeFor(domainStrength(root, id));
    }

    public static int grade(GhostModuleHost host,ResourceLocation id){return GhostDomainGrowth.gradeFor(domainStrength(host,id));}
    public static double domainStrength(GhostModuleHost host,ResourceLocation id) {
        var root = root(host,id);
        var key = definitionId(host,id);
        return GhostDomainGrowth.stackedStrength(base(host,root,key), layers(root,key));
    }

    /** 共享空间的三个展示值来自同一份主实例快照，避免混用融合总强度与组成强度。 */
    public record Stats(double strength, int layers) {
        public int grade() { return GhostDomainGrowth.gradeFor(strength); }
    }

    public static java.util.Optional<Stats> stats(GhostModuleData.Entry root) {
        return stats(null, root);
    }

    public static java.util.Optional<Stats> stats(GhostModuleHost host, GhostModuleData.Entry root) {
        return GhostModuleComposition.dominantDomain(host, root, root.id()).map(key -> {
            int count = layers(root, key);
            return new Stats(GhostDomainGrowth.stackedStrength(base(host, root, key), count), count);
        });
    }

    /** 分层声明按最大可叠加层数参与主导比较，其余声明按当前等级。 */
    public static int priority(GhostModuleData.Entry root, ResourceLocation id) {
        return priority(null, root, id);
    }

    public static int priority(GhostModuleHost host, GhostModuleData.Entry root, ResourceLocation id) {
        var definition = definition(id);
        return definition != null && definition.layered() ? GhostDomainGrowth.MAX_STACKS
                : GhostDomainGrowth.gradeFor(domainStrength(host, root, id));
    }

    public static int coverage(GhostModuleHost host,ResourceLocation id) {
        return Math.min(GhostDomainGrowth.MAX_STACKS, priority(host,root(host,id),definitionId(host,id)));
    }

    /** 只允许分层声明改变当前展开数。共享空间在主实例保存一份叠加状态。 */
    public static boolean setLayers(GhostModuleHost host, ResourceLocation id, int count) {
        if (count < 1 || count > GhostDomainGrowth.MAX_STACKS) return false;
        var physical = GhostCompositionView.physical(host);
        var root = root(host,id);
        if (root == null || !(physical instanceof GhostModuleCustomDataModifier modifier)) return false;
        var dominant = GhostModuleComposition.dominantDomain(physical, root.id()).orElse(null);
        if (dominant == null || !definition(dominant).layered() || count > unlockedLayers(root, dominant)) return false;
        var data = root.customData();
        data.putInt("domainLayer", count);
        data.putString("domainGeometry", dominant.toString());
        data.remove("domainStrength");
        return modifier.setModuleCustomData(root.id(), data);
    }
}
