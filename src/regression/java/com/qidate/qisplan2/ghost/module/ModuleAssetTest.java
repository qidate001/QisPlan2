package com.qidate.qisplan2.ghost.module;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** 直接检查 Gradle 处理后的资源。旧包允许回落到默认包，默认包不能反向依赖旧包。 */
final class ModuleAssetTest {
    private static final String NS = "qisplan2:";
    private final Path root;
    private final Path pack;
    private final Set<String> sprites;
    private final Set<String> particles;

    private ModuleAssetTest(Path root, Path pack) throws IOException {
        this.root = root;
        this.pack = pack;
        sprites = atlas("blocks");
        particles = atlas("particles");
        require(atlas("mob_effects").contains(NS+"life_sign_protection"),"Missing effect icon");
    }

    static void run() {
        try {
            var sounds = ModuleAssetTest.class.getResource("/assets/qisplan2/sounds.json");
            require(sounds!=null,"Missing sound event registry");
            Path root = Path.of(sounds.toURI()).getParent();
            Path old = root.resolve("../../resourcepacks/qisplan2_old_assets/assets/qisplan2").normalize();
            new ModuleAssetTest(root,root).verify();
            new ModuleAssetTest(root,old).verify();
            System.out.println("Module models, sprites, particles and sound references passed");
        } catch (IOException | java.net.URISyntaxException e) {
            throw new AssertionError(e);
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static JsonObject json(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private void exists(String path, Path origin) {
        require(Files.isRegularFile(pack.resolve(path)) || Files.isRegularFile(root.resolve(path)),
                origin+" references missing "+path);
    }

    private Set<String> atlas(String name) throws IOException {
        var ids = new HashSet<String>();
        var file = root.resolve("../minecraft/atlases/"+name+".json");
        for (var element : json(file).getAsJsonArray("sources")) {
            var source = element.getAsJsonObject();
            if (!source.has("resource")) continue;
            var target = source.get("resource").getAsString();
            if (!target.startsWith(NS)) continue;
            exists("textures/"+target.substring(NS.length())+".png",file);
            var id = source.has("sprite") ? source.get("sprite").getAsString() : target;
            require(ids.add(id),"Duplicate sprite "+id);
        }
        return ids;
    }

    /** 原版的 parent、覆盖模型和方块 multipart 都可能指向模块模型。 */
    private void references(JsonElement node, Path file) {
        if (node.isJsonArray()) {
            node.getAsJsonArray().forEach(e -> references(e,file));
        } else if (node.isJsonObject()) {
            node.getAsJsonObject().entrySet().forEach(entry -> {
                var key = entry.getKey();
                var value = entry.getValue();
                if ((key.equals("parent") || key.equals("model")) && value.isJsonPrimitive()) {
                    var id = value.getAsString();
                    if (id.startsWith(NS)) exists("models/"+id.substring(NS.length())+".json",file);
                } else if (key.equals("textures") && value.isJsonObject()) {
                    for (var texture : value.getAsJsonObject().entrySet()) {
                        var id = texture.getValue().getAsString();
                        if (!id.startsWith(NS)) continue;
                        exists("textures/"+id.substring(NS.length())+".png",file);
                        if (id.startsWith(NS+"modules/")) require(sprites.contains(id),file+" missing atlas entry "+id);
                    }
                } else references(value,file);
            });
        }
    }

    private void verify() throws IOException {
        try (var files = Files.walk(pack)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                String path = pack.relativize(file).toString().replace('\\','/');
                if (path.startsWith("geo/modules/") && path.endsWith(".geo.json")) {
                    exists("textures/"+path.substring(4,path.length()-9)+".png",file);
                } else if (path.startsWith("models/") || path.startsWith("blockstates/")) {
                    if (path.endsWith(".json")) references(json(file),file);
                } else if (path.startsWith("particles/") && path.endsWith(".json")) {
                    for (var entry : json(file).getAsJsonArray("textures")) {
                        var id = entry.getAsString();
                        if (id.startsWith(NS+"modules/")) require(particles.contains(id),file+" missing particle "+id);
                    }
                } else if (path.equals("sounds.json")) {
                    for (var event : json(file).entrySet()) {
                        for (var sound : event.getValue().getAsJsonObject().getAsJsonArray("sounds")) {
                            var id = sound.isJsonObject() ? sound.getAsJsonObject().get("name").getAsString() : sound.getAsString();
                            if (id.startsWith(NS)) exists("sounds/"+id.substring(NS.length())+".ogg",file);
                        }
                    }
                }
            }
        }
    }
}
