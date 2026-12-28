package com.qidate.qisplan2.ghost.module.host.player;

import com.qidate.qisplan2.ghost.curse.CurseManager;
import com.qidate.qisplan2.ghost.domain.*;
import com.qidate.qisplan2.ghost.isolation.GhostIsolationSystem;
import com.qidate.qisplan2.ghost.layer.GhostLayerHandler;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityDefinitions;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityActions;
import com.qidate.qisplan2.ghost.module.ability.GhostStrengthEstimate;
import com.qidate.qisplan2.ghost.module.composition.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainGrowth;
import com.qidate.qisplan2.ghost.module.form.GhostPower;
import com.qidate.qisplan2.ghost.module.host.*;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppression;
import com.qidate.qisplan2.ghost.possession.manager.GhostSuppressionAllocationHandler;
import com.qidate.qisplan2.ghost.possession.suppression.GhostSuppressionSystem;
import com.qidate.qisplan2.ghost.reboot.GhostRebootManager;
import com.qidate.qisplan2.network.GhostDebugNetwork;
import com.qidate.qisplan2.network.GhostDebugNetwork.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import static com.qidate.qisplan2.network.GhostDebugNetwork.Tone.*;

/** 当前玩家的只读运行快照。使用目标索引和运行中的鬼域，不枚举世界或发送业务 NBT。 */
public final class GhostRuntimeReport {
    private final List<Line> lines = new ArrayList<>();
    private final ServerPlayer player;
    private final PlayerGhostModuleHost host;
    private final GhostRuntimeMonitor monitor;
    private final GhostBodyGoals.Snapshot control;
    private final GhostDomainEntityTracker tracker;
    private final GhostDomainManager manager;
    private final Set<UUID> reportedDomains = new HashSet<>();
    private LivingEntity aimed;

    private GhostRuntimeReport(ServerPlayer player, GhostRuntimeMonitor monitor) {
        this.player = player;
        this.monitor = monitor;
        control = GhostBodyGoals.snapshot(player);
        host = new PlayerGhostModuleHost(player);
        tracker = GhostDomainEntityTracker.get(player.serverLevel());
        manager = GhostDomainManager.get(player.serverLevel());
    }

    public static Report capture(ServerPlayer player, GhostRuntimeMonitor monitor, int session) {
        var report = new GhostRuntimeReport(player, monitor);
        report.collect();
        return new Report(session, player.level().dimension().location(), player.level().getGameTime(), List.copyOf(report.lines));
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("hud.qisplan2.debug." + key, args);
    }
    private static Component name(String type, ResourceLocation id) {
        if (id == null) return Component.literal("—");
        return Component.translatableWithFallback(type + "." + id.getNamespace() + "." + id.getPath(), id.getPath());
    }
    private static Component module(ResourceLocation id) { return name("module", id); }
    private static String number(double value) {
        if (!Double.isFinite(value)) return "∞";
        if (value == Math.rint(value) && Math.abs(value) < Long.MAX_VALUE) return Long.toString((long)value);
        if (value != 0 && Math.abs(value) < .001) return String.format(Locale.ROOT, "%.2g", value);
        return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
    private static String mark(boolean value) { return value ? "+" : "−"; }
    private static Component tier(GhostSuppression.Level level) {
        return text("tier." + level.name().toLowerCase(Locale.ROOT));
    }
    private void add(boolean right, Tone tone, String key, Object... args) {
        if (lines.size() == GhostDebugNetwork.LIMIT - 1) lines.add(new Line(right, ALERT, text("limit")));
        else if (lines.size() < GhostDebugNetwork.LIMIT) lines.add(new Line(right, tone, text(key, args)));
    }

    private void collect() {
        var entries = host.getModules();
        var curses = CurseManager.getByTarget(player.getUUID());
        var region = GhostIsolationSystem.getRegionId(player.serverLevel(), player.blockPosition());
        add(false, HEADER, "host", player.getGameProfile().getName(), entries.size(), curses.size());
        add(false, VALUE, "health", number(player.getHealth()), number(player.getMaxHealth()),
                number(GhostHostProperties.maxHealthBonus(host)), number(GhostHostProperties.damageReduction(host) * 100));
        add(false, DETAIL, "body", number(GhostHostProperties.bodyCorrosion(host)), GhostLayerHandler.getLayer(player),
                region == null ? text("none") : region.toString().substring(0,8));
        if (control.controller() == null) add(false, VALUE, "control_free");
        else add(false, control.weight() >= 1 ? ALERT : VALUE, "control_active",
                module(control.controller()), text("motion." + control.motion()),
                number(100 * (1d - control.weight())), number(100d * control.weight()));
        add(false, DETAIL, "tasks", control.tasks().size());
        for (var task : control.tasks()) add(false, VALUE, "task", module(task.module()),
                task.rule() == null ? "—" : task.rule().getPath(), task.index(), task.ticks());
        var history = GhostRebootManager.snapshot(player.getUUID());
        if (history.commits() > 0 || history.active()) {
            add(false, DETAIL, "history", history.commits(), history.active() ? text(history.continuous() ? "continuous" : "running") : text("idle"));
            if (history.active()) add(false, VALUE, "rewind", history.current(), history.target());
        }
        var actions = GhostAbilityActions.activities(player);
        add(false, VALUE, "actions", actions.size(), text(GhostAbilityActions.occupied(player) ? "busy" : "idle"));
        for (var action : actions) add(false, action.interrupted() ? ALERT : DETAIL, "action",
                action.ability(), action.ticks(), mark(action.body()), text(action.interrupted() ? "interrupted" : "running"));

        var domains = tracker.getDomains(player).stream().sorted(Comparator.comparing(GhostDomain::getId)).toList();
        add(true, HEADER, "location", domains.size());
        for (var domain : domains) {
            double weight = manager.influence(domain, player);
            add(true, weight == 0 ? DETAIL : VALUE, "local", module(domain.getType()), shortId(domain),
                    number(domain.getStrength()), number(weight * 100), number(domain.getStrength() * weight));
        }
        if (!entries.isEmpty()) {
            aimed = host.moduleWorld(entries.getFirst().id()).aimedTarget(32);
            if (aimed != null && (!GhostLayerHandler.canSee(player, aimed) || aimed.isInvisibleTo(player))) aimed = null;
            if (aimed != null) add(true, VALUE, "aim", net.minecraft.util.StringUtil.truncateStringIfNecessary(aimed.getName().getString(), 48, true),
                    number(player.distanceTo(aimed)), GhostLayerHandler.getLayer(aimed));
        }
        var recent = monitor.recentBreak(player);
        if (recent != null) add(true, ALERT, "recent_break", module(recent.winner()), recent.winnerId(), number(recent.power()),
                module(recent.loser()), recent.loserId(), number(recent.resistance()));
        var bearing = host.bearing();
        var strengths = GhostSuppressionSystem.strengths(player);
        var plan = GhostSuppressionAllocationHandler.get(player).layout(strengths.keySet());
        var recovery = GhostSuppressionSystem.recovery(player);
        var result = plan.evaluate(strengths, id -> recovery.progress(id,player.level().getGameTime()));
        for (var entry : entries) {
            if (lines.size() >= GhostDebugNetwork.LIMIT) break;
            describe(entry, bearing.accepted().contains(entry.id()), strengths.getOrDefault(entry.id(), 0d), result.remaining(entry.id()));
            domain(entry);
        }
        // 没有自己的鬼域时也可查看所在空间，已在自身段展示过的域不重复列出。
        for (var local : domains) {
            if (lines.size() >= GhostDebugNetwork.LIMIT) break;
            if (!reportedDomains.add(local.getId())) continue;
            var solved = manager.conflict();
            var duels = solved.duels(local.getId()).stream()
                    .filter(duel -> !reportedDomains.contains(duel.opponent())).toList();
            if (duels.isEmpty()) continue;
            add(true, HEADER, "local_domain", module(local.getType()), shortId(local));
            stats(local,solved);
            opponents(local,solved,duels);
        }
        if (!curses.isEmpty()) {
            add(false, HEADER, "curses", curses.size());
            for (var curse : curses) {
                var status = CurseManager.lastStatus(curse.getId());
                add(false, VALUE, "curse", name("curse", curse.getType()),
                        text(status == null ? "pending" : status.name().toLowerCase(Locale.ROOT)),
                        curse.getStrength(), curse.getRemainingTicks() < 0 ? "∞" : curse.getRemainingTicks() + "t");
            }
        }
        for (int i = 0; i < plan.links().size(); i++) {
            var link = plan.links().get(i);
            var share = result.shares().get(i);
            plan.cards().forEach((to, at) -> {
                if (link.includes(to, at)) add(false, DETAIL, "allocation", module(link.source()), module(to), number(share.each()));
            });
        }
        var relations = GhostConflictDiagnostics.snapshot(host, true);
        if (!relations.isEmpty()) add(false, HEADER, "relations", relations.size());
        for (var link : relations) {
            var offer = link.suppression();
            add(false, DETAIL, "link", link.internal() ? text("internal") : text("external"), Component.translatableWithFallback("hud.qisplan2.debug.kind."+link.kind(),link.kind()),
                    module(link.sourceModule()), module(link.targetModule()),
                    offer.kind() == GhostSuppression.Kind.ABSOLUTE ? "∞" : number(offer.strength()),
                    number(link.targetStrength()), tier(link.level()), link.remainingTicks() < 0 ? "" : link.remainingTicks() + "t");
        }
        var matrix = GhostHostProperties.corrosion(host);
        int global = matrix.total(com.qidate.qisplan2.ghost.bearing.SpiritualPart.GLOBAL);
        int common = 0;
        boolean firstPart = true;
        for (var part : host.composition().capacities().keySet()) {
            var slots = bearing.occupants().getOrDefault(part, List.of());
            if (slots.isEmpty() && matrix.total(part) == 0) continue;
            if (firstPart) { add(false, HEADER, "parts"); firstPart = false; }
            if (slots.isEmpty() && matrix.total(part) == global) { common++; continue; }
            var occupants = Component.empty();
            for (var id : slots) occupants.append("  ").append(module(id));
            add(false, DETAIL, "part", name("corrosion", part.id()), matrix.total(part), occupants);
        }
        if (common > 0) add(false, DETAIL, "common", common, global);
    }

    /** 只读实际调度快照。不能为了刷新面板再次探测任务、触发规则或执行压制保护。 */
    private void rules(GhostModuleData.Entry root, ResourceLocation id, boolean carried, GhostRevival progress,
                       boolean window, GhostRuntimeMonitor.Sample sample) {
        var definitions = GhostEventSubscriptions.registered(id);
        if (definitions.isEmpty()) return;
        long unlocked = progress.allows(host,id) ? definitions.stream().filter(rule -> rule.unlocked(progress)).count() : 0;
        boolean running = control.tasks().stream().anyMatch(task -> id.equals(task.module()));
        String state;
        if (!carried) state = "inactive";
        else if (root.dormant()) state = "dormant";
        else if (root.deadlocked()) state = "deadlocked";
        else if (root.sleeping()) state = "sleeping";
        else if (unlocked == 0) state = "rule_locked";
        else if (!window) state = "rule_window";
        else if (sample != null && !sample.result().canRunRules()) state = "rule_blocked";
        else if (running) state = "running";
        else state = sample == null ? "rule_sampling" : "rule_ready";
        add(false, running ? VALUE : DETAIL, "rules", module(id), text(state), unlocked, definitions.size());
        var recent = monitor.recentTrigger(id);
        if (recent != null) add(false, DETAIL, "rule_recent", recent.rule().getPath(),
                player.getServer().getTickCount() - recent.tick());
    }

    private void describeParts(GhostModuleData.Entry entry, ResourceLocation id, GhostRevival progress) {
        var parts = GhostHostProperties.parts(host, entry, id, progress);
        if (parts != null) add(false, DETAIL, "awakened_parts", module(id), parts.awake(), parts.total(),
                parts.used(), number(parts.stacked()), parts.awake() - parts.used(), number(parts.free()));
    }

    private void describe(GhostModuleData.Entry entry, boolean carried, double actual, double usable) {
        var id = entry.id();
        var type = GhostModuleRegistry.get(id);
        add(false, HEADER, "module", module(id), text(carried ? "carried" : "inactive"),
                text(entry.dormant() ? "dormant" : entry.deadlocked() ? "deadlocked" : entry.sleeping() ? "sleeping" : "awake"));
        add(false, VALUE, "strength", number(entry.essence()), number(actual), number(usable),
                number(GhostPower.remaining(entry)));
        var data = entry.customDataKeys(GhostModuleOperations.REVIVAL_RESERVE, GhostModuleCombatState.KEY);
        add(false, VALUE, "revival", number(entry.revival()), type == null ? "?" : number(type.getMaxRevival()),
                number(data.getDouble(GhostModuleOperations.REVIVAL_RESERVE)));
        var combat = data.getCompound(GhostModuleCombatState.KEY);
        if (combat.getDouble("pressureProgress") > 0)
            add(false, ALERT, "pressure_progress", number(combat.getDouble("pressureProgress")), number(GhostModuleCombatState.PRESSURE_THRESHOLD));
        var progress = GhostRevival.of(entry);
        describeParts(entry, id, progress);
        boolean unlocked = progress.allows(host,id);
        if (type != null && !unlocked)
            add(false, DETAIL, "unlock_at", number(type.unlockPercent()), number(progress.maximum() * type.unlockPercent() / 100));
        var owner = GhostModuleComposition.dominantDomain(host,entry,id).orElse(null);
        if (owner != null && GhostModuleRegistry.get(owner).domainDefinition().orElseThrow().layered())
            add(false, VALUE, "unlocked_layers", GhostComponentDomains.unlockedLayers(entry,owner));
        var sample = monitor.get(id);
        boolean window = GhostRuleControl.active(host, id);
        rules(entry, id, carried, progress, window, sample);
        if (type != null) for (var ability : GhostModuleComposition.abilities(host, type)) {
            if (ability.strengthEstimate() == null || !GhostAbilityDefinitions.unlocked(host,id,ability,progress)) continue;
            double estimate = GhostStrengthEstimate.forAbility(host, id, ability);
            boolean permitted = sample != null && sample.result().canUseAbility(true, estimate);
            add(false, sample == null || permitted ? DETAIL : ALERT, "estimate",
                    Component.translatable(ability.translationKey()), number(estimate), sample == null ? "?" : mark(permitted));
        }
        if (sample == null) add(false, DETAIL, "sampling");
        else {
            var result = sample.result();
            add(false, result.canAct() ? DETAIL : ALERT, "pressure", number(sample.raw().pressure()), number(result.pressure()),
                    tier(result.external()), tier(result.internal()));
            for (var blocker : sample.blockers())
                add(false, VALUE, "blocker", name("curse", blocker.type()), number(blocker.strength()));
            add(false, DETAIL, "permissions", mark(result.canAct()), mark(carried && window && unlocked && GhostModuleCombatState.available(entry) && result.canRunRules()), mark(unlocked && result.canUseAbility(true)));
        }
        var children = GhostModuleComponents.read(entry);
        if (!children.isEmpty()) {
            add(false, DETAIL, "base", module(id), number(GhostComponentDomains.essence(entry, id)), number(GhostComponentDomains.base(host,entry, id)));
            for (var child : children) {
                add(false, DETAIL, "base", module(child), number(GhostComponentDomains.essence(entry, child)), number(GhostComponentDomains.base(host,entry, child)));
                describeParts(entry, child, progress);
                rules(entry, child, carried, progress, window, sample);
                showState(GhostModuleComponents.project(entry, child));
            }
        }
        showState(entry);
    }

    private static final Set<String> DISPLAYED = Set.of("domainLayer", "domainStrength", "domainOpen", "domainRadius",
            GhostModuleOperations.REVIVAL_RESERVE, GhostPower.KEY, GhostModuleComponents.SHARED_STRENGTH);
    private void showState(GhostModuleData.Entry entry) {
        if (entry == null) return;
        var fields = new StringJoiner("   ");
        for (var field : entry.numericState().entrySet()) {
            String key = field.getKey();
            if (DISPLAYED.contains(key) || key.length() > 48 || key.indexOf('§') >= 0) continue;
            if (fields.length() > 128) { fields.add("…"); break; }
            var value = field.getValue();
            fields.add(key + "=" + (value instanceof Long ? value.toString() : number(value.doubleValue())));
        }
        if (fields.length() > 0) add(false, DETAIL, "state", module(entry.id()), fields.toString());
    }

    private static String shortId(GhostDomain domain) { return domain.getId().toString().substring(0, 6); }
    private void domain(GhostModuleData.Entry entry) {
        var dominant = GhostModuleComposition.dominantDomain(host,entry,entry.id()).orElse(null);
        if (dominant == null) return;
        var active = ModuleGhostDomains.current(host,entry.id());
        var saved = entry.customDataKeys("domainOpen");
        add(true, HEADER, "domain", module(entry.id()), module(dominant), active == null
                ? text(saved.getBoolean("domainOpen") ? "suspended" : "closed") : shortId(active));
        if (active == null) {
            add(true, DETAIL, "stored", GhostComponentDomains.layers(entry, dominant), number(GhostComponentDomains.domainStrength(host,entry,dominant)));
            return;
        }
        var solved = manager.conflict();
        add(true, VALUE, "formula", number(GhostComponentDomains.base(host,entry,dominant)), active.getLayer()-1,
                number(active.getStrength()), active.getGrade(), active.getLayer());
        radii(active,solved);
        add(true, DETAIL, "tracked", tracker.trackedCount(active));
        add(true, DETAIL, "center", number(active.getX()), number(active.getY()), number(active.getZ()));
        if (aimed != null) add(true, DETAIL, "weight", number(manager.influence(active,aimed)*100));
        reportedDomains.add(active.getId());
        opponents(active,solved,solved.duels(active.getId()));
        component(entry, entry.id(), active);
        for (var id : GhostModuleComponents.read(entry)) component(entry, id, active);
    }

    private void radii(GhostDomain domain, GhostDomainConflict.Result solved) {
        var id = domain.getId();
        double core = solved.core(id);
        add(true, solved.radius(id) < domain.getBaseRadius() ? ALERT : DETAIL, "radius",
                number(domain.getBaseRadius()), number(solved.radius(id)), core > 0 ? number(core) : "—");
    }

    private void stats(GhostDomain domain, GhostDomainConflict.Result solved) {
        add(true, VALUE, "opponent_stats", domain.getGrade(), domain.getLayer(), number(domain.getStrength()));
        radii(domain,solved);
    }

    private void opponents(GhostDomain self, GhostDomainConflict.Result solved, List<GhostDomainConflict.Duel> duels) {
        if (duels.isEmpty()) { add(true, DETAIL, "peace"); return; }
        add(true, HEADER, "duels", module(self.getType()), shortId(self), duels.size());
        for (var duel : duels) {
            if (lines.size() >= GhostDebugNetwork.LIMIT) break;
            var other = manager.get(duel.opponent());
            if (other == null) continue;
            boolean weaker = other.getStrength() > self.getStrength();
            add(true, weaker ? ALERT : VALUE, "opponent", module(other.getType()), shortId(other),
                    text("outcome." + duel.outcome().name().toLowerCase(Locale.ROOT)));
            stats(other,solved);
            add(true, DETAIL, "comparison", text(duel.graded() ? "graded" : "raw"),
                    Math.abs(self.getGrade()-other.getGrade()), number(duel.ratio()));
            if (self.getStrength()!=other.getStrength()) {
                add(true, DETAIL, "coverage", mark(duel.coversWeakSource()), mark(duel.stillOverlaps()));
            }
        }
    }

    private void component(GhostModuleData.Entry entry, ResourceLocation id, GhostDomain active) {
        var def = GhostModuleComposition.declaredDomain(entry, id).orElse(null);
        if (def == null) return;
        double strength = GhostComponentDomains.domainStrength(host,entry, id);
        int grade = GhostDomainGrowth.gradeFor(strength);
        int limit = active.getBehavior().supportsLayering() ? GhostComponentDomains.priority(host,entry,id) : 1;
        int end = Math.min(limit, active.getLayer());
        add(true, VALUE, "component", module(id), number(strength), grade, end);
        var aura = def.suppression();
        if (aura.multiplier() == 0 || !(active.getBehavior() instanceof ModuleGhostDomainBehavior behavior)) return;
        var offer = aura.offer(grade, strength);
        if (offer == null) { add(true, DETAIL, "locked"); return; }
        var actual = behavior.auraSnapshot(active,id,aimed);
        add(true, DETAIL, "aura", number(offer.strength()), actual.targets());
        if (aimed != null) add(true, actual.aimedPressure() > 0 ? VALUE : DETAIL, "aim_pressure", number(actual.aimedPressure()));
    }
}
