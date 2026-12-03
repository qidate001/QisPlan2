package com.qidate.qisplan2.worldgen.city;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.Comparator;

/** 删除测试只能在自身创建的临时存档树中运行。 */
public final class MortalCityResetTest {
    private MortalCityResetTest(){}
    /** 覆盖无标记不删除、完整清除指定维度、其他存档数据保留和重复启动幂等。 */
    public static void run(){
        Path root=null;
        try{
            root=Files.createTempDirectory("qis-city-reset-test-").toRealPath();
            Path city=root.resolve("dimensions/qisplan2/the_mortal_city");
            for(String folder:new String[]{"region","entities","poi","data"}){
                Files.createDirectories(city.resolve(folder));Files.writeString(city.resolve(folder).resolve("test.dat"),"city");
            }
            Path other=root.resolve("dimensions/qisplan2/partition/keep.dat");
            Files.createDirectories(other.getParent());Files.writeString(other,"keep");
            Path player=root.resolve("playerdata/player.dat");Files.createDirectories(player.getParent());Files.writeString(player,"player");
            MortalCityReset.resetPending(root);
            if(!Files.exists(city))throw new AssertionError("Reset without marker deleted data");
            Path marker=root.resolve("qisplan2-mortal-city-reset.pending");Files.writeString(marker,"test");
            MortalCityReset.resetPending(root);
            if(Files.exists(city)||Files.exists(marker))throw new AssertionError("Reset left dimension files or marker");
            if(!Files.readString(other).equals("keep")||!Files.readString(player).equals("player"))throw new AssertionError("Reset affected unrelated data");
            MortalCityReset.resetPending(root);
            System.out.println("Mortal City reset boundary, marker and idempotence checks passed");
        }catch(IOException error){throw new AssertionError(error);}
        finally{
            if(root!=null)try(var paths=Files.walk(root)){
                // root 直接来自 createTempDirectory，不接受用户或世界目录输入；不跟随链接。
                for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(path);
            }catch(IOException error){throw new AssertionError("Cannot clean temporary reset test",error);}
        }
    }
}
