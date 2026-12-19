package com.qidate.qisplan2.core;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.Locale;

public class QisConfig {

    public static final ModConfigSpec SERVER_SPEC;
    public static final ModConfigSpec.BooleanValue UNLIMITED_STRUCTURE_SIZE;
    public static final ModConfigSpec.IntValue PAINTING_CAPTURE_BUDGET_MS;
    static {
        ModConfigSpec.Builder server = new ModConfigSpec.Builder();
        UNLIMITED_STRUCTURE_SIZE = server.translation("qisplan2.configuration.unlimitedStructureSize").define("unlimitedStructureSize", false);
        PAINTING_CAPTURE_BUDGET_MS = server
                .comment("现实入画每 tick 的搬运时间预算（毫秒）。数值越大搬运越快，服务器负载也会提高。")
                .translation("qisplan2.configuration.paintingCaptureBudgetMs")
                .defineInRange("paintingCaptureBudgetMs", 8, 1, 30);
        SERVER_SPEC = server.build();
    }
    public static final ModConfigSpec CLIENT_SPEC;
    public static final ClientConfig CLIENT;

    static {

        ModConfigSpec.Builder builder =
                new ModConfigSpec.Builder();

        CLIENT =
                new ClientConfig(builder);

        CLIENT_SPEC =
                builder.build();
    }

    public static class ClientConfig {

        public final ModConfigSpec.ConfigValue<String> API_KEY;
        public final ModConfigSpec.ConfigValue<String> MODEL_NAME;

        /**
         * 使用纯白人体图
         */
        public final ModConfigSpec.BooleanValue WHITE_BODY_TEXTURE;

        /** 客户端自行选择鬼域表现，不影响服务端规则和其他玩家。 */
        public final ModConfigSpec.BooleanValue LIGHTWEIGHT_DOMAIN_RENDERING;

        /** 配置构建早于图形上下文。安卓启动器常报告 Linux，因此同时检查运行环境与游戏路径。 */
        private static boolean isAndroidRuntime() {
            if (System.getenv("ANDROID_ROOT") != null || System.getenv("ANDROID_DATA") != null
                    || System.getenv("POJAV_RENDERER") != null) return true;
            for (String key : new String[]{"os.name", "java.runtime.name", "java.vm.name",
                    "java.home", "user.dir", "java.library.path", "minecraft.launcher.brand"}) {
                String value = System.getProperty(key, "").toLowerCase(Locale.ROOT);
                if (value.contains("android") || value.contains("dalvik") || value.contains("pojav")
                        || value.contains("/storage/emulated/") || value.contains("/data/user/")
                        || value.contains("/data/data/") || value.contains("/sdcard/")) return true;
            }
            return false;
        }

        /** 自身鬼域环境效果的不透明度百分比，仅影响本地显示。 */
        public final ModConfigSpec.IntValue OWN_DOMAIN_VISIBILITY;

        ClientConfig(
                ModConfigSpec.Builder builder
        ) {

            builder.push("client");

            API_KEY =
                    builder
                            .comment("你的大模型API密钥")
                            .define("apiKey", "");

            MODEL_NAME =
                    builder
                            .comment("选择要使用的大模型")
                            .define("modelName", "deepseek-v4-flash");

            WHITE_BODY_TEXTURE =
                    builder
                            .comment(
                                    "使用纯白人体图（适合不希望看到器官细节的玩家）"
                            )
                            .define(
                                    "whiteBodyTexture",
                                    false
                            );

            // 安卓单独保存首选项，避免旧版自动写入的 false 阻止首次启用。
            // 两个平台使用同一个设置界面，后续启动尊重玩家手动保存的值。
            boolean mobile = isAndroidRuntime();
            LIGHTWEIGHT_DOMAIN_RENDERING = builder
                    .comment("使用轻量级鬼域渲染，简化鬼雾并以球形染色替代体积火幕")
                    .translation("qisplan2.configuration.lightweightDomainRendering")
                    .define(mobile ? "lightweightDomainRenderingAndroid" : "lightweightDomainRendering", mobile);

            OWN_DOMAIN_VISIBILITY = builder
                    .comment("自身鬼域的环境效果可见度（0 到 100），不影响其他来源或实际能力")
                    .translation("qisplan2.configuration.ownDomainVisibility")
                    .defineInRange("ownDomainVisibility", 100, 0, 100);

            builder.pop();
        }
    }
}