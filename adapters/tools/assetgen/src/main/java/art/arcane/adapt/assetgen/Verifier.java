package art.arcane.adapt.assetgen;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.fx.cues.SkillCues;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Checks the generated and authored fidelity files together: every canonical id has its files, every file there is
 * used, every palette entry resolves and every model format the target needs exists.
 */
final class Verifier {
    /** Half-width caps in blocks, the same ones SpriteDefinitions clamps to at runtime. */
    private static final double MAX_SIZE = 0.2D;
    private static final double MAX_DECAL_SIZE = 0.3D;
    /** The protected Chronos afterimage keeps the size it was drawn at before the cap came down. */
    private static final double SHADE_SIZE = 0.5D;
    private static final String ROOT = Generator.ROOT;

    private final Canon canon;
    private final ArtData data;
    private final boolean modern;
    private final TreeMap<String, Path> files = new TreeMap<>();
    private final List<String> problems = new ArrayList<>();

    Verifier(Canon canon, ArtData data, boolean modern) {
        this.canon = canon;
        this.data = data;
        this.modern = modern;
    }

    List<String> verify(Path generated, Path resources) throws IOException {
        TreeMap<String, Path> made = list(generated);
        TreeMap<String, Path> authored = list(resources);
        for (String path : made.keySet()) {
            if (authored.containsKey(path) && !path.startsWith(ROOT + "lang/")) {
                problems.add(path + " is both generated and authored");
            }
        }
        files.putAll(authored);
        files.putAll(made);
        styles();
        particles();
        palettes();
        sounds();
        items();
        blocks();
        elements();
        effects();
        cues();
        fields();
        lang();
        return problems;
    }

    private static TreeMap<String, Path> list(Path root) throws IOException {
        TreeMap<String, Path> found = new TreeMap<>();
        Path assets = root.resolve(ROOT);
        if (!Files.isDirectory(assets)) {
            return found;
        }
        try (Stream<Path> walk = Files.walk(assets)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                found.put(root.relativize(file).toString().replace('\\', '/'), file);
            }
        }
        return found;
    }

    private boolean has(String path) {
        return files.containsKey(path);
    }

    private JsonObject read(String path) throws IOException {
        JsonElement element = JsonParser.parseString(Files.readString(files.get(path), StandardCharsets.UTF_8));
        return element.getAsJsonObject();
    }

    private void require(String path, String why) {
        if (!has(path)) {
            problems.add("missing " + path + " (" + why + ")");
        }
    }

    /** A texture reference such as {@code adapt:item/x}; vanilla textures are trusted. */
    private void texture(String reference, String why) {
        Id id = Id.parse(reference);
        if (id.namespace().equals(Id.ADAPT)) {
            require(ROOT + "textures/" + id.path() + ".png", why);
        }
    }

    private void styles() {
        for (BuiltinAddon.Entry skill : BuiltinAddon.skills()) {
            if (!data.styles.containsKey(skill.id().path())) {
                problems.add("no style sheet styles/" + skill.id().path() + ".json");
            }
            if (!data.fragments.containsKey(skill.id().path())) {
                problems.add("no lang fragment lang/" + skill.id().path() + ".json");
            }
        }
    }

    private void particles() throws IOException {
        require(ROOT + "particles/sprite.json", "the adapt:sprite particle");
        require(ROOT + "adapt_fx/sprites.json", "the sprite index");
        if (!has(ROOT + "adapt_fx/sprites.json") || !has(ROOT + "particles/sprite.json")) {
            return;
        }
        JsonObject index = read(ROOT + "adapt_fx/sprites.json");
        Set<String> listed = new HashSet<>();
        for (JsonElement texture : read(ROOT + "particles/sprite.json").getAsJsonArray("textures")) {
            Id id = Id.parse(texture.getAsString());
            listed.add(ROOT + "textures/particle/" + id.path() + ".png");
        }
        for (String path : listed) {
            require(path, "particles/sprite.json lists it");
        }
        for (String path : files.keySet()) {
            if (path.startsWith(ROOT + "textures/particle/") && !listed.contains(path)) {
                problems.add(path + " is not in particles/sprite.json");
            }
        }
        for (Id particle : canon.particles) {
            require(ROOT + "adapt_fx/particles/" + particle.path() + ".json", "particle " + particle);
        }
        for (String path : files.keySet()) {
            if (path.startsWith(ROOT + "adapt_fx/particles/") && path.endsWith(".json")) {
                JsonObject definition = read(path);
                String sprite = definition.get("sprite").getAsString();
                if (!index.has(sprite)) {
                    problems.add(path + " draws the sprite set " + sprite + ", which has no frames");
                }
                double cap = path.equals(ROOT + "adapt_fx/particles/afterimage.json") ? SHADE_SIZE
                        : List.of("decal", "flat", "streak").contains(definition.get("motion").getAsString()) ? MAX_DECAL_SIZE : MAX_SIZE;
                for (JsonElement size : definition.getAsJsonArray("size")) {
                    if (size.getAsDouble() > cap) {
                        problems.add(path + " grows to " + size.getAsDouble() + ", past the " + cap + " size cap");
                    }
                }
            }
        }
    }

    private void palettes() throws IOException {
        Set<Id> covered = new HashSet<>();
        for (String path : files.keySet()) {
            if (!path.startsWith(ROOT + "adapt_fx/palette/") || !path.endsWith(".json")) {
                continue;
            }
            JsonObject palette = read(path);
            if (!path.endsWith("/default.json") && (!palette.has("color") || !palette.get("color").getAsString().matches("#[0-9a-fA-F]{6}"))) {
                problems.add(path + " has no #rrggbb color for its skill-tinted sprites");
            }
            for (JsonElement element : palette.getAsJsonArray("swaps")) {
                JsonObject swap = element.getAsJsonObject();
                Id vanilla = Id.parse(swap.get("vanilla").getAsString());
                Id particle = Id.parse(swap.get("particle").getAsString());
                if (!vanilla.isMinecraft()) {
                    problems.add(path + " swaps " + vanilla + ", which is not a vanilla particle");
                }
                if (!has("assets/" + particle.namespace() + "/adapt_fx/particles/" + particle.path() + ".json")) {
                    problems.add(path + " swaps " + vanilla + " for " + particle + ", which has no definition");
                }
                if (swap.has("tint") && !swap.get("tint").getAsString().matches("#[0-9a-fA-F]{6}")) {
                    problems.add(path + " gives " + vanilla + " a tint that is not #rrggbb");
                }
                if (path.endsWith("/default.json")) {
                    covered.add(vanilla);
                }
            }
        }
        for (Id vanilla : canon.vanillaParticles) {
            if (!covered.contains(vanilla)) {
                problems.add("the default palette has no entry for " + vanilla);
            }
        }
    }

    private void sounds() throws IOException {
        require(ROOT + "sounds.json", "sound events");
        if (!has(ROOT + "sounds.json")) {
            return;
        }
        JsonObject sounds = read(ROOT + "sounds.json");
        for (Id sound : canon.sounds.keySet()) {
            if (!sounds.has(sound.path())) {
                problems.add("sounds.json has no event " + sound + "; give it variants in its skill's style sheet");
            }
        }
        Set<String> styled = new HashSet<>();
        for (ArtData.Style style : data.styles.values()) {
            for (String name : style.sounds().keySet()) {
                styled.add(style.skill() + '.' + name);
            }
        }
        for (String event : sounds.keySet()) {
            if (!canon.sounds.containsKey(Id.adapt(event)) && !styled.contains(event)) {
                problems.add("sounds.json event " + event + " is no declared sound");
            }
            for (JsonElement entry : sounds.getAsJsonObject(event).getAsJsonArray("sounds")) {
                JsonObject sample = entry.getAsJsonObject();
                boolean reference = sample.has("type") && sample.get("type").getAsString().equals("event");
                Id name = Id.parse(sample.get("name").getAsString());
                if (!reference && name.namespace().equals(Id.ADAPT)) {
                    require(ROOT + "sounds/" + name.path() + ".ogg", "sound " + event);
                }
            }
        }
    }

    private void items() throws IOException {
        Set<String> expected = new HashSet<>();
        for (Map.Entry<Id, Boolean> form : canon.itemForms().entrySet()) {
            String path = form.getKey().path();
            String model = ROOT + "models/item/" + path + ".json";
            expected.add(model);
            require(model, "item " + form.getKey());
            if (modern) {
                require(ROOT + "items/" + path + ".json", "item " + form.getKey() + " on 26.x");
            }
            if (has(model)) {
                JsonObject json = read(model);
                if (json.has("textures")) {
                    for (Map.Entry<String, JsonElement> texture : json.getAsJsonObject("textures").entrySet()) {
                        texture(texture.getValue().getAsString(), model);
                    }
                }
            }
        }
        Set<String> variants = new HashSet<>();
        if (modern) {
            for (ItemVariants.Variant variant : ItemVariants.all()) {
                for (Id base : variant.bases()) {
                    String definition = ROOT + "items/" + variant.model(base).path() + ".json";
                    variants.add(definition);
                    require(definition, "item variant " + variant.id() + " over " + base);
                }
                require(ROOT + "textures/item/variant/" + variant.id().path() + ".png", "item variant " + variant.id());
            }
        }
        for (String path : files.keySet()) {
            if (path.startsWith(ROOT + "items/") && !variants.contains(path)
                && !expected.contains(ROOT + "models/item/" + path.substring((ROOT + "items/").length()))) {
                problems.add(path + " belongs to no registered item");
            }
        }
    }

    /** Every face of every model element samples inside its 16x16 texture; vanilla refuses to bake one that does not. */
    private void elements() throws IOException {
        for (String path : files.keySet()) {
            if (!path.startsWith(ROOT + "models/") || !path.endsWith(".json")) {
                continue;
            }
            JsonObject model = read(path);
            if (!model.has("elements")) {
                continue;
            }
            for (JsonElement element : model.getAsJsonArray("elements")) {
                JsonObject cuboid = element.getAsJsonObject();
                if (!cuboid.has("faces")) {
                    continue;
                }
                double[] from = numbers(cuboid.getAsJsonArray("from"));
                double[] to = numbers(cuboid.getAsJsonArray("to"));
                for (Map.Entry<String, JsonElement> face : cuboid.getAsJsonObject("faces").entrySet()) {
                    JsonObject entry = face.getValue().getAsJsonObject();
                    if (!entry.get("texture").getAsString().startsWith("#")) {
                        problems.add(path + " face " + face.getKey() + " names a texture directly; name a #variable from textures");
                    }
                    double[] uv = entry.has("uv") ? numbers(entry.getAsJsonArray("uv")) : uv(face.getKey(), from, to);
                    for (double value : uv) {
                        if (value < 0 || value > 16) {
                            problems.add(path + " face " + face.getKey() + " samples outside its texture: uv "
                                + Arrays.toString(uv) + "; give the face an explicit uv inside 0..16");
                            break;
                        }
                    }
                }
            }
        }
    }

    private static double[] numbers(JsonArray array) {
        double[] values = new double[array.size()];
        for (int index = 0; index < values.length; index++) {
            values[index] = array.get(index).getAsDouble();
        }
        return values;
    }

    /** The uv vanilla derives for a face that names none, from the element's bounds. */
    private static double[] uv(String face, double[] from, double[] to) {
        return switch (face) {
            case "down" -> new double[]{from[0], 16 - to[2], to[0], 16 - from[2]};
            case "up" -> new double[]{from[0], from[2], to[0], to[2]};
            case "north" -> new double[]{16 - to[0], 16 - to[1], 16 - from[0], 16 - from[1]};
            case "south" -> new double[]{from[0], 16 - to[1], to[0], 16 - from[1]};
            case "west" -> new double[]{from[2], 16 - to[1], to[2], 16 - from[1]};
            case "east" -> new double[]{16 - to[2], 16 - to[1], 16 - from[2], 16 - from[1]};
            default -> new double[]{0, 0, 16, 16};
        };
    }

    /** Every block has its authored blockstate and base model, and every model a blockstate or block model names exists. */
    private void blocks() throws IOException {
        Set<String> expected = new HashSet<>();
        for (Canon.Block block : canon.blocks.values()) {
            String state = ROOT + "blockstates/" + block.id().path() + ".json";
            expected.add(state);
            require(state, "block " + block.id());
            require(ROOT + "models/block/" + block.id().path() + ".json", "block " + block.id() + " and its item form");
        }
        for (String path : files.keySet()) {
            if (path.startsWith(ROOT + "blockstates/")) {
                if (!expected.contains(path)) {
                    problems.add(path + " belongs to no registered block");
                }
                for (String model : stateModels(read(path))) {
                    model(model, path);
                }
            } else if (path.startsWith(ROOT + "models/block/") && path.endsWith(".json")) {
                JsonObject model = read(path);
                if (model.has("parent")) {
                    model(model.get("parent").getAsString(), path);
                }
                if (model.has("textures")) {
                    for (Map.Entry<String, JsonElement> texture : model.getAsJsonObject("textures").entrySet()) {
                        String reference = texture.getValue().getAsString();
                        if (!reference.startsWith("#")) {
                            texture(reference, path);
                        }
                    }
                }
            }
        }
    }

    /** An adapt model reference resolves to a model file; vanilla models are trusted. */
    private void model(String reference, String why) {
        Id id = Id.parse(reference);
        if (id.namespace().equals(Id.ADAPT)) {
            require(ROOT + "models/" + id.path() + ".json", why);
        }
    }

    /** The models a blockstate draws, from its variants or its multipart cases. */
    private static List<String> stateModels(JsonObject state) {
        List<JsonElement> entries = new ArrayList<>();
        if (state.has("variants")) {
            for (Map.Entry<String, JsonElement> variant : state.getAsJsonObject("variants").entrySet()) {
                entries.add(variant.getValue());
            }
        }
        if (state.has("multipart")) {
            for (JsonElement part : state.getAsJsonArray("multipart")) {
                entries.add(part.getAsJsonObject().get("apply"));
            }
        }
        List<String> models = new ArrayList<>();
        for (JsonElement entry : entries) {
            if (entry.isJsonArray()) {
                for (JsonElement weighted : entry.getAsJsonArray()) {
                    models.add(weighted.getAsJsonObject().get("model").getAsString());
                }
            } else {
                models.add(entry.getAsJsonObject().get("model").getAsString());
            }
        }
        return models;
    }

    private void effects() {
        for (Id effect : canon.effects.keySet()) {
            require(ROOT + "textures/mob_effect/" + effect.path() + ".png", "effect " + effect);
        }
    }

    /** A data cue has its file and a renderer cue its coded renderer, so no declared cue plays as nothing. */
    private void cues() {
        SkillCues.registerAll();
        Set<String> declared = new HashSet<>();
        for (Map.Entry<Id, CueSource> cue : canon.cues.entrySet()) {
            String path = "assets/" + cue.getKey().namespace() + "/adapt_fx/cues/" + cue.getKey().path() + ".json";
            declared.add(path);
            if (cue.getValue().kind() == CueSource.Kind.DATA) {
                require(path, "data cue " + cue.getKey());
            } else if (!CueRuntime.coded(cue.getKey())) {
                problems.add("renderer cue " + cue.getKey() + " has no coded renderer, so a client plays nothing for it");
            }
        }
        for (String path : files.keySet()) {
            if (path.startsWith(ROOT + "adapt_fx/cues/") && !declared.contains(path)) {
                problems.add(path + " is no declared cue");
            }
        }
    }

    /** Every field style names a declared look cue, so no field is ever drawn without one. */
    private void fields() throws IOException {
        String path = ROOT + "adapt_fx/fields.json";
        if (!has(path)) {
            problems.add("missing " + path + " (field style looks)");
            return;
        }
        JsonObject looks = read(path);
        for (Id style : canon.fieldStyles) {
            if (!looks.has(style.toString())) {
                problems.add(path + " names no look for field style " + style);
            }
        }
        for (Map.Entry<String, JsonElement> entry : looks.entrySet()) {
            Id style = Id.tryParse(entry.getKey());
            if (style == null || !canon.fieldStyles.contains(style)) {
                problems.add(path + " names " + entry.getKey() + ", which is no field style");
            }
            Id look = entry.getValue().isJsonPrimitive() ? Id.tryParse(entry.getValue().getAsString()) : null;
            if (look == null || !canon.cues.containsKey(look)) {
                problems.add(path + " gives " + entry.getKey() + " the undeclared look " + entry.getValue());
            }
        }
    }

    private void lang() throws IOException {
        Map<String, String> owners = new HashMap<>();
        for (Map.Entry<String, JsonObject> fragment : data.fragments.entrySet()) {
            for (Map.Entry<String, JsonElement> locale : fragment.getValue().entrySet()) {
                if (!locale.getKey().matches("[a-z]{2,3}_[a-z]{2,3}")) {
                    problems.add("lang/" + fragment.getKey() + ".json has a locale named " + locale.getKey());
                    continue;
                }
                for (String key : locale.getValue().getAsJsonObject().keySet()) {
                    String previous = owners.put(locale.getKey() + ' ' + key, fragment.getKey());
                    if (previous != null) {
                        problems.add("lang key " + key + " (" + locale.getKey() + ") is in both " + previous + " and " + fragment.getKey());
                    }
                }
            }
        }
        String english = ROOT + "lang/en_us.json";
        require(english, "English names");
        if (!has(english)) {
            return;
        }
        JsonObject names = read(english);
        TreeSet<String> required = new TreeSet<>();
        for (Map.Entry<Id, Boolean> form : canon.itemForms().entrySet()) {
            required.add((form.getValue() ? "block" : "item") + ".adapt." + Generator.key(form.getKey().path()));
        }
        for (Id block : canon.blocks.keySet()) {
            required.add("block.adapt." + Generator.key(block.path()));
        }
        for (Id effect : canon.effects.keySet()) {
            required.add("effect.adapt." + Generator.key(effect.path()));
        }
        for (Id kind : canon.entityKinds) {
            required.add("entity.adapt." + Generator.key(kind.path()));
        }
        for (Id binding : canon.bindings) {
            required.add("key.adapt." + Generator.key(binding.path()));
        }
        for (Id sound : canon.sounds.keySet()) {
            required.add("subtitles.adapt." + sound.path());
        }
        for (String key : required) {
            if (!names.has(key)) {
                problems.add("en_us.json has no " + key);
            }
        }
    }
}
