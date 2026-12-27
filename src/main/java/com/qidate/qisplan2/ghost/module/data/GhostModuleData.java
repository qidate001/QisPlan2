package com.qidate.qisplan2.ghost.module.data;
import com.qidate.qisplan2.ghost.module.GhostRevival;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;

import com.mojang.serialization.Codec;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;

/**
 * 灵异模块的实例数据。
 *
 * 保存模块实例的通用属性与模块专属数据，
 * 不保存模块定义本身。
 */
public final class GhostModuleData {

    private GhostModuleData() {
    }

    /**
     * 单个模块实例的当前数据。
     *
     * id：模块标识。
     * intensity：保存的基数，多部分形态只计一次单体，融合则累加各组成基数。
     * revival：当前复苏值。
     * manualSleeping：独立的手动沉睡开关，负复苏强制沉睡不写入此开关。
     * customData：当前模块实例的专属数据。
     */
    public record Entry(
            ResourceLocation id,
            double intensity,
            double revival,
            boolean manualSleeping,
            boolean deadlocked,
            CompoundTag customData
    ) {

        /** 本质强度按已复苏的部分合计；保存和修改基数时仍用 intensity()。 */
        public double essence() {
            return GhostModuleComponents.essence(this);
        }

        public boolean sleeping() { return manualSleeping || dormant(); }

        public boolean dormant() { return revival < 0; }

        /** 旧 sleeping 混合了强制休眠、限时沉睡和手动开关，不能将前两者固化为手动开关。 */
        public static boolean legacyManualSleep(boolean sleeping, double revival, CompoundTag data) {
            var combat = data.getCompound("qisplan2:combat");
            return sleeping && revival >= 0 && combat.getDouble("sleepTicks") <= 0 && combat.getDouble("stunTicks") <= 0;
        }

        public Entry {
            Objects.requireNonNull(id, "id");

            customData = customData == null
                    ? new CompoundTag()
                    : customData.copy();
            id=GhostModuleRegistry.migrate(id,customData);
            GhostModuleComponents.migrate(id,customData);
            // 旧计时只在载入时折算一次，原本更深的休眠不被覆盖。
            if (customData.get("qisplan2:combat") instanceof CompoundTag combat) {
                double ticks = Math.max(combat.getDouble("sleepTicks"), combat.getDouble("stunTicks"));
                if (ticks > 0 && Double.isFinite(ticks))
                    revival = GhostRevival.fromLegacySleep(id, revival, ticks);
                if (combat.getBoolean("permanentStun")) deadlocked = true;
                combat.remove("sleepTicks");
                combat.remove("stunTicks");
                combat.remove("permanentStun");
                if (combat.isEmpty()) customData.remove("qisplan2:combat");
            }
            // 旧玩家缓冲只是历史字段名；迁移到通用模块字段，跨宿主转移不丢失。
            var legacy = customData.getCompound("qisplan2:player");
            if (!customData.contains("revivalReserve") && legacy.contains("shallowStun"))
                customData.putDouble("revivalReserve", Math.clamp(legacy.getDouble("shallowStun"), 0, 100));
            if (legacy.contains("shallowStun")) {
                legacy.remove("shallowStun");
                if (legacy.isEmpty()) customData.remove("qisplan2:player");
                else customData.put("qisplan2:player", legacy);
            }

        }

        /**
         * 兼容只提供模块 ID 和强度的调用。
         */
        public Entry(ResourceLocation id, double intensity) {
            this(
                    id,
                    intensity,
                    0.0D,
                    false,
                    new CompoundTag()
            );
        }

        /**
         * 兼容只提供模块 ID、强度和复苏值的调用。
         */
        public Entry(
                ResourceLocation id,
                double intensity,
                double revival
        ) {
            this(
                    id,
                    intensity,
                    revival,
                    false,
                    new CompoundTag()
            );
        }

        /**
         * 兼容尚未提供沉睡状态的调用。
         */
        public Entry(
                ResourceLocation id,
                double intensity,
                double revival,
                CompoundTag customData
        ) {
            this(
                    id,
                    intensity,
                    revival,
                    false,
                    customData
            );
        }

        /**
         * 兼容尚未提供死机状态的调用。
         *
         * 新建或旧代码构造的实例默认不处于死机状态。
         */
        public Entry(
                ResourceLocation id,
                double intensity,
                double revival,
                boolean manualSleeping,
                CompoundTag customData
        ) {
            this(
                    id,
                    intensity,
                    revival,
                    manualSleeping,
                    false,
                    customData
            );
        }

        /**
         * 返回专属数据的副本，避免外部直接修改内部状态。
         */
        @Override
        public CompoundTag customData() {
            return customData.copy();
        }

        /**
         * 创建一份专属数据已更新的新实例数据。
         * 其他通用属性保持不变。
         */
        /** 只检查键是否存在，不创建临时 NBT，供未融合模块的快速判断使用。 */
        public boolean customFlag(String key) { return customData.getBoolean(key); }
        public int customInt(String key) { return customData.getInt(key); }
        public String customString(String key) { return customData.getString(key); }

        public boolean hasCustomKey(String key){return customData.contains(key);}

        /** 只读检查子标签，不将可变 CompoundTag 交给调用方。 */
        public boolean hasCustomKey(String parent, String key) {
            return customData.get(parent) instanceof CompoundTag group && group.contains(key);
        }

        public double customNumber(String parent, String key) {
            return customData.get(parent) instanceof CompoundTag group ? group.getDouble(key) : 0;
        }

        /** 仅投影顶层数值，诊断不复制组成树、目标列表或任意文本。 */
        public java.util.Map<String, Number> numericState() {
            var values = new java.util.TreeMap<String, Number>();
            for (var key : customData.getAllKeys()) {
                if (customData.get(key) instanceof net.minecraft.nbt.NumericTag value)
                    values.put(key, value.getAsNumber());
            }
            return values;
        }

        /** 只复制指定字段；读取小状态不应深拷贝无关的组成清单和目标表，仍不泄漏可变引用。 */
        public CompoundTag customDataKeys(String... keys) {
            var selected=new CompoundTag();
            for(var key:keys){var value=customData.get(key);if(value!=null)selected.put(key,value.copy());}
            return selected;
        }

        /** 沿路径选取少量字段，避免读取某个组成时复制全部组成及目标表。空字段列表表示复制该段。 */
        public CompoundTag customDataPath(String[] path,String... keys) {
            CompoundTag section=customData;
            for(var key:path)section=section.getCompound(key);
            if(keys.length==0)return section.copy();
            var result=new CompoundTag();
            for(var key:keys){var value=section.get(key);if(value!=null)result.put(key,value.copy());}
            return result;
        }

        /** 组成执行时仅改变定义选择，所有属性仍来自这一主快照；不用于持久化。 */
        public Entry withDefinition(ResourceLocation definition) {
            return new Entry(definition,intensity,revival,manualSleeping,deadlocked,customData);
        }

        /** 创建业务数据更新后的不可变快照。 */
        public Entry withCustomData(CompoundTag newCustomData) {
            return new Entry(
                    id,
                    intensity,
                    revival,
                    manualSleeping,
                    deadlocked,
                    newCustomData
            );
        }

        /**
         * 创建一份沉睡状态已更新的新实例数据。
         * 其他通用属性保持不变。
         */
        public Entry withSleeping(boolean newSleeping) {
            return new Entry(
                    id,
                    intensity,
                    revival,
                    newSleeping,
                    deadlocked,
                    customData
            );
        }

        /**
         * 创建一份死机状态已更新的新实例数据。
         * 其他通用属性保持不变。
         */
        public Entry withDeadlocked(boolean newDeadlocked) {
            return new Entry(
                    id,
                    intensity,
                    revival,
                    manualSleeping,
                    newDeadlocked,
                    customData
            );
        }

        /**
         * 根据模块定义创建新的模块实例数据。
         *
         * 负复苏实例自动进入强制沉睡。
         */
        public static Entry fromDefinition(
                ResourceLocation id,
                GhostModuleInitialData initialData
        ) {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(initialData, "initialData");

            return new Entry(
                    id,
                    initialData.intensity(),
                    Math.min(initialData.revival(), GhostRevival.maximum(id)),
                    false,
                    new CompoundTag()
            );
        }

        /**
         * 单个模块实例的序列化格式。
         *
         * 旧 sleeping 字段仅用于迁移；以后只保存独立的手动开关。
         * 已废弃的 shutdown 字段不会参与新状态的恢复。
         */
        public static final Codec<Entry> CODEC =
                RecordCodecBuilder.create(instance ->
                        instance.group(
                                ResourceLocation.CODEC
                                        .fieldOf("id")
                                        .forGetter(Entry::id),

                                Codec.DOUBLE
                                        .optionalFieldOf("intensity", 1.0D)
                                        .forGetter(Entry::intensity),

                                Codec.DOUBLE
                                        .optionalFieldOf("revival", 0.0D)
                                        .forGetter(Entry::revival),

                                Codec.BOOL
                                        .optionalFieldOf("sleeping", false)
                                        .forGetter(entry -> false),

                                Codec.BOOL.optionalFieldOf("manualSleeping", false)
                                        .forGetter(Entry::manualSleeping),

                                Codec.BOOL
                                        .optionalFieldOf("deadlocked", false)
                                        .forGetter(Entry::deadlocked),

                                CompoundTag.CODEC
                                        .optionalFieldOf(
                                                "customData",
                                                new CompoundTag()
                                        )
                                        .forGetter(Entry::customData)
                        ).apply(instance, (id, strength, revival, sleeping, manual, deadlocked, data) ->
                                new Entry(id, strength, new GhostRevival(revival, GhostRevival.maximum(id)).value(),
                                        manual || legacyManualSleep(sleeping, revival, data), deadlocked, data))
                );
    }

    /**
     * 模块实例列表的序列化格式。
     */
    public static final Codec<List<Entry>> CODEC = Entry.CODEC.listOf();
}
