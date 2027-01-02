package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.core.ModEntities;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import com.qidate.qisplan2.item.GhostPreset;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;
import java.util.UUID;

@GameTestHolder("qisplan2")
@PrefixGameTestTemplate(false)
public final class GhostInteractionGameTest {
    /** 可刻字时保留两种操作。换手、过期输入或重复提交都不能偷换动作。 */
    @GameTest(template="body_test")
    public static void actionChoice(GameTestHelper t) {
        var level=t.getLevel();
        var pos=t.absolutePos(new BlockPos(4,2,4));
        var hand=InteractionHand.MAIN_HAND;
        var player=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"ChoiceTest"));
        player.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+2,0,0);
        level.addNewPlayer(player);
        try {
            var body=ModEntities.MODULAR_GHOST.get().create(level);
            var stone=GhostPreset.require(ResourceLocation.parse("qisplan2:ghost_tombstone"));
            body.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
            body.restoreBody(stone.stack(List.of(new GhostModuleData.Entry(stone.id(),25,5000,new CompoundTag()))));
            t.assertTrue(level.addFreshEntity(body) && GhostBodies.convert(body,GhostBodies.Medium.BLOCK,pos,Direction.NORTH),"放置碑面");
            var host=GhostBlockHosts.find(level,pos);
            var nail=GhostPreset.require(ResourceLocation.parse("qisplan2:coffin_nail"));
            player.setItemInHand(hand,nail.stack());
            GhostFormInteractions.interact(player,hand,null,pos);
            var menu=GhostFormInteractions.pendingMenu(player);
            t.assertTrue(menu!=null && menu.actions().containsAll(List.of("insert","inscribe")),"显示钉入和刻字");
            t.assertTrue(!player.getMainHandItem().isEmpty() && host.suppression(stone.id()).canRunRules(),"展示时不执行");
            player.setItemInHand(hand,nail.stack());
            GhostFormInteractions.select(player,menu.token(),menu.actions().indexOf("insert"));
            t.assertTrue(!player.getMainHandItem().isEmpty(),"更换物品后旧选择失效");
            GhostFormInteractions.interact(player,hand,null,pos);
            menu=GhostFormInteractions.pendingMenu(player);
            GhostFormInteractions.select(player,menu.token(),menu.actions().indexOf("insert"));
            t.assertTrue(player.getMainHandItem().isEmpty() && !host.suppression(stone.id()).canRunRules(),"仅执行所选钉入");
            player.setItemInHand(hand,nail.stack());
            GhostFormInteractions.select(player,menu.token(),menu.actions().indexOf("insert"));
            t.assertTrue(!player.getMainHandItem().isEmpty() && GhostFormInteractions.pendingMenu(player)==null,"不可重放");
        } finally {
            level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
        }
        t.succeed();
    }
}
