package com.qidate.qisplan2.ghost.module.implementation.tombstone;

import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.core.ModTags;
import com.qidate.qisplan2.ghost.curse.AbstractCurse;
import com.qidate.qisplan2.ghost.curse.Curse;
import com.qidate.qisplan2.ghost.curse.CurseManager;
import com.qidate.qisplan2.ghost.curse.CurseSource;
import com.qidate.qisplan2.ghost.curse.CurseType;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * 鬼墓碑诅咒类型。
 *
 * 负责：
 *
 * 1. 创建新的鬼墓碑诅咒
 * 2. 从存档恢复鬼墓碑诅咒
 */
public class GhostTombstoneModuleCurse implements CurseType {
    /** 文字形态的来源只是空间快照，不要求该位置是某种特定方块。 */
    @Override public Curse createAt(UUID target,ResourceKey<Level> dimension,BlockPos pos,CompoundTag state){
        return create(target,new Source(dimension,pos),state);
    }

    /** 本诅咒由文字建立，文字如何显示由载体解释。 */
    @Override public GhostForm form(){return GhostForm.DEFAULT.withRepresentation(GhostForm.TEXT);}


    /**
     * 鬼墓碑诅咒类型 ID。
     */
    public static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(
                    "qisplan2",
                    "ghost_tombstone"
            );

    /** 墓碑诅咒跨越目标死亡保留，重生后继续由同一实例作用。 */
    @Override
    public boolean persistsAfterDeath() { return true; }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    /**
     * 创建新的鬼墓碑诅咒。
     */
    @Override
    public Curse create(
            UUID target,
            CurseSource source,
            CompoundTag initialState
    ) {

        int strength = initialState.getInt("Strength");

        return new Instance(
                target,
                (Source) source,
                strength
        );
    }

    /**
     * 从存档恢复鬼墓碑诅咒。
     *
     * CurseSavedData 不需要知道：
     *
     * - Id 怎么读取
     * - Target 怎么读取
     * - Source 怎么读取
     *
     * 全部由这里负责。
     */
    @Override
    public Curse loadInstance(
            CompoundTag tag
    ) {

        /*
         * 恢复诅咒实例 UUID。
         */
        UUID id = tag.getUUID("Id");

        /*
         * 恢复目标玩家 UUID。
         */
        UUID target = tag.getUUID("Target");

        /*
         * 恢复来源数据。
         */
        Source source = Source.load(tag.getCompound("Source"));

        /*
         * 恢复强度状态数据。
         */
        int strength = tag.getInt("Strength");

        /*
         * 创建恢复后的诅咒实例。
         */
        return new Instance(
                id,
                target,
                source,
                strength
        );
    }

    /**
     * 鬼墓碑诅咒。
     *
     * 当前能力：
     *
     * 当诅咒目标站在自然土质方块上时，
     * 会被逐渐拉入地下。
     *
     * 当玩家整个身体都进入土壤之后，
     * 会被传送到诅咒来源墓碑的下方。
     */
    public static final class Instance
            extends AbstractCurse {

        /**
         * 玩家每 Tick 下沉的距离。
         */
        private static final double SINK_SPEED = 0.08D;

        /**
         * 传送后暂时无法再次触发下沉的 Tick 数。
         *
         * 防止玩家传送到墓碑下方后，
         * 因为那里同样是土壤而立即再次触发。
         */
        private static final int TELEPORT_COOLDOWN_TICKS = 40;

        /**
         * 传送冷却。
         *
         * 这是运行时状态，不参与持久化。
         */
        private int teleportCooldown;

        public Instance(
                UUID target,
                Source source,
                int strength
        ) {
            this(
                    UUID.randomUUID(),
                    target,
                    source,
                    strength
            );
        }

        public Instance(
                UUID id,
                UUID target,
                Source source,
                int strength
        ) {
            super(
                    id,
                    GhostTombstoneModuleCurse.ID,
                    target,
                    source,
                    strength,
                    INFINITE_DURATION
            );
        }

        /**
         * 每 Tick 执行鬼墓碑诅咒。
         */
        @Override
        public void tick(
                MinecraftServer server
        ) {

            /*
             * 找到诅咒目标。
             */
            LivingEntity player = CurseManager.target(server,getTarget());

            /*
             * 玩家不在线时不处理。
             */
            if (player == null) {
                return;
            }

            /*
             * 传送冷却期间不触发。
             */
            if (teleportCooldown > 0) {
                teleportCooldown--;
                return;
            }

            /*
             * 玩家脚下不是自然土质，
             * 不会被拉入地下。
             */
            BlockPos below =
                    BlockPos.containing(
                            player.getX(),
                            player.getY() - 0.05D,
                            player.getZ()
                    );

            BlockState belowState =
                    player.level()
                            .getBlockState(below);

            /*
            QisPlan2.LOGGER.info(
                    "[鬼墓碑诅咒] 目标 {} 脚下方块：{}，Y：{}，玩家Y：{}",
                    player.getGameProfile().getName(),
                    belowState.getBlock(),
                    below.getY(),
                    player.getY()
            );

            QisPlan2.LOGGER.info(
                    "[鬼墓碑诅咒] 方块状态 {}",
                    isNaturalBurialBlock(belowState)
            );
            */

            if (!isNaturalBurialBlock(belowState)) {
                player.noPhysics = false;
                return;
            }

            /*
             * 玩家已经完全进入土壤。
             *
             * 先判断，再继续下沉，
             * 避免已经完成埋入后继续移动。
             */
            if (isCompletelyBuried(player)) {

                player.noPhysics = false;

                teleportIntoTomb(
                        server,
                        player
                );

                return;
            }

            /*
             * 开始向地下下沉。
             */
            player.noPhysics = true;

            player.teleportTo(
                    player.getX(),
                    player.getY() - SINK_SPEED,
                    player.getZ()
            );
        }

        /**
         * 判断一个方块是否属于可以被诅咒拉入的自然土质。
         */
        private static boolean isNaturalBurialBlock(
                BlockState state
        ) {
            return state.is(
                    ModTags.Blocks.GHOST_TOMBSTONE_BURIAL
            );
        }

        /**
         * 判断玩家是否已经完全埋入土中。
         *
         * 使用玩家碰撞箱判断。
         *
         * 只要碰撞箱仍然有一部分位于空气等非土质方块中，
         * 就不算完全埋入。
         */
        private static boolean isCompletelyBuried(
                LivingEntity player
        ) {

            AABB box = player.getBoundingBox();

            int minX = BlockPos.containing(box.minX, 0, 0).getX();
            int maxX = BlockPos.containing(box.maxX - 0.0001D, 0, 0).getX();

            int minY = BlockPos.containing(0, box.minY, 0).getY();
            int maxY = BlockPos.containing(0, box.maxY - 0.0001D, 0).getY();

            int minZ = BlockPos.containing(0, 0, box.minZ).getZ();
            int maxZ = BlockPos.containing(0, 0, box.maxZ - 0.0001D).getZ();

            /*
             * 检查整个碰撞箱覆盖到的所有方块。
             *
             * 只要其中有一个不是自然土质，
             * 就说明玩家还没有完全被土埋住。
             */
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        BlockState state = player.level().getBlockState(new BlockPos(x, y, z));

                        if (!isNaturalBurialBlock(state))
                            return false;
                    }
                }
            }

            return true;
        }

        /**
         * 将玩家传送到鬼墓碑正下方的土中。
         */
        private void teleportIntoTomb(
                MinecraftServer server,
                LivingEntity player
        ) {

            /*
             * 获取墓碑所在维度。
             */
            ServerLevel targetLevel =
                    server.getLevel(
                            getSourceDimension()
                    );

            if (targetLevel == null) {
                return;
            }

            BlockPos tombstonePos = getSourcePos();

            /*
             * 鬼墓碑是两格高。
             *
             * tombstonePos 为下半部分，
             * 因此墓碑正下方就是 Y - 2。
             *
             * 将玩家放进墓碑下面的土中。
             */
            double x = tombstonePos.getX() + 0.5D;
            double y = tombstonePos.getY() - 2.0D + 0.5D;
            double z = tombstonePos.getZ() + 0.5D;

            /*
             * 跨维度 / 同维度统一使用 ServerPlayer.teleportTo。
             */
            if (player instanceof ServerPlayer serverPlayer)
                serverPlayer.teleportTo(targetLevel, x, y, z, player.getYRot(), player.getXRot());

            else player.teleportTo(targetLevel, x, y, z, Set.of(), player.getYRot(), player.getXRot());

            /*
             * 设置传送冷却。
             */
            teleportCooldown = TELEPORT_COOLDOWN_TICKS;
        }

        /** 诅咒移除或沉寂时释放穿透状态，避免目标永久失去碰撞。 */
        @Override
        public void suspend(MinecraftServer server) {
            var target = CurseManager.target(server,getTarget());
            if (target != null) target.noPhysics = false;
        }

        private ResourceKey<Level> getSourceDimension() {
            return ((Source) getSource()).dimension();
        }

        private BlockPos getSourcePos() {
            return ((Source) getSource()).pos();
        }
    }

    /**
     * 鬼墓碑诅咒来源。
     */
    public static final class Source implements CurseSource {
        /** 按空间锚点移除旧诅咒，不检查任何宿主类型。 */
        @Override public boolean matchesAnchor(ResourceKey<Level> dimension,BlockPos pos){return this.dimension.equals(dimension)&&this.pos.equals(pos);}


        /**
         * 来源类型 ID。
         */
        public static final ResourceLocation ID =
                ResourceLocation.fromNamespaceAndPath(
                        "qisplan2",
                        "ghost_tombstone"
                );

        /**
         * 所在维度。
         */
        private final ResourceKey<Level> dimension;

        /**
         * 鬼墓碑位置。
         */
        private final BlockPos pos;

        /**
         * 创建一个鬼墓碑来源。
         */
        public Source(ResourceKey<Level> dimension, BlockPos pos) {
            this.dimension = dimension;
            this.pos = pos;
        }

        /**
         * 获取来源类型。
         */
        @Override
        public ResourceLocation getType() {
            return ID;
        }

        /**
         * 获取所在维度。
         */
        public ResourceKey<Level> dimension() {
            return dimension;
        }

        /**
         * 获取鬼墓碑位置。
         */
        public BlockPos pos() {
            return pos;
        }

        /**
         * 保存来源数据。
         */
        @Override
        public CompoundTag save() {

            CompoundTag tag = new CompoundTag();

            /*
             * 保存维度。
             */
            tag.putString("Dimension", dimension.location().toString());

            /*
             * 保存方块坐标。
             */
            tag.putLong("Pos", pos.asLong());

            return tag;
        }

        /**
         * 从 NBT 恢复鬼墓碑来源。
         */
        public static Source load(
                CompoundTag tag
        ) {

            /*
             * 恢复维度。
             */
            ResourceKey<Level> dimension =
                    ResourceKey.create(
                            Registries.DIMENSION,
                            ResourceLocation.parse(tag.getString("Dimension"))
                    );

            /*
             * 恢复方块坐标。
             */
            BlockPos pos = BlockPos.of(tag.getLong("Pos"));

            return new Source(
                    dimension,
                    pos
            );
        }
    }
}
