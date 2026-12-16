package com.qidate.qisplan2.event;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.core.ModDimensions;
import com.qidate.qisplan2.core.ModEntities;
import com.qidate.qisplan2.entity.CityNpc;
import com.qidate.qisplan2.worldgen.city.MortalCityAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** 仅在都市中有玩家活动的已加载街道补充路人，不把人口写进区块生成流程。 */
@EventBusSubscriber(modid = QisPlan2.MODID)
public final class CityNpcSpawner {
    private CityNpcSpawner() {}

    /** 每两秒每位玩家最多补一人，重叠活动区共用附近实体计数。 */
    @SubscribeEvent public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(ModDimensions.MORTAL_CITY)
                || level.getGameTime()%40 != 0 || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;
        for (var player : level.players()) {
            if (player.isSpectator() || !player.isAlive() || Math.abs(player.getY()-64)>48) continue;
            if (level.getEntitiesOfClass(CityNpc.class, player.getBoundingBox().inflate(64)).size() >= 12) continue;
            for (int i=0; i<32; i++) {
                int x=player.getBlockX()+level.random.nextInt(97)-48;
                int z=player.getBlockZ()+level.random.nextInt(97)-48;
                BlockPos pos=new BlockPos(x,64,z);
                if (!level.hasChunkAt(pos) || MortalCityAtlas.at(level.getSeed(),x,z)==null) continue;
                var state=level.getBlockState(pos);
                if (!state.is(Blocks.BRICK_SLAB) || state.getValue(SlabBlock.TYPE)!=SlabType.BOTTOM
                        || state.getValue(SlabBlock.WATERLOGGED) || !level.canSeeSky(pos.above())
                        || level.hasNearbyAlivePlayer(x+0.5,64.5,z+0.5,16)) continue;
                var npc=ModEntities.NPC.get().create(level);
                if (npc==null) break;
                npc.moveTo(x+0.5,64.5,z+0.5,level.random.nextFloat()*360,0);
                if (!level.noCollision(npc) || !level.getEntitiesOfClass(CityNpc.class,npc.getBoundingBox().inflate(4)).isEmpty()) continue;
                if (level.addFreshEntity(npc)) break;
            }
        }
    }
}
