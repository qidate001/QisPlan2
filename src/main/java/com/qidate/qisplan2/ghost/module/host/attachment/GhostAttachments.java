package com.qidate.qisplan2.ghost.module.host.attachment;

import com.qidate.qisplan2.ghost.module.environment.GhostAttachmentKind;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostEffectTarget;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.host.block.PositionedGhostBlockHost;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import com.qidate.qisplan2.core.ModAttachments;
import com.qidate.qisplan2.ghost.module.GhostRevival;

import com.qidate.qisplan2.ghost.module.GhostModuleContext;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import com.qidate.qisplan2.ghost.module.environment.GhostAttachmentAccess;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppression;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import com.qidate.qisplan2.network.GhostAttachmentNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 独立附着来源的持久化与关系索引。没有 tick 扫描；插拔、载入及数据接收时重建。
 * 缓存值不引用实体，弱键可释放卸载目标。压制结果按模块强度缓存，稳定后只读。
 */
public final class GhostAttachments {
    public static final String KEY = "QisPlan2Attachments";
    private static final Map<LivingEntity, Snapshot> CACHE = Collections.synchronizedMap(new WeakHashMap<>());
    private record Cached(double strength, GhostSuppressionState state) {}
    /** 与真实附着声明同步建立的诊断元数据，不保留实体引用。 */
    public record SuppressionSource(UUID instance, Component item, ResourceLocation module, GhostSuppression suppression) {}
    private static final class Snapshot {
        final Map<UUID,List<GhostSuppression>> incoming = new HashMap<>();
        final List<SuppressionSource> sources = new ArrayList<>();
        List<ItemStack> items = List.of();
        final List<GhostSuppression> relations = new ArrayList<>();
        final Map<ResourceLocation, Cached> states = new HashMap<>();
        boolean absolute;
    }
    private GhostAttachments() {}

    /** 仅查询锚定实体本身承载的模块，不把装备或附着物误算为驾驭模块。 */
    private static List<GhostModuleData.Entry> modules(LivingEntity entity) {
        if (entity instanceof Player player) return new PlayerGhostModuleHost(player).getModules();
        return entity instanceof GhostModuleHost host ? host.getModules() : List.of();
    }
    public static GhostAttachmentAccess bind(GhostModuleHost source) {
        if (GhostCompositionView.physical(source) instanceof AttachedGhostHost existing)
            return new GhostAttachmentAccess() {
                @Override public GhostAttachmentKind kind() { return existing.kind(); }
            };
        return GhostAttachmentAccess.NONE;
    }

    /** 服务端创建接触面，能力只拿到一次交互的抽象对象。副格命中也落在同一个主格。 */
    public static GhostEffectTarget contact(GhostItemModuleHost item, LivingEntity target, BlockPos hit) {
        var user = item.carrier();
        if (user == null || !(user.level() instanceof ServerLevel level)) return null;
        var main = hit == null ? null : GhostBlockHosts.dataPosition(level,hit);
        if (target == null && main == null) return null;
        return new GhostEffectTarget() {
            private final Object key = new Object();
            public Object identity() { return key; }
            public boolean available() {
                if (!user.isAlive() || item.stack().isEmpty() || user.level()!=level
                        || (user.getMainHandItem()!=item.stack() && user.getOffhandItem()!=item.stack())) return false;
                if (target != null) return target.isAlive() && user != target && target.level()==level
                        && user.distanceToSqr(target)<=9 && user.hasLineOfSight(target)
                        && !(target instanceof Player p && (p.isCreative() || p.isSpectator())) && !modules(target).isEmpty();
                if (!level.hasChunkAt(hit) || !main.equals(GhostBlockHosts.dataPosition(level,hit))
                        || user.getEyePosition().distanceToSqr(hit.getCenter())>25
                        || !(user instanceof Player p) || !p.mayBuild() || !level.mayInteract(p,hit)) return false;
                var host = GhostBlockHosts.find(level,hit);
                return host != null && !host.getModules().isEmpty();
            }
            public boolean canAttach(GhostAttachmentKind kind) { return kind != null && available(); }
            public boolean attach(GhostAttachmentKind kind) {
                if (!canAttach(kind)) return false;
                var source = item.stack().copyWithCount(1);
                if (target!=null) add(target,source,kind);
                else {
                    var records = blockRecords(level,main).copy();
                    records.add(record(source,level.registryAccess(),kind).save());
                    saveBlock(level,main,records);
                }
                item.stack().shrink(1);
                return true;
            }
        };
    }
    private static GhostAttachmentRecord record(ItemStack item, HolderLookup.Provider registries, GhostAttachmentKind kind) {
        return new GhostAttachmentRecord(UUID.randomUUID(),GhostAttachedItemSnapshot.save(item,registries),true,kind);
    }
    private static void add(LivingEntity target, ItemStack stack, GhostAttachmentKind kind) {
        var list = target.getPersistentData().getList(KEY, Tag.TAG_COMPOUND).copy();
        list.add(record(stack,target.registryAccess(),kind).save());
        target.getPersistentData().put(KEY, list);
        changed(target);
        if (target instanceof Mob mob && !suppressionSources(target).isEmpty()) {
            mob.getNavigation().stop(); mob.setTarget(null); mob.setAggressive(false);
        }
    }

    // 静态宿主频繁接触时复用关系快照，缓存不持有区块或世界引用。
    private static final Map<net.minecraft.world.level.chunk.LevelChunk,Map<Long,Snapshot>> STATIC_CACHE = new WeakHashMap<>();
    private static final Map<BlockEntity, Snapshot> BLOCK_CACHE = new WeakHashMap<>();
    private static ListTag blockRecords(ServerLevel level, BlockPos pos) {
        var block = level.getBlockEntity(pos);
        if (block != null) return block.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        var chunk = level.getChunkAt(pos);
        if (!chunk.hasData(ModAttachments.BLOCK_ATTACHMENTS)) return new ListTag();
        return chunk.getData(ModAttachments.BLOCK_ATTACHMENTS).getList(Long.toString(pos.asLong()),Tag.TAG_COMPOUND);
    }
    private static void saveBlock(ServerLevel level, BlockPos pos, ListTag records) {
        var block = level.getBlockEntity(pos);
        if (block!=null) {
            if (records.isEmpty()) block.getPersistentData().remove(KEY);
            else block.getPersistentData().put(KEY, records);
            BLOCK_CACHE.remove(block);
            block.setChanged();
        } else {
            var chunk = level.getChunkAt(pos);
            var tag = chunk.getData(ModAttachments.BLOCK_ATTACHMENTS);
            var key = Long.toString(pos.asLong());
            if (records.isEmpty()) tag.remove(key);
            else tag.put(key,records);
            var cached = STATIC_CACHE.get(chunk);
            if (cached!=null) cached.remove(pos.asLong());
            chunk.setUnsaved(true);
        }
    }
    public static GhostSuppressionState blockSuppression(GhostModuleHost host, ResourceLocation module) {
        Snapshot snapshot;
        if (host instanceof BlockEntity block && block.getLevel() instanceof ServerLevel level) {
            if (!block.getPersistentData().contains(KEY)) return GhostSuppressionState.NONE;
            snapshot = BLOCK_CACHE.computeIfAbsent(block, b -> build(blockRecords(level,b.getBlockPos()),level.registryAccess()));
        } else if (host instanceof PositionedGhostBlockHost fixed && fixed.level() instanceof ServerLevel level
                && level.hasChunkAt(fixed.position())) {
            var list = blockRecords(level,fixed.position());
            if (list.isEmpty()) return GhostSuppressionState.NONE;
            snapshot = STATIC_CACHE.computeIfAbsent(level.getChunkAt(fixed.position()),c->new HashMap<>())
                    .computeIfAbsent(fixed.position().asLong(),k->build(list,level.registryAccess()));
        } else return GhostSuppressionState.NONE;
        var entry=host.moduleEntry(module);
        return pressure(snapshot.relations,entry==null ? 0 : entry.essence());
    }
    /** 先取回存档物品再清除关系。拆除、换形和空手拔钉共用同一出口。 */
    public static boolean recoverBlock(ServerLevel level, BlockPos pos, Player player) {
        var list=blockRecords(level,pos);
        if (list.isEmpty()) return false;
        var keep=new ListTag();
        var recovered=new ArrayList<ItemStack>();
        for (int i=0;i<list.size();i++) {
            var stack=GhostAttachmentRecord.load(list.getCompound(i))
                    .map(r -> GhostAttachedItemSnapshot.restore(r.item(),level.registryAccess())).orElse(ItemStack.EMPTY);
            if (stack.isEmpty()) keep.add(list.getCompound(i).copy());
            else recovered.add(stack);
        }
        saveBlock(level,pos,keep);
        for (var stack:recovered) {
            if (player==null) net.minecraft.world.level.block.Block.popResource(level,pos,stack);
            else if (!player.getInventory().add(stack)) player.drop(stack,false);
        }
        return true;
    }
    /** 判断的是附着容器，而不是旧棺材钉布尔量。 */
    public static boolean hasAttachments(LivingEntity target) {
        return !target.getPersistentData().getList(KEY, Tag.TAG_COMPOUND).isEmpty();
    }
    /** 返回仅供渲染读取的缓存快照；渲染器不得修改物品栈。 */
    public static List<ItemStack> visualItems(LivingEntity target) {
        return CACHE.computeIfAbsent(target, GhostAttachments::build).items;
    }
    /** 拔出只移除附着关系，不清除沉睡、死机、其他来源状态，也不制造全新的物品。 */
    public static List<ItemStack> detachAll(LivingEntity target) {
        if (!hasAttachments(target)) return List.of();
        var result = new ArrayList<ItemStack>();
        var list = target.getPersistentData().getList(KEY, Tag.TAG_COMPOUND);
        var unreadable = new ListTag();
        for (int i = 0; i < list.size(); i++) {
            var record = GhostAttachmentRecord.load(list.getCompound(i));
            var stack = record.isPresent()
                    ? GhostAttachedItemSnapshot.restore(record.get().item(), target.registryAccess()) : ItemStack.EMPTY;
            if (!stack.isEmpty()) result.add(stack);
            else unreadable.add(list.getCompound(i).copy()); // 不能因为解析失败而删除原物品数据。
        }
        if (unreadable.isEmpty()) target.getPersistentData().remove(KEY);
        else target.getPersistentData().put(KEY, unreadable);
        changed(target);
        return result;
    }
    /** 将拔出的原物品交给操作者；背包满时落地，物品种类和组件均来自快照。 */
    public static void recover(LivingEntity target, Player player) {
        for (var stack : detachAll(target)) if (!player.getInventory().add(stack)) player.drop(stack, false);
    }
    /** 查询固定关系的缓存结果；无解压制不需要读取目标强度或遍历关系。 */
    public static GhostSuppressionState suppression(LivingEntity target, ResourceLocation module) {
        var snapshot = CACHE.computeIfAbsent(target, GhostAttachments::build);
        if (snapshot.absolute) return GhostSuppressionState.EXTERNAL_COMPLETE;
        if (snapshot.relations.isEmpty()) return GhostSuppressionState.NONE;
        double strength = modules(target).stream().filter(e -> e.id().equals(module)).mapToDouble(GhostModuleData.Entry::essence).findFirst().orElse(0);
        var cached = snapshot.states.get(module);
        if (cached != null && cached.strength() == strength) return cached.state();
        var state = pressure(snapshot.relations,strength);
        snapshot.states.put(module, new Cached(strength, state));
        return state;
    }
    /** 查询指定附着物受到的压力。并列插入物不继承锚点上的压制。 */
    public static GhostSuppressionState onAttachment(LivingEntity anchor, UUID instance, double strength) {
        return pressure(CACHE.computeIfAbsent(anchor,GhostAttachments::build).incoming.getOrDefault(instance,List.of()),strength);
    }
    /** 读取缓存中的来源声明，不因 info 再次运行模块声明或产生世界操作。 */
    public static List<SuppressionSource> suppressionSources(LivingEntity target) {
        return List.copyOf(CACHE.computeIfAbsent(target, GhostAttachments::build).sources);
    }
    /** 附着媒介已成立，重建持续声明，不重复释放能力或扣除代价。 */
    private static Snapshot build(LivingEntity target) {
        return build(target.getPersistentData().getList(KEY,Tag.TAG_COMPOUND),target.registryAccess());
    }

    private static GhostSuppressionState pressure(List<GhostSuppression> offers, double strength) {
        var state = GhostSuppressionState.NONE;
        for (var offer:offers) {
            if (offer.kind()==GhostSuppression.Kind.ABSOLUTE) return GhostSuppressionState.EXTERNAL_COMPLETE;
            state = state.merge(new GhostSuppressionState(offer.level(strength),GhostSuppression.Level.NONE,offer.strength()));
        }
        return state;
    }
    private record Source(GhostAttachmentRecord record, ItemStack stack) {}

    /** 插入物先结算，包裹层随后读取穿过自己的来源。每次关系改变按现有拓扑重算，与安装顺序无关。 */
    private static Snapshot build(ListTag records, HolderLookup.Provider registries) {
        var snapshot = new Snapshot();
        var items = new ArrayList<ItemStack>();
        var sources = new ArrayList<Source>();
        for (int i=0;i<records.size();i++) {
            var record=GhostAttachmentRecord.load(records.getCompound(i)).orElse(null);
            if (record==null) continue;
            var stack=GhostAttachedItemSnapshot.restore(record.item(),registries);
            if (stack.isEmpty()) continue;
            items.add(stack);
            sources.add(new Source(record,stack));
        }
        var outgoing = new HashMap<UUID,List<GhostSuppression>>();
        for (var kind : List.of(GhostAttachmentKind.INSERT,GhostAttachmentKind.WRAP)) {
            for (var source:sources) {
                var record=source.record();
                if (record.kind()!=kind) continue;
                var incoming=new ArrayList<GhostSuppression>();
                if (kind==GhostAttachmentKind.WRAP) for (var other:sources) {
                    if (other.record().reaches(record)) incoming.addAll(outgoing.getOrDefault(other.record().instance(),List.of()));
                }
                if (!incoming.isEmpty()) snapshot.incoming.put(record.instance(),List.copyOf(incoming));
                var offers=new ArrayList<GhostSuppression>();
                outgoing.put(record.instance(),offers);
                for (var entry:com.qidate.qisplan2.ghost.module.host.item.GhostItemData.getModules(source.stack())) {
                    var suppressed=pressure(incoming,entry.essence());
                    if (!suppressed.canRunRules()) continue;
                    var host=new AttachedGhostHost(source.stack(),kind,suppressed);
                    if (!host.carriesModule(entry.id())) continue;
                    collect(snapshot,offers,source,host,entry.id());
                    for (var child:GhostModuleComponents.read(entry))
                        collect(snapshot,offers,source,new GhostCompositionView(host,entry.id(),child),child);
                }
            }
        }
        snapshot.items = List.copyOf(items);
        snapshot.absolute = snapshot.relations.stream().anyMatch(r -> r.kind() == GhostSuppression.Kind.ABSOLUTE);
        return snapshot;
    }
    private static void collect(Snapshot snapshot, List<GhostSuppression> offers, Source source,
                                GhostModuleHost host, ResourceLocation id) {
        var definition=GhostModuleRegistry.get(id);
        if (definition==null || !GhostRevival.of(host,id).allows(host,id)) return;
        for (var relation:definition.getSuppressions(new GhostModuleContext(host,id))) {
            offers.add(relation);
            snapshot.relations.add(relation);
            snapshot.sources.add(new SuppressionSource(source.record().instance(),source.stack().getHoverName(),id,relation));
        }
    }
    /** 状态变化时重建一次，并向正在跟踪目标的客户端同步。 */
    public static void changed(LivingEntity target) {
        CACHE.remove(target);
        if (!target.level().isClientSide()) GhostAttachmentNetwork.sync(target);
    }
    /** 客户端接收服务端快照；只刷新缓存，不允许客户端反向创建压制。 */
    public static void receive(LivingEntity target, CompoundTag tag) {
        target.getPersistentData().put(KEY, tag.getList(KEY, Tag.TAG_COMPOUND).copy());
        CACHE.remove(target);
    }
    /** 仅同步独立附着容器，不暴露目标其他持久数据。 */
    public static CompoundTag snapshot(LivingEntity target) {
        var tag = new CompoundTag();
        tag.put(KEY, target.getPersistentData().getList(KEY, Tag.TAG_COMPOUND).copy());
        return tag;
    }
    /** 旧存档布尔量迁移一次；原模块状态完全不动，新记录随后按正常物品持久化。 */
    public static void loaded(LivingEntity target) {
        CACHE.remove(target);
        if (!target.level().isClientSide()) {
            var list = target.getPersistentData().getList(KEY, Tag.TAG_COMPOUND);
            boolean updated = false;
            for (int i = 0; i < list.size(); i++) {
                var record = GhostAttachmentRecord.load(list.getCompound(i));
                if (record.isEmpty()) continue;
                var old = record.get();
                if (GhostAttachedItemSnapshot.isComplete(old.item()) && list.getCompound(i).getBoolean("recoverable")) continue;
                var stack = GhostAttachedItemSnapshot.restore(old.item(), target.registryAccess());
                if (stack.isEmpty()) continue;
                list.set(i, new GhostAttachmentRecord(old.instance(),
                        GhostAttachedItemSnapshot.save(stack, target.registryAccess()), true,old.kind()).save());
                updated = true;
            }
            if (updated) target.getPersistentData().put(KEY, list);
            var legacy = com.qidate.qisplan2.ghost.module.host.LegacyGhostHosts.takeAttachment(target.getPersistentData());
            if (!legacy.isEmpty() && !hasAttachments(target)) add(target, legacy, GhostAttachmentKind.INSERT);
        }
    }
    /** 卸载只释放运行时索引，不拔钉、不强制加载目标。 */
    public static void unloaded(LivingEntity target) { CACHE.remove(target); }
}
