package com.qidate.qisplan2.entity;

import com.qidate.qisplan2.worldgen.city.MortalCityAtlas;
import com.qidate.qisplan2.worldgen.city.MortalCityNames;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.io.IOException;
import java.time.Month;
import java.util.EnumSet;

/** 未交谈的路人只有普通生物行为，首次搭话才建立个人档案。 */
public final class CityNpc extends PathfinderMob implements GeoEntity {
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private CompoundTag profile;
    private int pauseUntil;

    public CityNpc(EntityType<? extends CityNpc> type, Level level) {
        super(type, level);
    }

    /** 遇水自救，平时沿人行道走，近距离会看向玩家。 */
    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Stroll());
        goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 5));
    }

    /** 每段只选择连续的砖台阶，遇到路口或障碍时重新选方向。 */
    private final class Stroll extends Goal {
        private BlockPos target;
        private Direction heading;

        Stroll() { setFlags(EnumSet.of(Flag.MOVE)); }

        @Override public boolean canUse() {
            if (tickCount < pauseUntil || random.nextInt(10) != 0) return false;
            int start = random.nextInt(4);
            for (int i = 0; i < 5; i++) {
                Direction dir = i == 0 ? heading : Direction.from2DDataValue((start+i)%4);
                if (dir == null) continue;
                BlockPos pos = BlockPos.containing(getX(), 64, getZ());
                int length = 6 + random.nextInt(10);
                int steps = 0;
                while (steps < length) {
                    BlockPos next = pos.relative(dir);
                    if (!level().hasChunkAt(next) || !level().getBlockState(next).is(Blocks.BRICK_SLAB)
                            || !level().isEmptyBlock(next.above()) || !level().isEmptyBlock(next.above(2))) break;
                    pos = next;
                    steps++;
                }
                if (steps >= 3 && Math.abs(getY()-64.5) < 1.5) {
                    target = pos;
                    heading = dir;
                    return true;
                }
            }
            return false;
        }

        @Override public void start() {
            getNavigation().moveTo(target.getX()+0.5, 65, target.getZ()+0.5, 0.85);
        }

        @Override public boolean canContinueToUse() {
            return tickCount >= pauseUntil && !getNavigation().isDone();
        }

        @Override public void stop() { getNavigation().stop(); }
    }

    /** 姓名使用独立字池，生日按平年月份天数抽取。年龄为建档时的设定值。 */
    private String pick(String pool) { return String.valueOf(pool.charAt(random.nextInt(pool.length()))); }

    private CompoundTag createProfile(ServerLevel level) {
        CompoundTag data = new CompoundTag();
        String name =
                  pick("王李张刘陈杨赵黄周吴徐孙胡朱林何郭马罗梁宋郑谢韩唐许齐沈陆方顾江")
                + pick("明清宇小若文晓思子雨景安知予星浩嘉舒锦一")
                + pick("宁辰远川楠舟然桐阳涵悦林月泽岚言云航夏平");
        data.putString("Name", name);
        data.putInt("Age", 18 + random.nextInt(58));
        int month = 1 + random.nextInt(12);
        data.putInt("Month", month);
        data.putInt("Day", 1 + random.nextInt(Month.of(month).minLength()));
        data.putString("Personality", switch (random.nextInt(6)) {
            case 0 -> "outgoing"; case 1 -> "quiet"; case 2 -> "careful";
            case 3 -> "warm"; case 4 -> "curious"; default -> "calm";
        });
        var city = MortalCityAtlas.nearest(level.getSeed(), getBlockX(), getBlockZ());
        data.putString("CityId", city.id());
        try {
            var names = MortalCityNames.get(level.getServer().getResourceManager(), city);
            data.putString("City", names.text("zh_cn"));
            data.putString("CityEn", names.text("en_us"));
        } catch (IOException | RuntimeException unavailable) {
            data.putString("City", city.id());
            data.putString("CityEn", city.id());
        }
        data.putString("Street", pick("春秋松枫梅兰湖江云星") + pick("山林河海华泉安宁阳"));
        data.putInt("Number", 1 + random.nextInt(299));
        data.putInt("Room", (1 + random.nextInt(18)) * 100 + 1 + random.nextInt(6));
        return data;
    }

    /** 同一实体的所有访客共享同一份档案，仅向当前交谈者发送内容。 */
    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level() instanceof ServerLevel server) {
            if (profile == null) {
                profile = createProfile(server);
                setCustomName(Component.literal(profile.getString("Name")));
                setPersistenceRequired();
            }
            pauseUntil = tickCount + 60;
            getNavigation().stop();
            getLookControl().setLookAt(player, 30, 30);
            player.displayClientMessage(Component.translatable("npc.qisplan2.profile",
                    profile.getString("Name"), profile.getInt("Age"), profile.getInt("Month"), profile.getInt("Day"),
                    Component.translatable("npc.qisplan2." + profile.getString("Personality"))), false);
            player.displayClientMessage(Component.translatable("npc.qisplan2.address", profile.getString("City"),
                    profile.getString("CityEn"), profile.getString("Street"), profile.getInt("Number"), profile.getInt("Room")), false);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** 未建档的路人不会写入空档案。 */
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (profile != null) tag.put("CityNpcProfile", profile.copy());
    }

    /** 读档只恢复身份，避免加载区块时提前生成个人资料。 */
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("CityNpcProfile", Tag.TAG_COMPOUND)) {
            profile = tag.getCompound("CityNpcProfile").copy();
            setPersistenceRequired();
        }
    }

    /** 切换用户提供的待机和行走动画。 */
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "movement", 4,
                state -> state.setAndContinue(state.isMoving() ? WALK : IDLE)));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
