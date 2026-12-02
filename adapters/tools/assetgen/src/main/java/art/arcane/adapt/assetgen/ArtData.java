package art.arcane.adapt.assetgen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** The hand-edited inputs below {@code adapters/tools/assetgen}: particle tables, model hints, style sheets, lang fragments. */
final class ArtData {
    static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();

    /** A particle definition as the client reads it from {@code adapt_fx/particles/<path>.json}. */
    record Particle(String sprite, String family, String motion, int lifetime, double sizeStart, double sizeEnd,
                    String tint, boolean emissive, String fallback, int[] ramp) {
        JsonObject json() {
            JsonObject json = new JsonObject();
            json.addProperty("sprite", sprite);
            json.addProperty("motion", motion);
            json.addProperty("lifetime", lifetime);
            JsonArray size = new JsonArray();
            size.add(sizeStart);
            size.add(sizeEnd);
            json.add("size", size);
            json.addProperty("tint", tint);
            json.addProperty("emissive", emissive);
            if (fallback != null) {
                json.addProperty("fallback", fallback);
            }
            return json;
        }
    }

    /** One skill's style sheet. */
    record Style(String skill, int[] ramp, boolean emissive, List<String> sprites, Map<String, JsonObject> particles,
                 Map<String, JsonObject> sounds) {
    }

    final Map<String, JsonObject> particles;
    final Map<String, JsonObject> defaults;
    final JsonObject models;
    final Map<String, Style> styles;
    final Map<String, JsonObject> fragments;

    private ArtData(Map<String, JsonObject> particles, Map<String, JsonObject> defaults, JsonObject models,
                    Map<String, Style> styles, Map<String, JsonObject> fragments) {
        this.particles = particles;
        this.defaults = defaults;
        this.models = models;
        this.styles = styles;
        this.fragments = fragments;
    }

    static ArtData read(Path folder) throws IOException {
        Map<String, Style> styles = new TreeMap<>();
        for (Map.Entry<String, JsonObject> sheet : folder(folder.resolve("styles")).entrySet()) {
            styles.put(sheet.getKey(), style(sheet.getKey(), sheet.getValue()));
        }
        return new ArtData(entries(object(folder.resolve("particles.json"))), entries(object(folder.resolve("defaults.json"))),
                object(folder.resolve("models.json")), styles, folder(folder.resolve("lang")));
    }

    static JsonObject object(Path file) throws IOException {
        JsonElement element = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
        if (!element.isJsonObject()) {
            throw new IllegalArgumentException(file + " is not a JSON object");
        }
        return element.getAsJsonObject();
    }

    private static Map<String, JsonObject> folder(Path folder) throws IOException {
        Map<String, JsonObject> files = new TreeMap<>();
        if (!Files.isDirectory(folder)) {
            return files;
        }
        try (Stream<Path> listing = Files.list(folder)) {
            for (Path file : listing.sorted().toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith(".json")) {
                    files.put(name.substring(0, name.length() - 5), object(file));
                }
            }
        }
        return files;
    }

    private static Map<String, JsonObject> entries(JsonObject json) {
        Map<String, JsonObject> entries = new TreeMap<>();
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            entries.put(entry.getKey(), entry.getValue().getAsJsonObject());
        }
        return entries;
    }

    private static Style style(String skill, JsonObject json) {
        List<String> sprites = new ArrayList<>();
        if (json.has("sprites")) {
            for (JsonElement sprite : json.getAsJsonArray("sprites")) {
                String family = sprite.getAsString();
                if (!Pixels.FAMILIES.contains(family)) {
                    throw new IllegalArgumentException("styles/" + skill + ".json names an unknown sprite family " + family);
                }
                sprites.add(family);
            }
        }
        Map<String, JsonObject> particles = json.has("particles") ? entries(json.getAsJsonObject("particles")) : Map.of();
        Map<String, JsonObject> sounds = json.has("sounds") ? entries(json.getAsJsonObject("sounds")) : Map.of();
        return new Style(skill, Pixels.ramp(strings(json.getAsJsonArray("ramp"))), json.has("emissive") && json.get("emissive").getAsBoolean(),
                sprites, particles, sounds);
    }

    static List<String> strings(JsonArray array) {
        List<String> values = new ArrayList<>();
        for (JsonElement element : array) {
            values.add(element.getAsString());
        }
        return values;
    }

    /** A particle entry of a table or style sheet; {@code skill} supplies the ramp and emissive rule when it has one. */
    static Particle particle(String name, JsonObject json, Style skill) {
        String family = json.get("family").getAsString();
        if (!Pixels.FAMILIES.contains(family)) {
            throw new IllegalArgumentException(name + " names an unknown sprite family " + family);
        }
        int[] ramp = json.has("ramp") ? Pixels.ramp(strings(json.getAsJsonArray("ramp"))) : null;
        String sprite = ramp != null ? name.replace('/', '_') : skill != null ? skill.skill() + '_' + family : family;
        String tint = json.has("tint") ? json.get("tint").getAsString() : ramp != null || skill != null ? "none" : "skill";
        if (!List.of("none", "skill", "block", "caller").contains(tint)) {
            throw new IllegalArgumentException(name + " has an unknown tint " + tint);
        }
        String motion = json.get("motion").getAsString();
        if (!List.of("drift", "rise", "fall", "orbit", "spark", "ribbon", "decal", "glint", "flat", "streak").contains(motion)) {
            throw new IllegalArgumentException(name + " has an unknown motion " + motion);
        }
        JsonArray size = json.getAsJsonArray("size");
        boolean emissive = json.has("emissive") ? json.get("emissive").getAsBoolean() : skill != null && skill.emissive();
        String fallback = json.has("fallback") ? json.get("fallback").getAsString() : null;
        return new Particle(sprite, family, motion, json.get("lifetime").getAsInt(), size.get(0).getAsDouble(),
                size.get(1).getAsDouble(), tint, emissive, fallback, ramp);
    }
}
