package com.qidate.qisplan2;

import com.qidate.qisplan2.block.entity.ModularGhostBlockEntity;
import com.qidate.qisplan2.core.ModItems;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.ghost.module.GhostControl;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.host.GhostBodies;
import com.qidate.qisplan2.ghost.module.host.GhostBodyGoals;
import com.qidate.qisplan2.ghost.module.host.GhostWorldAdapters;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import net.minecraft.world.InteractionHand;
import com.qidate.qisplan2.ghost.module.host.GhostBodies.Medium;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingService;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;

/** 在隔离世界检验实际生成与撤回，覆盖三种身体的全部有向转换。 */
@GameTestHolder("qisplan2")
@PrefixGameTestTemplate(false)
public final class GhostBodyGameTest {
    @GameTest(template="body_test")
    public static void roundtrip(GameTestHelper t) {
        var level=t.getLevel();
        var pos=t.absolutePos(new BlockPos(4,2,4));
        var dest=pos.south(3);
        var north=Direction.NORTH;
        var piano=GhostPreset.GHOST_PIANO.id();
        var book=GhostPreset.GHOST_BOOK.id();
        var data=new CompoundTag();
        data.putString("custom","preserved");
        var entries=List.of(new GhostModuleData.Entry(piano,100,10,true,false,data),
                new GhostModuleData.Entry(book,60,80,false,true,new CompoundTag()));
        var stack=GhostPreset.GHOST_PIANO.stack(entries);
        stack.set(DataComponents.CUSTOM_NAME,Component.literal("test-body"));
        var drop=new ItemEntity(level,pos.getX()+.5,pos.getY(),pos.getZ()+.5,stack.copy());
        t.assertTrue(level.addFreshEntity(drop),"生成物品");
        var item=new GhostItemModuleHost(drop.getItem(),drop);
        t.assertTrue(book.equals(item.control().module()),"按实际强度而非本质强度主导");
        t.assertTrue(GhostControl.input(item,piano)==0 && GhostControl.input(item,book)==1,"身体只接受主导者行动");
        t.assertTrue(!drop.hurt(level.damageSources().inFire(),20),"掉落物不受火焰伤害");
        level.setBlockAndUpdate(dest.east(),Blocks.STONE.defaultBlockState());
        t.assertTrue(!GhostBodies.convert(item,Medium.BLOCK,dest,north) && drop.isAlive()
                && level.isEmptyBlock(dest),"副格被占用时保留原身体");
        level.removeBlock(dest.east(),false);
        t.assertTrue(GhostBodies.convert(item,Medium.BLOCK,dest,north) && drop.isRemoved(),"物品转方块");
        var block=(ModularGhostBlockEntity)GhostBlockHosts.find(level,dest.east());
        t.assertTrue(block.getBlockPos().equals(dest) && ItemStack.matches(stack,block.toItem()),"双格数据一致");
        t.assertTrue(GhostBodies.convert(block,Medium.ENTITY,pos,north)
                && level.isEmptyBlock(dest) && level.isEmptyBlock(dest.east()),"整具方块身体转实体");
        var ghost=level.getEntitiesOfClass(ModularGhostEntity.class,new AABB(pos)).getFirst();
        t.assertTrue(ItemStack.matches(stack,ghost.toItem()) && ghost.getGhostId().equals(book),"实体承接全量数据");
        ghost.setRevival(piano,90);
        t.assertTrue(ghost.getGhostId().equals(piano),"复苏变化后重新裁决主导权");
        ghost.setRevival(piano,10);
        t.assertTrue(GhostBodies.convert(ghost,Medium.ITEM,dest,north) && ghost.isRemoved(),"实体转物品");
        drop=level.getEntitiesOfClass(ItemEntity.class,new AABB(dest)).getFirst();
        t.assertTrue(ItemStack.matches(drop.getItem(),stack),"名称和各模块状态往返");
        item=new GhostItemModuleHost(drop.getItem(),drop);
        t.assertTrue(GhostBodies.convert(item,Medium.ENTITY,pos,north),"物品转实体");
        ghost=level.getEntitiesOfClass(ModularGhostEntity.class,new AABB(pos)).getFirst();
        t.assertTrue(GhostBodies.convert(ghost,Medium.BLOCK,dest,north),"实体转方块");
        block=(ModularGhostBlockEntity)GhostBlockHosts.find(level,dest);
        t.assertTrue(GhostBodies.convert(block,Medium.ITEM,pos,north),"方块转物品");
        drop=level.getEntitiesOfClass(ItemEntity.class,new AABB(pos)).getFirst();
        t.assertTrue(ItemStack.matches(drop.getItem(),stack),"反向循环保留所有数据");
        var sword=new GhostItemModuleHost(new ItemStack(ModItems.GHOST_BLANK_SWORD.get()));
        t.assertTrue(sword.hostKind()==GhostControl.Kind.CONTAINER && GhostBodies.medium(sword)==null,"白板剑仅为容器");
        t.succeed();
    }

    @GameTest(template="body_test")
    public static void movement(GameTestHelper t) {
        var level=t.getLevel();
        var pos=t.absolutePos(new BlockPos(5,2,5));
        var first=GhostPreset.GHOST_PIANO.id();
        var second=GhostPreset.GHOST_BOOK.id();
        var entries=List.of(new GhostModuleData.Entry(first,120,80,new CompoundTag()),
                new GhostModuleData.Entry(second,20,40,new CompoundTag()));
        var stack=GhostPreset.GHOST_PIANO.stack(entries);
        var drop=new ItemEntity(level,pos.getX(),pos.getY(),pos.getZ(),stack);
        t.assertTrue(level.addFreshEntity(drop),"生成移动测试身体");
        var item=new GhostItemModuleHost(drop.getItem(),drop);
        t.assertTrue(GhostBodies.convert(item,Medium.BLOCK,pos,Direction.NORTH),"放置双格身体");
        var block=(ModularGhostBlockEntity)GhostBlockHosts.find(level,pos);
        block.moduleWorld(second).actor().walkTo(pos.getX()+2,pos.getY(),pos.getZ(),1);
        block.moduleWorld(first).actor().walkTo(pos.getX()+2,pos.getY(),pos.getZ(),1);
        GhostBodyGoals.tick(block);
        t.assertTrue(level.isEmptyBlock(pos) && level.isEmptyBlock(pos.east()),"移动后主副格必须均消失");
        var ghosts=level.getEntitiesOfClass(ModularGhostEntity.class,new AABB(pos).inflate(3));
        t.assertTrue(ghosts.size()==1 && ghosts.getFirst().getModules().equals(entries),"整具身体带走所有模块");
        var ghost=ghosts.getFirst();
        var command=level.getServer().createCommandSourceStack().withLevel(level).withSuppressedOutput();
        level.getServer().getCommands().performPrefixedCommand(command,"qisplan2 body entity "+ghost.getUUID()+" to item");
        t.assertTrue(ghost.isRemoved() && level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(3)).size()==1,
                "控制台单目标换形命令");
        t.succeed();
    }

    /** 使用真实的玩家适配器检查寄居、持有与夺权是三件独立的事。 */
    @GameTest(template="body_test")
    public static void playerControl(GameTestHelper t) {
        var level=t.getLevel();
        var pos=t.absolutePos(new BlockPos(5,2,5));
        // 原版模拟登录没有协商模组网络通道，使用 NeoForge 的无客户端玩家测试身体逻辑。
        var player=net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"BodyTest"));
        player.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
        level.addNewPlayer(player);
        try {
            t.assertTrue(player.isAddedToLevel(),"持有者在测试世界中");
            var playerHost=new PlayerGhostModuleHost(player);
            var id=GhostPreset.GHOST_BOOK.id();
            var entry=new GhostModuleData.Entry(id,80,92,new CompoundTag());
            t.assertTrue(playerHost.possess(entry,false),"玩家承载");
            t.assertTrue(GhostBodies.medium(playerHost)==null && !playerHost.control().moduleLed()
                    && GhostControl.input(playerHost,id)>0 && GhostControl.input(playerHost,id)<1,"玩家争夺阶段");
            var actor = playerHost.moduleWorld(id).actor();
            t.assertTrue(actor != null && actor.findTarget(player.getUUID()) == null
                    && !actor.nearbyPlayers(32).contains(player),"不能通过目标接口反查玩家身体");
            var candidates = actor.livingTargets(player.getBoundingBox().inflate(2), candidate -> {
                t.assertTrue(candidate != player,"筛选回调前排除宿主");
                return true;
            });
            t.assertTrue(!candidates.contains(player),"自身不能成为猎杀目标");
            playerHost.setRevival(id,96);
            t.assertTrue(!playerHost.control().moduleLed(),"空闲时仍由玩家主导");
            GhostWorldAdapters.ruleWorld(playerHost,id).immobilizeSource();
            GhostBodyGoals.tick(playerHost);
            t.assertTrue(playerHost.control().moduleLed() && playerHost.hostKind()==GhostControl.Kind.PLAYER
                    && id.equals(playerHost.control().module()),"实际动作期间模块接管玩家");
            var stack=GhostPreset.GHOST_BOOK.stack(List.of(entry));
            player.setItemInHand(InteractionHand.MAIN_HAND,stack);
            player.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(ModItems.GHOST_BLANK_SWORD.get()));
            var held=new GhostItemModuleHost(stack,player);
            t.assertTrue(!GhostWorldAdapters.ruleWorld(held,id).canMove(),"物品不能移动持有人");
            t.assertTrue(GhostBodies.convert(held,Medium.ENTITY,pos.south(2),Direction.NORTH),"手持物品转实体");
            t.assertTrue(player.getMainHandItem().isEmpty() && player.getOffhandItem().is(ModItems.GHOST_BLANK_SWORD.get())
                    && playerHost.hasModule(id) && player.isAlive(),"只移除源物品，不移走体内同名模块");
        } finally {
            level.removePlayerImmediately(player,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        }
        t.succeed();
    }

    @GameTest(template="body_test")
    public static void droppedBody(GameTestHelper t) {
        var level=t.getLevel();
        var pos=t.absolutePos(new BlockPos(4,2,4));
        var id=GhostPreset.GHOST_BOOK.id();
        var entry=new GhostModuleData.Entry(id,80,50,new CompoundTag());
        var stack=GhostPreset.GHOST_BOOK.stack(List.of(entry));
        var drop=new ItemEntity(level,pos.getX()+.5,pos.getY(),pos.getZ()+.5,stack);
        t.assertTrue(level.addFreshEntity(drop),"生成掉落身体");
        var item=new GhostItemModuleHost(drop.getItem(),drop);
        item.moduleWorld(id).actor().walkTo(pos.getX()+2,pos.getY(),pos.getZ(),1);
        drop.tick();
        var bodies=level.getEntitiesOfClass(ModularGhostEntity.class,new AABB(pos).inflate(3));
        t.assertTrue(drop.isRemoved() && bodies.size()==1 && bodies.getFirst().hasModule(id),"掉落身体按移动意图转换");
        t.succeed();
    }

    @GameTest(template="body_test")
    public static void mounted(GameTestHelper t) {
        var level=t.getLevel();
        var pos=t.absolutePos(new BlockPos(5,3,5));
        var stack=PaintingService.item("city",43,true,false);
        var wall=PaintingService.frame(level,pos,Direction.EAST,stack);
        t.assertTrue(level.addFreshEntity(wall),"挂画");
        var saved=wall.saveWithoutId(new CompoundTag());
        var copy=new ModularGhostEntity(com.qidate.qisplan2.core.ModEntities.MODULAR_GHOST.get(),level);
        copy.load(saved);
        t.assertTrue(PaintingService.isFrame(copy) && wall.wall().equals(copy.wall())
                && ItemStack.matches(stack,copy.toItem()) && copy.getDirection()==Direction.EAST,"挂画保存和收回");
        // 旧存档的画幅与物品快照仍能迁入通用身体，并保留父类的实时模块数据。
        saved.remove("WallMount");
        saved.put("PaintingStack",saved.getCompound("BodyItem"));
        saved.remove("BodyItem");
        saved.putString("Painting",wall.wall().variant().toString());
        saved.putString("Facing","east");
        var old = new ModularGhostEntity(com.qidate.qisplan2.core.ModEntities.MODULAR_GHOST.get(),level);
        old.load(saved);
        t.assertTrue(wall.wall().equals(old.wall()) && ItemStack.matches(stack,old.toItem()),"旧挂画恢复");
        wall.discard();
        t.succeed();
    }
}
