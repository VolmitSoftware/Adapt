package art.arcane.adapt.assetgen;

import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.util.common.misc.ItemLooks;
import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.awt.Color;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Builds every generated fidelity file by resource path. A file that already exists in the hand-authored resources is
 * never generated, so an authored model, texture or sprite replaces its placeholder by being added there.
 */
final class Generator {
    static final String ROOT = "assets/adapt/";
    /**
     * Overlay pixels sit one step below opaque so the overlay draws in the translucent pass with its base. A base with
     * see-through glass (the time bottle, dormant statues) draws in that pass too, after any cutout layer, and would
     * cover a cutout overlay drawn at the same depth.
     */
    private static final int VARIANT_ALPHA = 0xfe;
    private final Canon canon;
    private final ArtData data;
    private final Path resources;
    private final boolean modern;
    private final TreeMap<String, byte[]> files = new TreeMap<>();
    private final TreeMap<String, int[]> spriteSets = new TreeMap<>();
    private final TreeMap<String, String> spriteFamilies = new TreeMap<>();
    private final TreeMap<String, String> lang = new TreeMap<>();

    Generator(Canon canon, ArtData data, Path resources, boolean modern) {
        this.canon = canon;
        this.data = data;
        this.resources = resources;
        this.modern = modern;
    }

    TreeMap<String, byte[]> generate() throws IOException {
        particles();
        sprites();
        sounds();
        items();
        variants();
        blocks();
        effects();
        entities();
        bindings();
        languages();
        return files;
    }

    boolean authored(String path) {
        return Files.isRegularFile(resources.resolve(path));
    }

    private void put(String path, byte[] bytes) {
        if (!authored(path)) {
            files.put(path, bytes);
        }
    }

    private void json(String path, JsonElement json) {
        put(path, (ArtData.GSON.toJson(json) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private void particles() {
        for (Id id : canon.particles) {
            ParticleDefinition declared = canon.declaredParticles.get(id);
            JsonObject entry = data.particles.get(id.path());
            if (entry != null) {
                definition(id.path(), ArtData.particle(id.path(), entry, null));
            } else if (declared != null) {
                ArtData.Particle particle = new ArtData.Particle(declared.spriteSet(), null, declared.motion().name().toLowerCase(Locale.ROOT),
                        declared.lifetimeTicks(), declared.sizeStart(), declared.sizeEnd(), declared.tint().name().toLowerCase(Locale.ROOT),
                        declared.emissive(), declared.fallback().type().toString(), null);
                definition(id.path(), particle);
            } else {
                throw new IllegalStateException("No particle definition for " + id + "; add it to particles.json");
            }
        }
        JsonArray swaps = new JsonArray();
        for (Map.Entry<String, JsonObject> entry : data.defaults.entrySet()) {
            String path = "default/" + entry.getKey();
            ArtData.Particle particle = ArtData.particle(path, entry.getValue(), null);
            definition(path, new ArtData.Particle(particle.sprite(), particle.family(), particle.motion(), particle.lifetime(),
                    particle.sizeStart(), particle.sizeEnd(), particle.tint(), particle.emissive(), "minecraft:" + entry.getKey(), particle.ramp()));
            JsonObject swap = new JsonObject();
            swap.addProperty("vanilla", "minecraft:" + entry.getKey());
            swap.addProperty("particle", "adapt:" + path);
            swaps.add(swap);
        }
        JsonObject palette = new JsonObject();
        palette.add("swaps", swaps);
        json(ROOT + "adapt_fx/palette/default.json", palette);
        for (ArtData.Style style : data.styles.values()) {
            for (String family : style.sprites()) {
                sprite(style.skill() + '_' + family, family, style.ramp());
            }
            for (Map.Entry<String, JsonObject> entry : style.particles().entrySet()) {
                String path = style.skill() + '/' + entry.getKey();
                ArtData.Particle particle = ArtData.particle(path, entry.getValue(), style);
                if (particle.ramp() == null) {
                    sprite(particle.sprite(), particle.family(), style.ramp());
                }
                definition(path, particle);
            }
        }
        for (String family : Pixels.FAMILIES) {
            sprite(family, family, Pixels.GREY);
        }
    }

    private void definition(String path, ArtData.Particle particle) {
        if (particle.ramp() != null) {
            sprite(particle.sprite(), particle.family(), particle.ramp());
        }
        json(ROOT + "adapt_fx/particles/" + path + ".json", particle.json());
    }

    private void sprite(String name, String family, int[] ramp) {
        int[] previous = spriteSets.putIfAbsent(name, ramp);
        if (previous != null && !Arrays.equals(previous, ramp)) {
            throw new IllegalStateException("Sprite set " + name + " is defined twice with different colours");
        }
        spriteFamilies.put(name, family);
    }

    private void sprites() throws IOException {
        TreeMap<String, Integer> counts = new TreeMap<>();
        for (Map.Entry<String, int[]> set : spriteSets.entrySet()) {
            String family = spriteFamilies.get(set.getKey());
            for (int frame = 0; frame < Pixels.FRAMES; frame++) {
                put(ROOT + "textures/particle/" + set.getKey() + '_' + frame + ".png",
                        Pixels.png(Pixels.frame(family, frame), Pixels.size(family), set.getValue()));
            }
            counts.put(set.getKey(), Pixels.FRAMES);
        }
        for (String authored : authoredSprites()) {
            int split = authored.lastIndexOf('_');
            String set = authored.substring(0, split);
            int frame = Integer.parseInt(authored.substring(split + 1));
            counts.merge(set, frame + 1, Math::max);
        }
        JsonArray textures = new JsonArray();
        JsonObject index = new JsonObject();
        int first = 0;
        for (Map.Entry<String, Integer> set : counts.entrySet()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("first", first);
            entry.addProperty("count", set.getValue());
            index.add(set.getKey(), entry);
            for (int frame = 0; frame < set.getValue(); frame++) {
                textures.add("adapt:" + set.getKey() + '_' + frame);
            }
            first += set.getValue();
        }
        JsonObject sprite = new JsonObject();
        sprite.add("textures", textures);
        json(ROOT + "particles/sprite.json", sprite);
        json(ROOT + "adapt_fx/sprites.json", index);
    }

    /** Authored frames {@code <set>_<n>} under {@code textures/particle}, without the extension. */
    private List<String> authoredSprites() throws IOException {
        Path folder = resources.resolve(ROOT + "textures/particle");
        List<String> names = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return names;
        }
        try (Stream<Path> listing = Files.list(folder)) {
            for (Path file : listing.sorted().toList()) {
                String name = file.getFileName().toString();
                if (name.matches("[a-z0-9_]+_[0-9]+\\.png")) {
                    names.add(name.substring(0, name.length() - 4));
                }
            }
        }
        return names;
    }

    private void sounds() {
        JsonObject sounds = new JsonObject();
        TreeMap<Id, JsonObject> events = new TreeMap<>();
        for (ArtData.Style style : data.styles.values()) {
            for (Map.Entry<String, JsonObject> sound : style.sounds().entrySet()) {
                events.put(Id.adapt(style.skill() + '.' + sound.getKey()), sound.getValue());
            }
        }
        for (Map.Entry<Id, Id> sound : canon.sounds.entrySet()) {
            if (!events.containsKey(sound.getKey()) && sound.getValue() != null) {
                JsonObject variant = new JsonObject();
                variant.addProperty("event", sound.getValue().toString());
                JsonArray variants = new JsonArray();
                variants.add(variant);
                JsonObject event = new JsonObject();
                event.add("variants", variants);
                events.put(sound.getKey(), event);
            }
        }
        for (Map.Entry<Id, JsonObject> event : events.entrySet()) {
            JsonArray entries = new JsonArray();
            for (JsonElement element : event.getValue().getAsJsonArray("variants")) {
                JsonObject variant = element.getAsJsonObject();
                JsonObject entry = new JsonObject();
                entry.addProperty("name", variant.get("event").getAsString());
                entry.addProperty("type", "event");
                if (variant.has("pitch")) {
                    entry.add("pitch", variant.get("pitch"));
                }
                if (variant.has("volume")) {
                    entry.add("volume", variant.get("volume"));
                }
                if (variant.has("weight")) {
                    entry.add("weight", variant.get("weight"));
                }
                entries.add(entry);
            }
            String subtitle = "subtitles.adapt." + event.getKey().path();
            JsonObject definition = new JsonObject();
            definition.add("sounds", entries);
            definition.addProperty("subtitle", subtitle);
            sounds.add(event.getKey().path(), definition);
            lang.put(subtitle, event.getValue().has("subtitle") ? event.getValue().get("subtitle").getAsString()
                    : title(event.getKey().path().substring(event.getKey().path().indexOf('.') + 1)));
        }
        json(ROOT + "sounds.json", sounds);
    }

    private void items() {
        JsonObject hints = data.models.getAsJsonObject("items");
        JsonObject blockHints = data.models.getAsJsonObject("blocks");
        for (Map.Entry<Id, Boolean> form : canon.itemForms().entrySet()) {
            String path = form.getKey().path();
            boolean block = form.getValue();
            JsonObject hint = block ? hint(blockHints, path) : hint(hints, path);
            JsonObject model = new JsonObject();
            String texture = hint.has(block ? "item" : "texture") ? hint.get(block ? "item" : "texture").getAsString() : null;
            if (texture == null && authored(ROOT + "textures/item/" + path + ".png")) {
                texture = "adapt:item/" + path;
            }
            if (block && texture == null) {
                model.addProperty("parent", "adapt:block/" + path);
            } else {
                if (texture == null) {
                    texture = "adapt:item/" + path;
                    int[] levels = hint.has("pattern") ? Pixels.pattern(ArtData.strings(hint.getAsJsonArray("pattern")))
                            : Pixels.item(form.getKey().toString());
                    int[] colours = hint.has("ramp") ? Pixels.ramp(ArtData.strings(hint.getAsJsonArray("ramp"))) : ramp(path, hint);
                    put(ROOT + "textures/item/" + path + ".png", Pixels.png(levels, 16, colours));
                }
                model.addProperty("parent", hint.has("parent") ? hint.get("parent").getAsString() : "minecraft:item/generated");
                JsonObject textures = new JsonObject();
                textures.addProperty("layer0", texture);
                model.add("textures", textures);
            }
            List<ItemLook> looks = new ArrayList<>();
            if (hint.has("looks")) {
                for (String key : ArtData.strings(hint.getAsJsonArray("looks"))) {
                    ItemLook look = ItemLooks.look(key);
                    if (look == null) {
                        throw new IllegalStateException("models.json gives " + path + " an unknown look " + key);
                    }
                    looks.add(look);
                }
            }
            if (!modern && !looks.isEmpty()) {
                JsonArray overrides = new JsonArray();
                for (ItemLook look : looks) {
                    JsonObject predicate = new JsonObject();
                    predicate.addProperty("custom_model_data", look.number());
                    JsonObject override = new JsonObject();
                    override.add("predicate", predicate);
                    override.addProperty("model", look.art().toString());
                    overrides.add(override);
                }
                model.add("overrides", overrides);
            }
            boolean shield = hint.has("shield") && hint.get("shield").getAsBoolean();
            if (shield) {
                String held = "adapt:item/" + path + "_held";
                if (!authored(ROOT + "textures/item/" + path + "_held.png")) {
                    throw new IllegalStateException("The shield " + path + " has no held texture textures/item/" + path + "_held.png");
                }
                json(ROOT + "models/item/" + path + "_held.json", ShieldModels.held(held, false, modern));
                json(ROOT + "models/item/" + path + "_blocking.json", ShieldModels.held(held, true, modern));
                if (!modern) {
                    model = legacyShield(path);
                }
            }
            json(ROOT + "models/item/" + path + ".json", model);
            if (modern) {
                JsonObject reference = modelReference("adapt:item/" + path);
                JsonObject definition = new JsonObject();
                JsonObject drawn = looks.isEmpty() ? reference : lookDispatch(reference, looks);
                definition.add("model", shield ? modernShield(path, drawn) : drawn);
                json(ROOT + "items/" + path + ".json", definition);
            }
            lang.put((block ? "block" : "item") + ".adapt." + key(path), title(path));
        }
    }

    /** Before 26.x a shield draws its held model everywhere, as the vanilla shield does, and lifts by the blocking predicate. */
    private static JsonObject legacyShield(String path) {
        JsonObject predicate = new JsonObject();
        predicate.addProperty("blocking", 1);
        JsonObject override = new JsonObject();
        override.add("predicate", predicate);
        override.addProperty("model", "adapt:item/" + path + "_blocking");
        JsonArray overrides = new JsonArray();
        overrides.add(override);
        JsonObject model = new JsonObject();
        model.addProperty("parent", "adapt:item/" + path + "_held");
        model.add("overrides", overrides);
        return model;
    }

    /** On 26.x a shield is its icon in a slot, on the ground and in a frame, and its held model in a hand, as the trident is. */
    private static JsonObject modernShield(String path, JsonObject icon) {
        JsonObject condition = new JsonObject();
        condition.addProperty("type", "minecraft:condition");
        condition.addProperty("property", "minecraft:using_item");
        condition.add("on_true", modelReference("adapt:item/" + path + "_blocking"));
        condition.add("on_false", modelReference("adapt:item/" + path + "_held"));
        JsonArray when = new JsonArray();
        for (String context : List.of("gui", "ground", "fixed", "on_shelf")) {
            when.add(context);
        }
        JsonObject flat = new JsonObject();
        flat.add("when", when);
        flat.add("model", icon);
        JsonArray cases = new JsonArray();
        cases.add(flat);
        JsonObject select = new JsonObject();
        select.addProperty("type", "minecraft:select");
        select.addProperty("property", "minecraft:display_context");
        select.add("cases", cases);
        select.add("fallback", condition);
        return select;
    }

    private static JsonObject modelReference(String model) {
        JsonObject reference = new JsonObject();
        reference.addProperty("type", "minecraft:model");
        reference.addProperty("model", model);
        return reference;
    }

    /** A 26.x item model that draws each look by its custom model data number and {@code fallback} otherwise. */
    private static JsonObject lookDispatch(JsonObject fallback, List<ItemLook> looks) {
        JsonArray entries = new JsonArray();
        for (int index = 0; index < looks.size(); index++) {
            ItemLook look = looks.get(index);
            JsonObject art = new JsonObject();
            art.addProperty("type", "minecraft:model");
            art.addProperty("model", look.art().toString());
            entries.add(dispatchEntry(look.number(), art));
            if (index + 1 == looks.size() || looks.get(index + 1).number() != look.number() + 1) {
                entries.add(dispatchEntry(look.number() + 1, fallback.deepCopy()));
            }
        }
        JsonObject dispatch = new JsonObject();
        dispatch.addProperty("type", "minecraft:range_dispatch");
        dispatch.addProperty("property", "minecraft:custom_model_data");
        dispatch.addProperty("index", 0);
        dispatch.add("entries", entries);
        dispatch.add("fallback", fallback);
        return dispatch;
    }

    private static JsonObject dispatchEntry(int threshold, JsonObject model) {
        JsonObject entry = new JsonObject();
        entry.addProperty("threshold", threshold);
        entry.add("model", model);
        return entry;
    }

    /**
     * Item model variants on 26.x: per variant an overlay texture and one overlay model per base shape, and per base a
     * composite item definition of the base's own model and the overlay.
     */
    private void variants() {
        if (!modern) {
            return;
        }
        JsonObject art = data.models.getAsJsonObject("variants");
        JsonObject bases = data.models.getAsJsonObject("bases");
        for (ItemVariants.Variant variant : ItemVariants.all()) {
            String path = variant.id().path();
            if (art == null || !art.has(path)) {
                throw new IllegalStateException("No art for the item variant " + variant.id() + "; add it to models.json variants");
            }
            JsonObject entry = art.getAsJsonObject(path);
            String texture = "adapt:item/variant/" + path;
            put(ROOT + "textures/item/variant/" + path + ".png", Pixels.png(Pixels.pattern(ArtData.strings(entry.getAsJsonArray("pattern"))),
                    16, Pixels.ramp(ArtData.strings(entry.getAsJsonArray("ramp"))), VARIANT_ALPHA));
            TreeMap<String, Boolean> shapes = new TreeMap<>();
            for (Id base : new TreeSet<>(variant.bases())) {
                String shape = VariantShapes.of(base);
                shapes.put(shape, true);
                JsonArray models = new JsonArray();
                JsonObject baseModel = bases != null && bases.has(base.toString()) ? bases.getAsJsonObject(base.toString()).deepCopy()
                        : VariantShapes.base(base);
                if (shape.equals(VariantShapes.HEAD) && baseModel.has("base")) {
                    baseModel.addProperty("base", VariantShapes.WORN_HEAD);
                }
                models.add(baseModel);
                models.add(VariantShapes.overlayReference(path, shape));
                JsonObject composite = new JsonObject();
                composite.addProperty("type", "minecraft:composite");
                composite.add("models", models);
                JsonObject definition = new JsonObject();
                definition.add("model", composite);
                json(ROOT + "items/" + variant.model(base).path() + ".json", definition);
            }
            if (shapes.containsKey(VariantShapes.HEAD)) {
                json(ROOT + "models/item/variant/worn_head.json", VariantShapes.wornHead());
            }
            for (String shape : shapes.keySet()) {
                for (Map.Entry<String, JsonObject> model : VariantShapes.overlays(shape, texture).entrySet()) {
                    json(ROOT + "models/item/variant/" + path + model.getKey() + ".json", model.getValue());
                }
            }
        }
    }

    private void blocks() {
        JsonObject hints = data.models.getAsJsonObject("blocks");
        for (Canon.Block block : canon.blocks.values()) {
            String path = block.id().path();
            JsonObject hint = hint(hints, path);
            String shape = hint.has("shape") ? hint.get("shape").getAsString() : block.faceAttached() ? "plate" : "cube";
            String texture = "adapt:block/" + path;
            put(ROOT + "textures/block/" + path + ".png", Pixels.png(Pixels.block(block.id().toString()), 16, ramp(path, hint)));
            JsonObject textures = new JsonObject();
            JsonObject model = new JsonObject();
            switch (shape) {
                case "plate" -> {
                    model.addProperty("parent", "minecraft:block/pressure_plate_up");
                    textures.addProperty("texture", texture);
                }
                case "cross" -> {
                    model.addProperty("parent", "minecraft:block/cross");
                    textures.addProperty("cross", texture);
                }
                case "cube" -> {
                    model.addProperty("parent", "minecraft:block/cube_all");
                    textures.addProperty("all", texture);
                }
                default -> throw new IllegalArgumentException("models.json gives " + path + " an unknown shape " + shape);
            }
            textures.addProperty("particle", texture);
            model.add("textures", textures);
            json(ROOT + "models/block/" + path + ".json", model);
            JsonObject variant = new JsonObject();
            variant.addProperty("model", "adapt:block/" + path);
            JsonObject variants = new JsonObject();
            variants.add("", variant);
            JsonObject state = new JsonObject();
            state.add("variants", variants);
            json(ROOT + "blockstates/" + path + ".json", state);
            lang.put("block.adapt." + key(path), title(path));
        }
    }

    private void effects() {
        JsonObject hints = data.models.getAsJsonObject("effects");
        for (Map.Entry<Id, Integer> effect : canon.effects.entrySet()) {
            String path = effect.getKey().path();
            int[] ramp;
            if (effect.getValue() >= 0 && effect.getValue() != 0xffffff) {
                ramp = Pixels.rampOf(effect.getValue());
            } else if (hints != null && hints.has(path)) {
                ramp = skillRamp(hints.get(path).getAsString());
            } else {
                ramp = hashRamp(path);
            }
            put(ROOT + "textures/mob_effect/" + path + ".png", Pixels.png(Pixels.effect(effect.getKey().toString()), 18, ramp));
            lang.put("effect.adapt." + key(path), title(path));
        }
        for (Id potion : canon.potions) {
            String name = title(potion.path());
            lang.put("item.minecraft.potion.effect." + potion.path(), "Potion of " + name);
            lang.put("item.minecraft.splash_potion.effect." + potion.path(), "Splash Potion of " + name);
            lang.put("item.minecraft.lingering_potion.effect." + potion.path(), "Lingering Potion of " + name);
            lang.put("item.minecraft.tipped_arrow.effect." + potion.path(), "Arrow of " + name);
        }
    }

    private void entities() {
        for (Id style : canon.entityStyles) {
            put(ROOT + "textures/entity/" + style.path() + ".png", Pixels.png(Pixels.item(style.toString()), 16, hashRamp(style.path())));
        }
        for (Id kind : canon.entityKinds) {
            lang.put("entity.adapt." + key(kind.path()), title(kind.path()));
        }
    }

    private void bindings() {
        for (Id binding : canon.bindings) {
            lang.put("key.adapt." + key(binding.path()), title(binding.path()));
        }
        for (Id category : canon.bindingCategories) {
            String name = "Adapt: " + title(category.path());
            lang.put("key.category." + category.namespace() + "." + category.path(), name);
            lang.put("key.categories." + category.namespace() + "." + category.path(), name);
        }
    }

    /** Base language files, then every skill fragment in skill order, then placeholder names for keys still missing. */
    private void languages() throws IOException {
        TreeMap<String, LinkedHashMap<String, String>> locales = new TreeMap<>();
        Path folder = resources.resolve(ROOT + "lang");
        if (Files.isDirectory(folder)) {
            try (Stream<Path> listing = Files.list(folder)) {
                for (Path file : listing.sorted().toList()) {
                    String name = file.getFileName().toString();
                    if (name.endsWith(".json")) {
                        LinkedHashMap<String, String> entries = new LinkedHashMap<>();
                        for (Map.Entry<String, JsonElement> entry : ArtData.object(file).entrySet()) {
                            entries.put(entry.getKey(), entry.getValue().getAsString());
                        }
                        locales.put(name.substring(0, name.length() - 5), entries);
                    }
                }
            }
        }
        for (JsonObject fragment : data.fragments.values()) {
            for (Map.Entry<String, JsonElement> locale : fragment.entrySet()) {
                LinkedHashMap<String, String> entries = locales.computeIfAbsent(locale.getKey(), (String ignored) -> new LinkedHashMap<>());
                for (Map.Entry<String, JsonElement> entry : sorted(locale.getValue().getAsJsonObject()).entrySet()) {
                    entries.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
        }
        LinkedHashMap<String, String> english = locales.computeIfAbsent("en_us", (String ignored) -> new LinkedHashMap<>());
        for (Map.Entry<String, String> entry : lang.entrySet()) {
            english.putIfAbsent(entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, LinkedHashMap<String, String>> locale : locales.entrySet()) {
            JsonObject json = new JsonObject();
            for (Map.Entry<String, String> entry : locale.getValue().entrySet()) {
                json.addProperty(entry.getKey(), entry.getValue());
            }
            files.put(ROOT + "lang/" + locale.getKey() + ".json", (ArtData.GSON.toJson(json) + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    /** The keys the generator names, so the verifier can require each one. */
    Map<String, String> generatedNames() {
        return lang;
    }

    private static TreeMap<String, JsonElement> sorted(JsonObject json) {
        TreeMap<String, JsonElement> entries = new TreeMap<>();
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            entries.put(entry.getKey(), entry.getValue());
        }
        return entries;
    }

    private static JsonObject hint(JsonObject hints, String path) {
        return hints != null && hints.has(path) ? hints.getAsJsonObject(path) : new JsonObject();
    }

    private int[] ramp(String path, JsonObject hint) {
        if (hint.has("skill")) {
            return skillRamp(hint.get("skill").getAsString());
        }
        int slash = path.indexOf('/');
        if (slash > 0 && data.styles.containsKey(path.substring(0, slash))) {
            return data.styles.get(path.substring(0, slash)).ramp();
        }
        return hashRamp(path);
    }

    private int[] skillRamp(String skill) {
        ArtData.Style style = data.styles.get(skill);
        if (style == null) {
            throw new IllegalArgumentException("No style sheet for the skill " + skill);
        }
        return style.ramp();
    }

    static int[] hashRamp(String seed) {
        float hue = (seed.hashCode() & 0xffff) / 65536.0f;
        return Pixels.rampOf(Color.HSBtoRGB(hue, 0.45f, 0.8f) & 0xffffff);
    }

    static String key(String path) {
        return path.replace('/', '.');
    }

    static String title(String path) {
        String last = path.substring(path.lastIndexOf('/') + 1);
        StringBuilder title = new StringBuilder();
        for (String word : last.split("[_.]")) {
            if (word.isEmpty()) {
                continue;
            }
            if (title.length() > 0) {
                title.append(' ');
            }
            title.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return title.toString();
    }
}
