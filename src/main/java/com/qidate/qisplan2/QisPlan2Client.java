package com.qidate.qisplan2;
import com.qidate.qisplan2.client.renderer.PaperAshRenderer;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModuleDomain.PaperAsh;
import com.qidate.qisplan2.ghost.module.domain.DimensionVisual;
import com.qidate.qisplan2.ghost.domain.client.renderer.DimensionVisualAdapter;

import com.qidate.qisplan2.client.renderer.CityNpcRenderer;
import com.qidate.qisplan2.client.renderer.AnimatedModularGhostRenderer;

import com.qidate.qisplan2.ghost.domain.client.renderer.GhostDomainClientEffects;
import com.qidate.qisplan2.ghost.domain.client.renderer.StandardDomainShaderAdapter;
import com.qidate.qisplan2.ghost.domain.client.renderer.DomainAtmosphereAdapter;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainVisualEffect;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainShaderEffect;
import com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostUmbrellaModuleDomain.GhostRainEffect;

import com.qidate.qisplan2.client.BlackRainParticle;
import com.qidate.qisplan2.client.DomainFlameParticle;
import com.qidate.qisplan2.client.GhostUmbrellaClient;
import com.qidate.qisplan2.entity.ModularGhostRenderer;
import com.qidate.qisplan2.entity.painting.GhostPaintingRenderer;
import com.qidate.qisplan2.ghost.domain.client.ClientGhostDomainEvents;
import com.qidate.qisplan2.ghost.domain.client.ClientGhostDomainManager;
import com.qidate.qisplan2.client.key.ClientKeyHandler;
import com.qidate.qisplan2.client.screen.GhostStoveScreen;
import com.qidate.qisplan2.client.GhostRainClient;
import com.qidate.qisplan2.client.renderer.*;
import com.qidate.qisplan2.core.*;
import com.qidate.qisplan2.client.hud.DeathCurseHudOverlay;

import com.qidate.qisplan2.ghost.isolation.client.ClientGhostIsolationChunkHandler;
import com.qidate.qisplan2.ghost.isolation.client.ClientGhostIsolationEvents;
import com.qidate.qisplan2.client.renderer.GhostTextBlockRenderer;
import com.qidate.qisplan2.client.renderer.GhostPorcelainRenderer;
import com.qidate.qisplan2.client.renderer.MonitoringPoleRenderer;
import com.qidate.qisplan2.client.renderer.StreetFixtureRenderer;
import com.qidate.qisplan2.ghost.tombstone.client.GhostTombstoneTextLayout;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.api.distmarker.Dist;

import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;

import static com.qidate.qisplan2.QisPlan2.MODID;

@Mod(value = MODID, dist = Dist.CLIENT)
public class QisPlan2Client {

    public QisPlan2Client(
            IEventBus modEventBus,
            ModContainer modContainer
    ) {

        modEventBus.addListener(TitleCard::registerShader);
        modEventBus.addListener(PaintingTransition::registerShader);

        // 注册配置界面工厂
        modContainer.registerExtensionPoint(
                IConfigScreenFactory.class,
                (mc, parent) ->
                        new ConfigurationScreen(
                                modContainer,
                                parent
                        )
        );

        // 注册 老材质 材质包
        modEventBus.addListener(QisPlan2Client::addPackFinders);

        // 注册 必死诅咒之剑 HUD
        modEventBus.addListener(DeathCurseHudOverlay::registerDeathCurseLayer);

        // 注册 GUI
        modEventBus.addListener(QisPlan2Client::registerMenuScreens);

        // 注册 Layer
        modEventBus.addListener(QisPlan2Client::registerLayerDefinitions);

        // 注册 Renderer
        modEventBus.addListener(QisPlan2Client::registerEntityRenderers);

        // 鬼湖水
        modEventBus.addListener(QisPlan2Client::registerFluidClientExtensions);

        // 鬼雨伞
        modEventBus.register(GhostUmbrellaClient.class);

        // 鬼黑雨
        modEventBus.addListener(QisPlan2Client::registerParticleProviders);

        // 注册客户端效果实现，不注册具体鬼域；模块通过效果列表选择这些实现。
        GhostDomainClientEffects.register(GhostDomainShaderEffect.class, new StandardDomainShaderAdapter());
        GhostDomainClientEffects.register(GhostDomainAtmosphere.class, (module,color)->{});
        GhostDomainClientEffects.register(DimensionVisual.class,new DimensionVisualAdapter());
        GhostDomainClientEffects.register(GhostDomainVisualEffect.class,new DomainAtmosphereAdapter());
        GhostDomainClientEffects.register(GhostRainEffect.class, GhostRainClient::install);
        GhostDomainClientEffects.register(PaperAsh.class, PaperAshRenderer::install);

        // 注册按键
        modEventBus.addListener(ClientKeyHandler::registerKeyMappings);

        // 按键按键监听
        NeoForge.EVENT_BUS.addListener(ClientKeyHandler::clientTick);
        NeoForge.EVENT_BUS.addListener(com.qidate.qisplan2.client.hud.GhostDebugHud::render);

        // 鬼域客户端平滑移动
        NeoForge.EVENT_BUS.addListener(ClientGhostDomainManager::tick);

        // 鬼域客户端退出清理
        NeoForge.EVENT_BUS.register(ClientGhostDomainEvents.class);

        // 区块加载 灵异隔离 GPU 数据重载
        NeoForge.EVENT_BUS.register(ClientGhostIsolationChunkHandler.class);
        NeoForge.EVENT_BUS.register(ClientGhostIsolationEvents.class);

        // 鬼域效果注册
        GhostDomainClientEffects.installModules();


    }

    private static void addPackFinders(AddPackFindersEvent event) {
        // 只注册客户端资源包（resource pack），而非数据包（data pack）
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }

        event.addPackFinders(
                ResourceLocation.fromNamespaceAndPath(MODID, "resourcepacks/qisplan2_old_assets"), // 指向 resourcepacks 文件夹内的路径
                PackType.CLIENT_RESOURCES,
                Component.literal("齐计划2 老材质替换包"), // 在资源包列表中显示的名称
                PackSource.BUILT_IN,                         // 标记为内置包
                false,                                       // false = 默认禁用，玩家可自行启用
                Pack.Position.TOP                            // 加载优先级，TOP 表示覆盖在默认模组资源之上
        );
    }

    private static void registerParticleProviders(
            RegisterParticleProvidersEvent event
    ) {
        event.registerSpriteSet(ModParticles.DOMAIN_FLAME.get(),DomainFlameParticle.Provider::new);
        event.registerSpriteSet(
                ModParticles.BLACK_RAIN.get(),
                BlackRainParticle.Provider::new
        );
    }

    /**
     * 注册实体模型 Layer
     */
    private static void registerLayerDefinitions(
            EntityRenderersEvent.RegisterLayerDefinitions event
    ) {


    }

    private static void registerFluidClientExtensions(
            RegisterClientExtensionsEvent event
    ) {

        /*
         * ============================================================
         * 鬼湖水
         * ============================================================
         */

        event.registerFluidType(
                new IClientFluidTypeExtensions() {

                    private static final ResourceLocation STILL =
                            ResourceLocation.fromNamespaceAndPath(
                                    MODID,
                                    "block/ghost_lake_water_still"
                            );

                    private static final ResourceLocation FLOWING =
                            ResourceLocation.fromNamespaceAndPath(
                                    MODID,
                                    "block/ghost_lake_water_flowing"
                            );

                    @Override
                    public ResourceLocation getStillTexture() {
                        return STILL;
                    }

                    @Override
                    public ResourceLocation getFlowingTexture() {
                        return FLOWING;
                    }

                    @Override
                    public int getTintColor() {
                        return 0xFFFFFFFF;
                    }
                },
                ModFluids.GHOST_LAKE_WATER_TYPE.get()
        );


        /*
         * ============================================================
         * 鬼血
         * ============================================================
         */

        event.registerFluidType(
                new IClientFluidTypeExtensions() {

                    private static final ResourceLocation STILL =
                            ResourceLocation.fromNamespaceAndPath(
                                    MODID,
                                    "block/ghost_blood_still"
                            );

                    private static final ResourceLocation FLOWING =
                            ResourceLocation.fromNamespaceAndPath(
                                    MODID,
                                    "block/ghost_blood_flowing"
                            );

                    @Override
                    public ResourceLocation getStillTexture() {
                        return STILL;
                    }

                    @Override
                    public ResourceLocation getFlowingTexture() {
                        return FLOWING;
                    }

                    @Override
                    public int getTintColor() {
                        return 0xFFFFFFFF;
                    }
                },
                ModFluids.GHOST_BLOOD_TYPE.get()
        );
    }

    /**
     * 注册 Renderer
     */
    private static void registerEntityRenderers(
            EntityRenderersEvent.RegisterRenderers event
    ) {
        // 独特外观宿主复用模块实体渲染基类。
        event.registerEntityRenderer(ModEntities.NPC.get(), CityNpcRenderer::new);
        event.registerEntityRenderer(ModEntities.CALLING_GHOST.get(),AnimatedModularGhostRenderer::new);
        event.registerEntityRenderer(ModEntities.KNOCKING_GHOST.get(),AnimatedModularGhostRenderer::new);

        // 通用模块化厉鬼
        event.registerEntityRenderer(
                ModEntities.MODULAR_GHOST.get(),
                ModularGhostRenderer::new
        );

        // 鬼画
        event.registerEntityRenderer(
                ModEntities.GHOST_PAINTING.get(),
                GhostPaintingRenderer::new
        );

        // 测试实体
        event.registerEntityRenderer(
                ModEntities.TEST_GECKO.get(),
                TestGeckoRenderer::new
        );

        BlockEntityRenderers.register(
                ModBlocks.GHOST_DOOR_PLATE_BLOCK_ENTITY.get(),
                GhostDoorPlateBlockEntityRenderer::new
        );

        BlockEntityRenderers.register(
                ModBlocks.GHOST_TOMBSTONE_BLOCK_ENTITY.get(),
                context -> new GhostTextBlockRenderer<>(context,(text,font)->GhostTombstoneTextLayout.layout(text,font).stream().map(g->new GhostTextBlockRenderer.Glyph(g.text(),g.x(),g.y(),g.rotation(),g.scale())).toList())
        );
        ModBlocks.FIXTURE_ENTITIES.forEach((kind,type)->event.registerBlockEntityRenderer(type.get(),ctx->new StreetFixtureRenderer(kind)));
        event.registerBlockEntityRenderer(ModBlocks.MONITORING_POLE_BLOCK_ENTITY.get(),context -> new MonitoringPoleRenderer());
        event.registerBlockEntityRenderer(ModBlocks.GHOST_PORCELAIN_BLOCK_ENTITY.get(),GhostPorcelainRenderer::new);
    }


    /**
     * 注册GUI
     */
    public static void registerMenuScreens(
            RegisterMenuScreensEvent event
    ) {
        event.register(
                ModMenus.GHOST_STOVE_MENU.get(),
                GhostStoveScreen::new
        );
    }
}
