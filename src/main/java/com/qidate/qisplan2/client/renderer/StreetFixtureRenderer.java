package com.qidate.qisplan2.client.renderer;

import com.qidate.qisplan2.block.StreetFixture;
import com.qidate.qisplan2.block.entity.StreetFixtureBlockEntity;
import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.item.StreetFixtureItem;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;
import software.bernie.geckolib.renderer.GeoItemRenderer;

@EventBusSubscriber(modid="qisplan2",value=Dist.CLIENT)
public final class StreetFixtureRenderer extends GeoBlockRenderer<StreetFixtureBlockEntity> {
    private final StreetFixture kind;

    public StreetFixtureRenderer(StreetFixture kind){
        super(new Model<>(kind));
        this.kind=kind;
        withScale(kind.widthScale,kind.heightScale);
    }

    @Override public AABB getRenderBoundingBox(StreetFixtureBlockEntity block){
        var pos=block.getBlockPos();
        return switch(kind){
            case PORT_BILLBOARD -> new AABB(pos).inflate(5,0,5).expandTowards(0,9,0);
            case SINGLE_ARM_STREETLIGHT -> new AABB(pos).inflate(3,0,3).expandTowards(0,9,0);
            default -> new AABB(pos).inflate(1,0,1).expandTowards(0,3,0);
        };
    }

    @SubscribeEvent public static void extensions(RegisterClientExtensionsEvent event){
        ModBlocks.FIXTURE_ITEMS.forEach((kind,item)->event.registerItem(new IClientItemExtensions(){
            private final GeoItemRenderer<StreetFixtureItem> renderer=new GeoItemRenderer<>(new Model<>(kind));
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){return renderer;}
        },item.get()));
    }

    private static final class Model<T extends GeoAnimatable> extends GeoModel<T> {
        private final ResourceLocation geo,texture;
        private static final ResourceLocation ANIMATION=ResourceLocation.parse("qisplan2:animations/street_fixture.animation.json");
        Model(StreetFixture kind){
            geo=ResourceLocation.parse("qisplan2:geo/block/"+kind.id+".geo.json");
            texture=ResourceLocation.parse("qisplan2:textures/block/"+kind.id+".png");
        }
        @Override public ResourceLocation getModelResource(T object){return geo;}
        @Override public ResourceLocation getTextureResource(T object){return texture;}
        @Override public ResourceLocation getAnimationResource(T object){return ANIMATION;}
    }
}
