package com.qidate.qisplan2.ghost.module.domain;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;

import com.qidate.qisplan2.ghost.module.GhostModuleContext;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityParameters;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** 可在没有可展开鬼域时使用的目录控件。客户端只提交稳定编号，服务端重新校验授权。 */
public interface GhostDirectory {
    record Row(String key,String name){
        // 目录、画册和题名沿用原字符串协议。用户名称不允许控制字符，因而不能冒充翻译键。
        private static final String TRANSLATION = "\001";
        public static String translated(String key) {
            if (key.length() > 31) throw new IllegalArgumentException("Directory translation key too long: " + key);
            return TRANSLATION + key;
        }
        public static Component label(String name) {
            return name.startsWith(TRANSLATION) ? Component.translatable(name.substring(1)) : Component.literal(name);
        }
    }
    /** 能力可为本次操作给出更具体的失败原因。语言键由服务端决定。 */
    final class Input implements GhostAbilityParameters {
        private final String key,text;
        private String error;
        public Input(String key,String text){this.key=key;this.text=text;}
        public String key(){return key;}
        public String text(){return text;}
        public String error(){return error;}
        public boolean fail(String message){error=message;return false;}
    }
    List<Row> rows(GhostModuleContext context);
    List<ResourceLocation> actions(GhostModuleData.Entry entry);
    /** 轮盘和快捷键需要先进入目录补全参数或确认的操作。 */
    default boolean needsInput(ResourceLocation action){return confirm(action);}
    default boolean confirm(ResourceLocation action){return false;}
}
