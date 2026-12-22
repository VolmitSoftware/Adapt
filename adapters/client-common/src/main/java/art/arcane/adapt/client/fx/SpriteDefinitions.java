package art.arcane.adapt.client.fx;

import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Particle definitions drawn by {@code adapt:sprite}: {@code adapt_fx/particles/<name>.json} names a sprite set, motion,
 * lifetime, size curve and tint, and {@code adapt_fx/sprites.json} places each set in the sprite list of
 * {@code particles/sprite.json}. Off until a loader registers the sprite particle provider.
 */
public final class SpriteDefinitions {
    /**
     * Largest half-width in blocks a sprite reaches, near vanilla particle size; a flat decal such as a ring or a slash a
     * little more. Larger sizes in a definition, or a definition times its spawn scale, are clamped: anything bigger is
     * geometry, not a sprite.
     */
    static final float MAX_SIZE = 0.2F;
    static final float MAX_DECAL_SIZE = 0.3F;
    /**
     * Sprites the protected Chronos shades draw with, and the cap each was drawn at before sprites were held to vanilla
     * size; those looks never shrink.
     */
    private static final Map<Id, Float> PROTECTED = Map.of(Id.adapt("afterimage"), 0.5F);
    private static final Map<Id, Optional<Definition>> LOADED = new ConcurrentHashMap<>();
    private static volatile JsonObject index;
    private static volatile boolean enabled;

    /** One definition with its frame range in the sprite list. */
    public record Definition(int first, int count, String motion, int lifetime, float sizeStart, float sizeEnd, float cap,
                             String tint, boolean emissive) {
    }

    private SpriteDefinitions() {
    }

    /** Called by the loader that registered the provider for {@code adapt:sprite}. */
    public static void enable() {
        enabled = true;
    }

    public static boolean has(Id particle) {
        return definition(particle) != null;
    }

    /** The definition of {@code particle}, or null when sprites are off or no pack defines it. */
    public static Definition definition(Id particle) {
        if (!enabled || particle == null) {
            return null;
        }
        return LOADED.computeIfAbsent(particle, (Id id) -> Optional.ofNullable(load(id))).orElse(null);
    }

    /** The number of frames in the sprite list. */
    public static int total() {
        JsonObject sets = sets();
        int total = 0;
        for (Map.Entry<String, JsonElement> entry : sets.entrySet()) {
            JsonObject set = entry.getValue().getAsJsonObject();
            total = Math.max(total, set.get("first").getAsInt() + set.get("count").getAsInt());
        }
        return total;
    }

    /** Drops loaded definitions after a resource reload. */
    public static void clear() {
        LOADED.clear();
        index = null;
    }

    static Definition parse(Id id, JsonObject particle, JsonObject sets) {
        JsonElement set = sets.get(particle.get("sprite").getAsString());
        if (set == null || !set.isJsonObject()) {
            return null;
        }
        JsonArray size = particle.has("size") ? particle.getAsJsonArray("size") : null;
        String motion = particle.has("motion") ? particle.get("motion").getAsString() : "drift";
        float cap = cap(id, motion);
        float start = Math.min(cap, size != null && size.size() > 0 ? size.get(0).getAsFloat() : 0.2F);
        float end = Math.min(cap, size != null && size.size() > 1 ? size.get(1).getAsFloat() : start);
        return new Definition(set.getAsJsonObject().get("first").getAsInt(), set.getAsJsonObject().get("count").getAsInt(),
                motion,
                particle.has("lifetime") ? Math.max(1, particle.get("lifetime").getAsInt()) : 20, start, end, cap,
                particle.has("tint") && !particle.get("tint").isJsonNull() ? particle.get("tint").getAsString() : "none",
                particle.has("emissive") && particle.get("emissive").getAsBoolean());
    }

    /** The largest half-width the sprite {@code particle} of {@code motion} reaches. */
    static float cap(Id particle, String motion) {
        Float shade = PROTECTED.get(particle);
        return shade != null ? shade : cap(motion);
    }

    /** The largest half-width a sprite of {@code motion} reaches. */
    static float cap(String motion) {
        return motion.equals("decal") || oriented(motion) ? MAX_DECAL_SIZE : MAX_SIZE;
    }

    /** Whether {@code motion} lays the sprite in the world along its spawn velocity instead of facing the camera. */
    static boolean oriented(String motion) {
        return motion.equals("flat") || motion.equals("streak");
    }

    /**
     * Opacity of an oriented sprite {@code progress} (0 to 1) through its life: in over the first quarter, out over the
     * last, so one laid every three quarters of a lifetime holds a steady look.
     */
    static float fade(float progress) {
        float clamped = Math.max(0.0F, Math.min(1.0F, progress));
        return Math.min(1.0F, Math.min(clamped, 1.0F - clamped) * 4.0F);
    }

    private static Definition load(Id particle) {
        try {
            String text = ClientFx.asset(Id.of(particle.namespace(), "adapt_fx/particles/" + particle.path() + ".json"));
            return text == null ? null : parse(particle, JsonParser.parseString(text).getAsJsonObject(), sets());
        } catch (RuntimeException malformed) {
            return null;
        }
    }

    private static JsonObject sets() {
        JsonObject current = index;
        if (current == null) {
            JsonObject loaded = new JsonObject();
            try {
                String text = ClientFx.asset(Id.adapt("adapt_fx/sprites.json"));
                if (text != null) {
                    loaded = JsonParser.parseString(text).getAsJsonObject();
                }
            } catch (RuntimeException malformed) {
                loaded = new JsonObject();
            }
            index = loaded;
            current = loaded;
        }
        return current;
    }
}
