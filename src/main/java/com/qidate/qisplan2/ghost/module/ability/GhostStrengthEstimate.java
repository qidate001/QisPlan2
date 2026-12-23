package com.qidate.qisplan2.ghost.module.ability;
import com.qidate.qisplan2.ghost.module.GhostRevival;

import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModuleHosts;
import com.qidate.qisplan2.ghost.module.composition.GhostComponentDomains;
import com.qidate.qisplan2.ghost.module.composition.InheritedGhostAbility;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.function.ToDoubleFunction;

/** 技能声明的纯数值公式。只缓存最后一组输入和结果，不持有宿主、世界或存档。 */
public final class GhostStrengthEstimate {
    public record Inputs(double essence, double actual, double componentEssence, double componentActual, GhostRevival revival) {
        public Inputs(double essence, double actual, double componentEssence) {
            this(essence, actual, componentEssence, componentEssence, new GhostRevival(100, 100));
        }
        public Inputs(double essence, double actual, double componentEssence, GhostRevival revival) {
            this(essence, actual, componentEssence, componentEssence * revival.fraction(), revival);
        }
    }
    private record Cached(Inputs inputs, double strength) {}
    private final ToDoubleFunction<Inputs> formula;
    private volatile Cached last;

    public GhostStrengthEstimate(ToDoubleFunction<Inputs> formula) {
        this.formula = Objects.requireNonNull(formula);
    }

    public double calculate(Inputs inputs) {
        var cached = last;
        if (cached != null && cached.inputs().equals(inputs)) return cached.strength();
        double value = formula.applyAsDouble(inputs);
        if (!Double.isFinite(value) || value <= 0) return 0;
        last = new Cached(inputs, value);
        return value;
    }

    public double forComponent(GhostModuleHost host, ResourceLocation id, ResourceLocation component) {
        var root = GhostComponentDomains.root(host, id);
        if (root == null) return 0;
        return calculate(new Inputs(root.intensity(), GhostModuleHosts.strength(host, id),
                GhostComponentDomains.essence(root, component), GhostComponentDomains.base(host, root, component), GhostRevival.of(root)));
    }

    public static double forAbility(GhostModuleHost host, ResourceLocation id, GhostAbility ability) {
        var estimate = ability.strengthEstimate();
        if (estimate == null) return 0;
        var component = ability instanceof InheritedGhostAbility inherited ? inherited.child().componentId() : id;
        return estimate.forComponent(host, id, component);
    }
}
