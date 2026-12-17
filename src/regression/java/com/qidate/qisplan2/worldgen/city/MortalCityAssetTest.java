package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;

/** 组合建筑、稀有分布和小组件的几何回归，不创建或删除实际存档。 */
public final class MortalCityAssetTest {
    private MortalCityAssetTest() {}

    /** 跨多个区域采样，验证间距与调用顺序无关，并保证可选附属段只在放不下时降级。 */
    public static void run() {
        checkSlices("buildings/restaurant/wc_donalds.nbt");
        checkSlices("widgets/traffic/streetlight_2.nbt");
        var assembly = MortalCityAssembly.attach(125, 210, 125, 68, "north");
        check(assembly.width() == 125 && assembly.depth() == 278, "Museum combined footprint wrong");
        check(assembly.addition().maxZ() == assembly.main().z() && !assembly.addition().intersects(assembly.main()), "Museum seam overlaps or has a gap");
        for (String side : List.of("north", "east", "south", "west")) {
            var a = MortalCityAssembly.attach(125, 210, 125, 68, side);
            check((long) a.width() * a.depth() >= 125L * 278 && !a.main().intersects(a.addition()), "Assembly overlap");
        }
        for (int turn = 0; turn < 4; turn++) {
            int width = turn % 2 == 0 ? 125 : 278, depth = turn % 2 == 0 ? 278 : 125;
            var bounds = new MortalCityLayout.Rect(-173,19,-173+width,19+depth);
            var origin = MortalCityTemplateTransform.templateOrigin(new MortalCityLayout.Placement(0,turn,bounds,1),125,278,2);
            var main = MortalCityTemplateTransform.worldBounds(assembly.main(),origin,turn);
            var addition = MortalCityTemplateTransform.worldBounds(assembly.addition(),origin,turn);
            check(!main.intersects(addition), "Rotated museum pieces overlap");
            check(main.width()*main.depth()+addition.width()*addition.depth()==bounds.width()*bounds.depth(), "Rotated museum has a seam gap");
            for (var piece : List.of(main,addition)) check(bounds.contains(piece.x(),piece.z()) && bounds.contains(piece.maxX()-1,piece.maxZ()-1), "Rotated piece escapes assembly");
        }
        var ordinary = new MortalCityLayout.Footprint(155, 98, 0, 10, 1, 0, "apartments", 0);
        var school = new MortalCityLayout.Footprint(223, 233, 1, 2, 1, 512, "school", 0);
        var museum = new MortalCityLayout.Footprint(125, 278, 1, 1, 1, 768, "museum", 1);
        var museumFallback = new MortalCityLayout.Footprint(125, 210, 1, 1, 1, 768, "museum", 0);
        var templates = List.of(ordinary, new MortalCityLayout.Footprint(88, 126, 3), school, museum, museumFallback);
        List<MortalCityLayout.Placement> all = new ArrayList<>();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            var plan = MortalCityLayout.plan(691, x, z, templates);
            check(plan.equals(MortalCityLayout.plan(691, x, z, templates)), "Distribution changes with repeated generation");
            all.addAll(plan.buildings());
            for (var building : plan.buildings()) {
                var lot = plan.blocks().stream().filter(b -> b.contains(building.bounds().x(), building.bounds().z())
                        && b.contains(building.bounds().maxX() - 1, building.bounds().maxZ() - 1)).findFirst().orElseThrow();
                if (building.template() == 4) check(!((lot.width() >= 125 && lot.depth() >= 278)
                        || (lot.width() >= 278 && lot.depth() >= 125)), "Optional part discarded even though complete assembly fits");
            }
        }
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < all.size(); j++) {
            var a = all.get(i); var b = all.get(j); var f = templates.get(a.template());
            if (f.minDistance() == 0 || !f.group().equals(templates.get(b.template()).group())) continue;
            double dx = ((double) a.bounds().x() + a.bounds().maxX() - b.bounds().x() - b.bounds().maxX()) / 2;
            double dz = ((double) a.bounds().z() + a.bounds().maxZ() - b.bounds().z() - b.bounds().maxZ()) / 2;
            check(dx * dx + dz * dz >= (double) f.minDistance() * f.minDistance(), "Rare buildings too close across regions");
        }
        check(all.stream().anyMatch(b -> b.template() == 2), "School removed entirely");
        check(all.stream().anyMatch(b -> b.template() == 3 || b.template() == 4), "Museum removed entirely");
        // 普通建筑权重激增时，公共设施不能重新被挤出地标池。
        var crowded = List.of(new MortalCityLayout.Footprint(155,98,0,1000000,1,0,"apartments",0), school, museum, museumFallback);
        int landmarks = 0;
        for (int x=-1;x<=1;x++) for(int z=-1;z<=1;z++)
            for(var b:MortalCityLayout.plan(691,x,z,crowded).buildings()) if(b.template()>0) landmarks++;
        check(landmarks >= 3, "Ordinary weights starved landmark pool: " + landmarks);
        // 等尺寸候选才能直接比较权重，不把地块适配因素误当作概率。
        var weights = List.of(new MortalCityLayout.Footprint(155,98,0,20,1,0,"common",0),
                new MortalCityLayout.Footprint(155,98,0,1,1,0,"rare",0), new MortalCityLayout.Footprint(155,98,0,0,1,0,"disabled",0));
        int common = 0, rare = 0;
        for (int x = -8; x <= 8; x++) for (var b : MortalCityLayout.plan(893,x,0,weights).buildings()) {
            check(b.template() != 2, "Zero weight generated"); if (b.template() == 0) common++; else rare++;
        }
        // 重复抑制后不再要求最终频率仍接近原始 20:1；高权重仍应明显占优，低权重也必须出现。
        check(common > rare * 2 && rare > 0, "Weights lost under diversity policy: "+common+"/"+rare);
        var lot = new MortalCityLayout.Rect(0,0,100,100);
        var building = new MortalCityLayout.Placement(0,0,new MortalCityLayout.Rect(20,20,80,80),10);
        var plan = new MortalCityLayout.Plan(List.of(),List.of(lot),List.of(building));
        var paths = List.of(new MortalCityLayout.Rect(45,0,55,20));
        var spec = new MortalCityWidgets.Spec(5,5,1,4,5,3,2);
        var widgets = MortalCityWidgets.plan(42,plan,paths,List.of(spec));
        check(widgets.size() >= 4 && widgets.size() <= 5, "Widget row count wrong");
        check(widgets.equals(MortalCityWidgets.plan(42,plan,paths,List.of(spec))), "Widget placement depends on chunk order");
        for (int i = 0; i < widgets.size(); i++) {
            var b = widgets.get(i).bounds();
            check(lot.contains(b.x(),b.z()) && lot.contains(b.maxX()-1,b.maxZ()-1), "Widget escaped lot");
            check(!b.intersects(building.bounds()) && paths.stream().noneMatch(b::intersects), "Widget blocks building or path");
            for (int j=i+1;j<widgets.size();j++) check(!b.intersects(widgets.get(j).bounds()), "Widgets overlap");
        }
        var full = new MortalCityLayout.Plan(List.of(),List.of(lot),List.of(new MortalCityLayout.Placement(0,0,lot,1)));
        check(MortalCityWidgets.plan(42,full,List.of(),List.of(spec)).isEmpty(), "Widgets generated inside full building");
        System.out.println("Mortal City assemblies, optional parts, weights, cross-region spacing and widget row checks passed");
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    /** 用同一份真实资源对照原版读取结果，确保分片不丢位置、方块实体或调色板。 */
    private static void checkSlices(String path) {
        String asset="/data/qisplan2/structure/the_mortal_city/"+path;
        try(var header=MortalCityAssetTest.class.getResourceAsStream(asset);
            var stream=MortalCityAssetTest.class.getResourceAsStream(asset);
            var original=MortalCityAssetTest.class.getResourceAsStream(asset)) {
            check(header!=null && stream!=null && original!=null,"Missing test asset "+path);
            var size=MortalCityTemplateIndex.readSize(header);
            var index=MortalCityTemplateIndex.read(stream,size);
            var full=net.minecraft.nbt.NbtIo.readCompressed(original,net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            var expected=new java.util.HashSet<>(full.getList("blocks",10));
            check(!expected.isEmpty(),"Empty test asset");
            for(int sx=0;sx*16<size.width();sx++)for(int sz=0;sz*16<size.depth();sz++){
                var part=index.slice(sx,sz,0,false);
                if(part==null)continue;
                check(full.get("size").equals(part.get("size")) && full.get("palette").equals(part.get("palette")),"Slice metadata changed");
                var blocks=part.getList("blocks",10);
                for(int i=0;i<blocks.size();i++){
                    var block=blocks.getCompound(i);
                    var pos=block.getList("pos",3);
                    check(pos.getInt(0)/16==sx && pos.getInt(2)/16==sz && expected.remove(block),"Unexpected slice block "+block);
                }
            }
            check(expected.isEmpty(),"Some blocks not restored: "+path);
        } catch(java.io.IOException e){throw new AssertionError(e);}
    }
}
