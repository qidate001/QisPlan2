package com.qidate.qisplan2.block;

import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.resources.ResourceLocation;

/** 测试定义只存在于本进程。生产代码和资源没有注册这两个名字。 */
public final class GhostShellPropertyTest {
    private GhostShellPropertyTest() {}

    private record Probe(ResourceLocation getId, GhostForm form) implements GhostModule {}

    public static void run() {
        var keyboard = new Probe(ResourceLocation.parse("qisplan2:probe/keyboard-1"),
                GhostForm.DEFAULT.withPhysical(GhostPhysicalForm.structure(GhostPhysicalForm.Structure.KEYBOARD)));
        var handheld = new Probe(ResourceLocation.parse("qisplan2:probe_plain"),
                GhostForm.DEFAULT.withPhysical(GhostPhysicalForm.PLAIN));
        GhostModuleRegistry.register(keyboard);
        GhostModuleRegistry.register(handheld);
        var property = new GhostShellProperty();
        var block = GhostPreset.require(keyboard.getId());
        var item = GhostPreset.require(handheld.getId());
        if (!block.paired() || !block.initial().getFirst().id().equals(keyboard.getId())
                || !property.getName(block).matches("[a-z0-9_]+")
                || property.getValue(property.getName(block)).orElseThrow() != block
                || property.getValue(property.getName(item)).isPresent() || item.placeable())
            throw new AssertionError("动态物品和双格结构未正确区分");
        if (!GhostPreset.creative().containsAll(java.util.List.of(block,item))
                || GhostPreset.creative().contains(GhostPreset.require(ResourceLocation.parse("qisplan2:ghost_painting")))
                || GhostPreset.forBody(ResourceLocation.parse("qisplan2:ghost_eye")) != GhostPreset.EMPTY)
            throw new AssertionError("创造栏混入独立目录或未声明外壳的模块");
        if (!property.getValue("ghost_piano").orElseThrow().id().equals(ResourceLocation.parse("qisplan2:ghost_piano")))
            throw new AssertionError("旧外壳名称未保持");
        try {
            GhostModuleRegistry.register(new Probe(ResourceLocation.parse("qisplan2:late_form"),keyboard.form()));
            throw new AssertionError("状态冻结后不能注册物理形态");
        } catch (IllegalStateException expected) {
            if (GhostModuleRegistry.contains(ResourceLocation.parse("qisplan2:late_form"))) throw new AssertionError("残留半注册模块");
        }
        System.out.println("Dynamic physical forms, creative listing and shell property round-trip passed");
    }
}
