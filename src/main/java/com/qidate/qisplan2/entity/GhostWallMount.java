package com.qidate.qisplan2.entity;

import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 固定安装是一种物理姿态。外壳提供布局与生命周期，模块和存档仍归同一实体。 */
public interface GhostWallMount {
    record Layout(ResourceLocation shape, ResourceLocation variant, Direction facing, int width, int height) {
        public CompoundTag save() {
            var data = new CompoundTag();
            data.putString("Shape",shape.toString());
            data.putString("Variant",variant.toString());
            data.putString("Facing",facing.getName());
            data.putInt("Width",width);
            data.putInt("Height",height);
            return data;
        }
        public static Layout read(CompoundTag tag) {
            var shape = ResourceLocation.tryParse(tag.getString("Shape"));
            var variant = ResourceLocation.tryParse(tag.getString("Variant"));
            var facing = Direction.byName(tag.getString("Facing"));
            if (shape == null || variant == null || facing == null || !facing.getAxis().isHorizontal()) return null;
            return new Layout(shape, variant, facing, Math.clamp(tag.getInt("Width"),1,256),Math.clamp(tag.getInt("Height"),1,256));
        }
        public Vec3 center(BlockPos pos) {
            return Vec3.atCenterOf(pos).relative(facing,-.46875)
                    .relative(facing.getCounterClockWise(),width%2==0?.5:0)
                    .relative(Direction.UP,height%2==0?.5:0);
        }
        public AABB bounds(Vec3 position) {
            boolean x = facing.getAxis() == Direction.Axis.X;
            return AABB.ofSize(position,x?.0625:width,height,x?width:.0625);
        }
    }

    Layout layout(ItemStack stack, Direction facing);
    default void changed(ServerLevel level, ModularGhostEntity host) {}
    default void removed(ServerLevel level, ModularGhostEntity host) {}
    default void writeVariant(ItemStack stack, Layout layout) {}

    static GhostWallMount of(ItemStack stack) {
        return GhostPreset.of(stack).item() instanceof GhostWallMount mount ? mount : null;
    }
}
