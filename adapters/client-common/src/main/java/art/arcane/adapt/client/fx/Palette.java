package art.arcane.adapt.client.fx;

import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-skill particle substitutions from {@code assets/<ns>/adapt_fx/palette/<skill>.json}: a map from a vanilla
 * particle id to the particle the skill draws instead, with an optional tint, plus the skill's {@code color}. A pair
 * ability tries its lead skill, then its partner, then the default palette. A substitute this client has no particle
 * for leaves the vanilla particle in place. Sprites whose definition takes the skill tint are drawn white, so any
 * such sprite without a tint of its own takes the skill's colour here.
 */
public final class Palette {
    /** The palette every skill falls back to, {@code adapt_fx/palette/default.json}. */
    public static final Id DEFAULT = Id.adapt("default");
    private static final Map<Id, Sheet> LOADED = new ConcurrentHashMap<>();

    /** The particle a swap draws and its tint, or a null tint to take the skill colour. */
    record Swap(Id particle, Rgb tint) {
    }

    /** One skill's palette: its colour, or null, and its swaps by vanilla particle. */
    record Sheet(Rgb color, Map<Id, Swap> swaps) {
        static final Sheet EMPTY = new Sheet(null, Collections.emptyMap());
    }

    private Palette() {
    }

    /** The particle {@code skill} draws for {@code spec}, or {@code spec} when no palette names one this client has. */
    public static ParticleSpec resolve(Id skill, Id partner, ParticleSpec spec) {
        return resolve(skill, partner, spec, null);
    }

    /**
     * As {@link #resolve(Id, Id, ParticleSpec)}; a colour equal to {@code standard}, the one the server fills in for
     * particles given none, counts as none, so a sprite standing in for such a particle takes the palette colour.
     */
    public static ParticleSpec resolve(Id skill, Id partner, ParticleSpec spec, Rgb standard) {
        Swap swap = swap(skill, spec.type());
        if (swap == null) {
            swap = swap(partner, spec.type());
        }
        if (swap == null) {
            swap = swap(DEFAULT, spec.type());
        }
        if (swap == null || swap.particle().equals(spec.type()) || !ClientFx.particleKnown(swap.particle())) {
            return tinted(skill, partner, spec);
        }
        String tint = sprite(swap.particle());
        Rgb carried = carried(spec.data());
        if (carried != null && carried.equals(standard)) {
            carried = null;
        }
        ParticleData data = swap.tint() != null ? new ParticleData.Color(swap.tint())
                : carried != null && ("skill".equals(tint) || "caller".equals(tint)) ? new ParticleData.Color(carried) : ParticleData.NONE;
        return tinted(skill, partner, new ParticleSpec(swap.particle(), data));
    }

    /**
     * {@code spec} with the colour of {@code skill}, else of {@code partner}, when it is a sprite that takes the skill
     * tint and carries no colour of its own; otherwise {@code spec} unchanged.
     */
    public static ParticleSpec tinted(Id skill, Id partner, ParticleSpec spec) {
        if (spec.data() instanceof ParticleData.Color || spec.data() instanceof ParticleData.Dust || !"skill".equals(sprite(spec.type()))) {
            return spec;
        }
        Rgb color = color(skill);
        if (color == null) {
            color = color(partner);
        }
        return color == null ? spec : new ParticleSpec(spec.type(), new ParticleData.Color(color));
    }

    /** The colour a vanilla particle's data gives it, which a tinted sprite standing in for it keeps; null for none. */
    private static Rgb carried(ParticleData data) {
        if (data instanceof ParticleData.Color color) {
            return color.color();
        }
        if (data instanceof ParticleData.Dust dust) {
            return dust.color();
        }
        return data instanceof ParticleData.DustTransition transition ? transition.from() : null;
    }

    /** The colour {@code skill}'s palette gives its tinted sprites, or null when it names none. */
    public static Rgb color(Id skill) {
        return skill == null ? null : sheet(skill).color();
    }

    /** Drops every loaded palette, so the next shape reads them again. */
    public static void clear() {
        LOADED.clear();
    }

    private static Swap swap(Id skill, Id particle) {
        return skill == null ? null : sheet(skill).swaps().get(particle);
    }

    private static Sheet sheet(Id skill) {
        return LOADED.computeIfAbsent(skill, Palette::load);
    }

    /** The tint mode of sprite {@code particle}'s definition, or null when it is not a sprite. */
    private static String sprite(Id particle) {
        SpriteDefinitions.Definition definition = SpriteDefinitions.definition(particle);
        return definition == null ? null : definition.tint();
    }

    /**
     * Reads {@code {"color": "#rrggbb", "swaps": [{"vanilla": id, "particle": id, "tint": "#rrggbb"}]}}, or a plain
     * object of vanilla id to particle id.
     */
    static Sheet parse(String json) {
        if (json == null || json.isBlank()) {
            return Sheet.EMPTY;
        }
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonObject()) {
            return Sheet.EMPTY;
        }
        JsonObject object = root.getAsJsonObject();
        Map<Id, Swap> mapping = new HashMap<>();
        if (object.has("swaps") && object.get("swaps").isJsonArray()) {
            for (JsonElement element : object.getAsJsonArray("swaps")) {
                if (element.isJsonObject()) {
                    JsonObject swap = element.getAsJsonObject();
                    put(mapping, swap.get("vanilla"), swap.get("particle"), rgb(swap.get("tint")));
                }
            }
            return new Sheet(rgb(object.get("color")), Collections.unmodifiableMap(mapping));
        }
        JsonObject particles = object.has("particles") && object.get("particles").isJsonObject()
                ? object.getAsJsonObject("particles") : object;
        for (Map.Entry<String, JsonElement> entry : particles.entrySet()) {
            put(mapping, new JsonPrimitive(entry.getKey()), entry.getValue(), null);
        }
        return new Sheet(null, Collections.unmodifiableMap(mapping));
    }

    private static void put(Map<Id, Swap> mapping, JsonElement from, JsonElement to, Rgb tint) {
        if (from == null || to == null || !from.isJsonPrimitive() || !to.isJsonPrimitive()) {
            return;
        }
        Id vanilla = Id.tryParse(from.getAsString());
        Id particle = Id.tryParse(to.getAsString());
        if (vanilla != null && particle != null) {
            mapping.put(vanilla, new Swap(particle, tint));
        }
    }

    private static Rgb rgb(JsonElement value) {
        if (value == null || !value.isJsonPrimitive()) {
            return null;
        }
        String text = value.getAsString();
        if (!text.matches("#[0-9a-fA-F]{6}")) {
            return null;
        }
        return Rgb.of(Integer.parseInt(text.substring(1), 16));
    }

    private static Sheet load(Id skill) {
        try {
            return parse(ClientFx.asset(Id.of(skill.namespace(), "adapt_fx/palette/" + skill.path() + ".json")));
        } catch (RuntimeException malformed) {
            return Sheet.EMPTY;
        }
    }
}
