package com.qidate.qisplan2.item;
import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;

import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.entity.GhostWallMount;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingService;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingWorlds;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariant;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class PaintingItemActions implements ItemShell, GhostWallMount {
    @Override public Layout layout(ItemStack stack, Direction facing) {
        var id = GhostPaintingVariants.of(stack);
        var variant = GhostPaintingVariants.get(id);
        return new Layout(GhostPaintingModule.ID,id,facing,variant.width(),variant.height());
    }

    @Override public void changed(ServerLevel level, ModularGhostEntity host) {
        removed(level,host);
        PaintingService.registerExit(level,host);
    }

    @Override public void removed(ServerLevel level, ModularGhostEntity host) {
        PaintingWorlds.get(level.getServer()).forget(host.getUUID());
    }

    @Override public void writeVariant(ItemStack stack, Layout layout) {
        CustomData.update(DataComponents.CUSTOM_DATA,
                stack, data -> {
                    data.remove("PaintingExit");
                    data.putString(GhostPaintingVariants.TAG,layout.variant().toString());
                });
    }


    /*
     * ========================================
     * 放置结果
     * ========================================
     */

    private enum PlacementResult {

        SUCCESS,

        NOT_WALL,

        WALL_TOO_SMALL,

        SPACE_BLOCKED,

        ENTITY_BLOCKED
    }

    /** 制作、收回的画也能换幅，只调整画框方向，保留绑定和模块数据。 */
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
        if (!player.isShiftKeyDown()) return ItemShell.super.use(level, player, hand);
        var stack=player.getItemInHand(hand);
        if(!level.isClientSide()){
            var current=GhostPaintingVariants.of(stack);
            var next=GhostPaintingVariants.id(GhostPaintingVariants.world(current),!GhostPaintingVariants.vertical(current));
            CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->tag.putString(GhostPaintingVariants.TAG,next.toString()));
            player.displayClientMessage(getName(stack),true);
        }
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide());
    }

    @Override public InteractionResult useOn(UseOnContext context) {

        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }

        Direction face =
                context.getClickedFace();

        ResourceLocation variantId = GhostPaintingVariants.of(context.getItemInHand());
        GhostPaintingVariant variant =
                GhostPaintingVariants.get(
                        variantId
                );

        /*
         * 必须点击墙面。
         */
        if (face.getAxis() == Direction.Axis.Y) {

            sendPlacementMessage(
                    context,
                    PlacementResult.NOT_WALL,
                    variant
            );

            return InteractionResult.FAIL;
        }

        /*
         * 画的中心锚点。
         *
         * 位于墙前一格。
         */
        BlockPos center =
                context.getClickedPos()
                        .relative(face);

//        if (variant.height() % 2 == 0) {
//            center = center.above();
//        }

        PlacementResult result =
                canPlacePainting(
                        level,
                        center,
                        face,
                        context.getPlayer(),
                        variant
                );

        if (result != PlacementResult.SUCCESS) {

            sendPlacementMessage(
                    context,
                    result,
                    variant
            );

            return InteractionResult.FAIL;
        }

        /*
         * ========================================
         * 创建实体
         * ========================================
         */

        var painting = PaintingService.frame(level,center,face,context.getItemInHand());
        if(!level.addFreshEntity(painting))return InteractionResult.FAIL;

        /*
         * 消耗物品。
         */
        if (context.getPlayer() != null
                && !context.getPlayer().isCreative()) {

            context.getItemInHand().shrink(1);
        }

        return InteractionResult.SUCCESS;
    }

    /*
     * ========================================
     * 检查画框覆盖范围
     * ========================================
     */

    private static PlacementResult canPlacePainting(
            ServerLevel level,
            BlockPos center,
            Direction face,
            Entity placer,
            GhostPaintingVariant variant
    ) {

        int width =
                variant.width();

        int height =
                variant.height();

        /*
         * ========================================
         * 计算画覆盖的方块范围
         * ========================================
         *
         * 这种写法同时支持：
         *
         * 13×7
         * 3×4
         * 以后 2×2
         * 以后 4×6
         * 等偶数尺寸。
         */

        int minX =
                -((width - 1) / 2);

        int maxX =
                width / 2;

        int minY =
                -((height - 1) / 2);

        int maxY =
                height / 2;

        /*
         * 墙上的水平轴。
         */
        Direction right =
                face.getClockWise();

        /*
         * 墙上的竖直轴。
         */
        Direction up =
                Direction.UP;

        /*
         * ========================================
         * 检查墙面
         * ========================================
         */

        for (int x = minX; x <= maxX; x++) {

            for (int y = minY; y <= maxY; y++) {

                BlockPos paintingPos =
                        center.relative(
                                        right,
                                        x
                                )
                                .relative(
                                        up,
                                        y
                                );

                /*
                 * 墙后。
                 */
                BlockPos support =
                        paintingPos.relative(
                                face.getOpposite()
                        );

                /*
                 * 墙必须完整。
                 */
                BlockState supportState =
                        level.getBlockState(
                                support
                        );

                if (!supportState.isSolidRender(
                        level,
                        support
                )) {

                    return PlacementResult.WALL_TOO_SMALL;
                }

                /*
                 * 画前方必须可以被替换。
                 */
                if (!level.getBlockState(
                        paintingPos
                ).canBeReplaced()) {

                    return PlacementResult.SPACE_BLOCKED;
                }
            }
        }

        /*
         * ========================================
         * 实体占位检测
         * ========================================
         */

        double halfW =
                width / 2.0D;

        double halfH =
                height / 2.0D;

        double thickness =
                0.15D;

        /*
         * 实际几何中心。
         */
        Vec3 c =
                Vec3.atCenterOf(center)
                        .add(
                                right.getStepX()
                                        * horizontalOffset(width),
                                verticalOffset(height),
                                right.getStepZ()
                                        * horizontalOffset(width)
                        );

        AABB box;

        if (face.getAxis() == Direction.Axis.Z) {

            box = new AABB(
                    c.x - halfW,
                    c.y - halfH,
                    c.z - thickness,
                    c.x + halfW,
                    c.y + halfH,
                    c.z + thickness
            );

        } else {

            box = new AABB(
                    c.x - thickness,
                    c.y - halfH,
                    c.z - halfW,
                    c.x + thickness,
                    c.y + halfH,
                    c.z + halfW
            );
        }

        for (Entity entity :
                level.getEntities(null, box)) {

            /*
             * 已经存在的鬼画不算。
             */
            if (entity instanceof ModularGhostEntity ghost && PaintingService.isFrame(ghost)) {
                continue;
            }

            /*
             * 玩家自己不阻止放置。
             */
            if (entity == placer) {
                continue;
            }

            return PlacementResult.ENTITY_BLOCKED;
        }

        return PlacementResult.SUCCESS;
    }

    /*
     * ========================================
     * 尺寸偏移
     * ========================================
     */

    private static double horizontalOffset(
            int width
    ) {

        return width % 2 == 0
                ? 0.5D
                : 0.0D;
    }

    private static double verticalOffset(
            int height
    ) {

        return height % 2 == 0
                ? 0.5D
                : 0.0D;
    }

    /*
     * ========================================
     * 提示
     * ========================================
     */

    private static void sendPlacementMessage(
            UseOnContext context,
            PlacementResult result,
            GhostPaintingVariant variant
    ) {

        if (context.getPlayer() == null) {
            return;
        }

        Component message =
                switch (result) {

                    case NOT_WALL ->
                            Component.literal(
                                    "§c鬼画只能悬挂在墙上。"
                            );

                    case WALL_TOO_SMALL ->
                            Component.literal(
                                    "§c墙面不足 "
                                            + variant.width()
                                            + "×"
                                            + variant.height()
                                            + "。"
                            );

                    case SPACE_BLOCKED ->
                            Component.literal(
                                    "§c鬼画前方空间不足。"
                            );

                    case ENTITY_BLOCKED ->
                            Component.literal(
                                    "§c鬼画位置被实体占据。"
                            );

                    default ->
                            Component.empty();
                };

        context.getPlayer()
                .displayClientMessage(
                        message,
                        true
                );
    }

    @Override public Component getName(ItemStack stack) {
        var variant = GhostPaintingVariants.of(stack);
        Component name = GhostPaintingVariants.name(GhostPaintingVariants.world(variant));
        return Component.translatable("item.qisplan2.ghost_painting.named",name,
                Component.translatable("tooltip.qisplan2.ghost_painting."+(GhostPaintingVariants.vertical(variant)?"vertical":"horizontal")));
    }

    @Override public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltip,
            TooltipFlag flag
    ) {
        for(var entry:GhostItemData.getModules(stack)){
            if(!entry.id().equals(GhostPaintingModule.ID))continue;
            if(!entry.hasCustomKey(GhostPaintingModule.WORLD))
                tooltip.add(Component.translatable("tooltip.qisplan2.painting_source"));
            tooltip.add(Component.translatable("item.qisplan2.ghost_painting.bound",GhostPaintingModule.boundWorld(entry)));
        }

        tooltip.add(Component.translatable("tooltip.qisplan2.ghost_painting.switch"));
    }
}
