package com.qidate.qisplan2.worldgen.city;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.core.ModDimensions;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;

/** 测试用整维度重置。删除只发生在下一次启动、维度尚未打开之前。 */
@EventBusSubscriber(modid = QisPlan2.MODID)
public final class MortalCityReset {
    private static final String MARKER="qisplan2-mortal-city-reset.pending";
    private MortalCityReset(){}

    /** 操作需要管理员权限；第一层明确说明破坏范围和停服行为。 */
    public static void register(LiteralArgumentBuilder<CommandSourceStack> root){
        root.then(Commands.literal("city")
                .then(Commands.literal("reset").requires(s->s.hasPermission(4)).executes(c->{
                    c.getSource().sendSuccess(()->Component.translatable("command.qisplan2.city.reset.warning"),false);return 1;
                }).then(Commands.literal("confirm").requires(s->s.hasPermission(4)).executes(c->request(c.getSource())))));
    }

    /** 先验证路径与写入重置标记，再正常停服；不在运行中的维度上删除文件。 */
    private static int request(CommandSourceStack source){
        var server=source.getServer();
        try{
            Path root=server.getWorldPath(LevelResource.ROOT).toRealPath();
            checkedDirectory(root);
            Files.writeString(root.resolve(MARKER),"the_mortal_city\n",StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,LinkOption.NOFOLLOW_LINKS);
        }catch(IOException error){
            QisPlan2.LOGGER.error("Cannot schedule Mortal City reset",error);
            source.sendFailure(Component.translatable("command.qisplan2.city.reset.failed",error.getMessage()));return 0;
        }
        // 在线玩家先离开即将清空的维度，其新位置由正常关服保存。
        for(var player:List.copyOf(server.getPlayerList().getPlayers())){
            player.sendSystemMessage(Component.translatable("command.qisplan2.city.reset.scheduled"));
            if(player.level().dimension().equals(ModDimensions.MORTAL_CITY)){
                if(player.isPassenger())player.stopRiding();
                var spawn=server.overworld().getSharedSpawnPos();
                player.changeDimension(new DimensionTransition(server.overworld(),Vec3.atBottomCenterOf(spawn),
                        Vec3.ZERO,server.overworld().getSharedSpawnAngle(),0,DimensionTransition.DO_NOTHING));
            }
        }
        QisPlan2.LOGGER.warn("Mortal City reset scheduled; stopping server. Dimension data will be deleted before next world load.");
        server.halt(false);
        return 1;
    }

    /** 维度打开前清空区块、实体、POI 和维度自身数据；失败保留标记并阻止半重置世界加载。 */
    @SubscribeEvent
    public static void beforeStart(ServerAboutToStartEvent event){
        MinecraftServer server=event.getServer();
        try {
            Path root=server.getWorldPath(LevelResource.ROOT).toRealPath();
            resetPending(root);
        } catch (IOException error) {
            throw new IllegalStateException("Mortal City reset failed; pending marker retained. Check filesystem permissions before retrying.",error);
        }
    }

    /** 独立文件操作入口，仅供启动钩子调用；便于在临时目录验证删除边界。 */
    static void resetPending(Path root)throws IOException{
        root = root.toRealPath();
            Path marker = root.resolve(MARKER);
            if (!Files.exists(marker, LinkOption.NOFOLLOW_LINKS))return;
            Path directory=checkedDirectory(root);
            if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS))
                Files.walkFileTree(directory, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file,BasicFileAttributes attrs) throws IOException{
                        Files.delete(file);
                        return FileVisitResult.CONTINUE;
                    }
                    @Override
                    public FileVisitResult postVisitDirectory(Path dir,IOException error) throws IOException{
                        if (error != null)
                            throw error;Files.delete(dir);return FileVisitResult.CONTINUE;
                    }
                }
            );
            Files.delete(marker);
            QisPlan2.LOGGER.info("Deleted Mortal City dimension data: {}",directory);
    }

    /** 路径固定在当前存档内；拒绝沿父目录链接进入其他存档或任意外部位置。 */
    private static Path checkedDirectory(Path root) throws IOException {
        Path target = root.resolve("dimensions").resolve("qisplan2").resolve("the_mortal_city").normalize();
        if (!target.startsWith(root) || target.equals(root)) throw new IOException("Invalid dimension reset path");
        for (Path current = target; !current.equals(root); current = current.getParent())
            if (Files.isSymbolicLink(current) || (Files.exists(current, LinkOption.NOFOLLOW_LINKS) && !current.toRealPath().equals(current)))
                throw new IOException("Refusing linked dimension reset path: " + current);
        return target;
    }
}
