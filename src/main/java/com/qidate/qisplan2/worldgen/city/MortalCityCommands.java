package com.qidate.qisplan2.worldgen.city;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.qidate.qisplan2.core.ModDimensions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import com.mojang.brigadier.arguments.StringArgumentType;

/** 只读城市查询与破坏性重置分开授权，查询继承根命令权限，重置额外要求管理员权限。 */
public final class MortalCityCommands {
    private MortalCityCommands() {}
    public static void register(LiteralArgumentBuilder<CommandSourceStack> root){
        root.then(Commands.literal("city")
                .then(Commands.literal("locate").then(Commands.argument("building",StringArgumentType.string()).executes(c->locate(c.getSource(),StringArgumentType.getString(c,"building")))))
                .then(Commands.literal("info").executes(c->info(c.getSource(),false)))
                .then(Commands.literal("nearest").executes(c->info(c.getSource(),true))));
    }
    /** 按模板短名或完整资源 ID 查找最近城市内的规划建筑。 */
    private static int locate(CommandSourceStack source,String building){
        if(!source.getLevel().dimension().equals(ModDimensions.MORTAL_CITY)
                || !(source.getLevel().getChunkSource().getGenerator() instanceof MortalCityGenerator generator)){
            source.sendFailure(Component.translatable("command.qisplan2.city.wrong_dimension"));return 0;
        }
        var pos=generator.locateBuilding(source.getLevel(),building,(int)Math.floor(source.getPosition().x),(int)Math.floor(source.getPosition().z));
        if(pos==null){source.sendFailure(Component.translatable("command.qisplan2.city.locate_missing",building));return 0;}
        source.sendSuccess(()->Component.translatable("command.qisplan2.city.located",building,pos.getX(),pos.getY(),pos.getZ()),false);
        return 1;
    }
    /** 同一城市在任何区块都有相同 ID；野外不冒充最近城市的行政范围。 */
    private static int info(CommandSourceStack source,boolean nearest){
        if(!source.getLevel().dimension().equals(ModDimensions.MORTAL_CITY)){
            source.sendFailure(Component.translatable("command.qisplan2.city.wrong_dimension"));return 0;
        }
        int x=(int)Math.floor(source.getPosition().x),z=(int)Math.floor(source.getPosition().z);
        long seed=source.getLevel().getSeed();var city=nearest?MortalCityAtlas.nearest(seed,x,z):MortalCityAtlas.at(seed,x,z);
        if(city==null){source.sendSuccess(()->Component.translatable("command.qisplan2.city.wilderness"),false);return 1;}
        try{
            var name = MortalCityNames.get(source.getServer().getResourceManager(),city);
            source.sendSuccess(()->Component.translatable("command.qisplan2.city.name",name.text("zh_cn"),name.text("en_us")),false);
            source.sendSuccess(()->Component.translatable("command.qisplan2.city.identity",city.id(),city.x(),city.z()),false);
            source.sendSuccess(()->Component.translatable("command.qisplan2.city.extent",city.radius()*2,city.radius()*2/16.0,
                    (int)Math.hypot(x-city.x(),z-city.z())),false);
            source.sendSuccess(()->Component.translatable("command.qisplan2.city.shape",
                    Component.translatable("command.qisplan2.city.shape."+city.shape().name().toLowerCase(java.util.Locale.ROOT))),false);
            var links = MortalCityAtlas.neighbors(seed,city).stream().map(MortalCityAtlas.City::id).toList();
            source.sendSuccess(()->Component.translatable("command.qisplan2.city.connections",
                    String.join(" / ",links)),false);
            return 1;
        }catch(IOException|RuntimeException error){source.sendFailure(Component.translatable("command.qisplan2.city.names_error",error.getMessage()==null?error.getClass().getSimpleName():error.getMessage()));return 0;}
    }
}
