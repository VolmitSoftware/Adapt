package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxShape;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A data-driven cue from {@code assets/<ns>/adapt_fx/cues/<path>.json}: steps that draw a shape or play a sound at a
 * tick, optionally repeating. A number may name a cue argument as {@code "$name"} or {@code "$name|default"};
 * {@code "$age"} is the cue's age in ticks.
 */
public final class CueDefinition implements CueRenderer {
    private static final int DEFAULT_LIFETIME = 1;

    private final int lifetime;
    private final List<Step> steps;

    private CueDefinition(int lifetime, List<Step> steps) {
        this.lifetime = lifetime;
        this.steps = List.copyOf(steps);
    }

    /** Draws or sounds one point of the cue; the expander and the sound player are the defaults in the world. */
    public interface Output {
        void shape(FxShape shape, Vec3 at, Id skill);

        void sound(Id sound, Vec3 at, float volume, float pitch);
    }

    private static final Output WORLD = new Output() {
        @Override
        public void shape(FxShape shape, Vec3 at, Id skill) {
            ParticleSpec spec = Palette.resolve(skill, null, shape.particle());
            ShapeExpander.expand(shape, at, ShapeExpander.density().scale(), ThreadLocalRandom.current(),
                    (double x, double y, double z, double vx, double vy, double vz) -> ClientFx.particle(spec, false, x, y, z, vx, vy, vz));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            ClientFx.sound(sound, at.x(), at.y(), at.z(), volume, pitch);
        }
    };

    public static CueDefinition parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        int lifetime = root.has("lifetime") ? root.get("lifetime").getAsInt() : DEFAULT_LIFETIME;
        List<Step> steps = new ArrayList<>();
        JsonArray array = root.has("steps") ? root.getAsJsonArray("steps") : new JsonArray();
        for (JsonElement element : array) {
            steps.add(Step.parse(element.getAsJsonObject()));
        }
        return new CueDefinition(Math.max(1, lifetime), steps);
    }

    @Override
    public boolean tick(CueInstance cue) {
        return run(cue.age(), cue.attached(), cue.anchor(), cue.args(), cue.skill(), WORLD);
    }

    /** Runs the steps due at {@code age}; false once a one-shot cue has outlived its lifetime. */
    public boolean run(int age, boolean attached, Vec3 anchor, FxArgs args, Id skill, Output output) {
        if (anchor != null) {
            for (Step step : steps) {
                if (step.due(age, attached)) {
                    step.play(anchor, age, args, skill, output);
                }
            }
        }
        return attached || age + 1 < lifetime;
    }

    private record Step(int at, int every, int until, JsonObject shape, JsonObject sound) {
        static Step parse(JsonObject object) {
            int at = object.has("at") ? object.get("at").getAsInt() : 0;
            int every = object.has("every") ? object.get("every").getAsInt() : 0;
            int until = object.has("until") ? object.get("until").getAsInt() : Integer.MAX_VALUE;
            JsonObject shape = object.has("shape") ? object.getAsJsonObject("shape") : null;
            JsonObject sound = object.has("sound") ? object.getAsJsonObject("sound") : null;
            return new Step(at, Math.max(0, every), until, shape, sound);
        }

        boolean due(int age, boolean attached) {
            if (age < at || age > until) {
                return false;
            }
            return age == at || (every > 0 && (age - at) % every == 0);
        }

        void play(Vec3 anchor, int age, FxArgs args, Id skill, Output output) {
            if (shape != null) {
                FxShape built = buildShape(shape, age, args);
                if (built != null) {
                    output.shape(built, anchor, skill);
                }
            }
            if (sound != null && sound.has("id")) {
                Id id = Id.tryParse(text(sound.get("id"), args));
                if (id != null) {
                    output.sound(id, anchor, (float) number(sound, "volume", 1.0D, age, args),
                            (float) number(sound, "pitch", 1.0D, age, args));
                }
            }
        }
    }

    static FxShape buildShape(JsonObject shape, int age, FxArgs args) {
        String type = shape.has("type") ? shape.get("type").getAsString().toLowerCase(Locale.ROOT) : "burst";
        ParticleSpec particle = particle(shape, args);
        if (particle == null) {
            return null;
        }
        switch (type) {
            case "point":
                return new FxShape.Point(particle, count(shape, "count", 1, age, args), number(shape, "x", 0, age, args),
                        number(shape, "y", 0, age, args), number(shape, "z", 0, age, args), number(shape, "spread", 0, age, args),
                        number(shape, "speed", 0, age, args));
            case "ring":
                return new FxShape.Ring(particle, number(shape, "radius", 1, age, args), count(shape, "points", 16, age, args),
                        number(shape, "y", 0, age, args));
            case "arc":
                return new FxShape.Arc(particle, number(shape, "radius", 1, age, args), count(shape, "points", 12, age, args),
                        Math.toRadians(number(shape, "yaw", 0, age, args)), Math.toRadians(number(shape, "span", 90, age, args)),
                        number(shape, "y", 0, age, args));
            case "helix":
                return new FxShape.Helix(particle, number(shape, "radius", 1, age, args), number(shape, "height", 2, age, args),
                        count(shape, "points", 24, age, args), Math.toRadians(number(shape, "phase", 0, age, args)));
            case "orbit":
                return new FxShape.Orbit(particle, count(shape, "arms", 3, age, args), number(shape, "radius", 1, age, args),
                        Math.toRadians(number(shape, "angle", 0, age, args)), number(shape, "y", 0, age, args));
            case "line":
                return new FxShape.Line(particle, number(shape, "x", 0, age, args), number(shape, "y", 0, age, args),
                        number(shape, "z", 0, age, args), count(shape, "points", 8, age, args));
            case "column":
                return new FxShape.Column(particle, count(shape, "count", 8, age, args), number(shape, "height", 2, age, args));
            case "dome":
                return new FxShape.Dome(particle, number(shape, "radius", 2, age, args), count(shape, "points", 32, age, args));
            case "trail":
                return new FxShape.Trail(particle, number(shape, "x", 0, age, args), number(shape, "y", 1, age, args),
                        number(shape, "z", 0, age, args), number(shape, "length", 1, age, args), count(shape, "points", 8, age, args));
            default:
                return new FxShape.Burst(particle, count(shape, "count", 8, age, args), number(shape, "spread", 0.3D, age, args));
        }
    }

    private static ParticleSpec particle(JsonObject shape, FxArgs args) {
        Id type = shape.has("particle") ? Id.tryParse(text(shape.get("particle"), args)) : Id.minecraft("crit");
        if (type == null) {
            return null;
        }
        Rgb color = shape.has("color") ? color(shape.get("color"), args) : null;
        if (color == null) {
            return ParticleSpec.of(type);
        }
        if (type.equals(Id.minecraft("dust"))) {
            return new ParticleSpec(type, new ParticleData.Dust(color, shape.has("size") ? shape.get("size").getAsFloat() : 1.0F));
        }
        return new ParticleSpec(type, new ParticleData.Color(color));
    }

    private static Rgb color(JsonElement element, FxArgs args) {
        String text = element.getAsString();
        if (text.startsWith("$")) {
            return args.color(text.substring(1), null);
        }
        if (text.startsWith("#") && text.length() == 7) {
            try {
                return Rgb.of(Integer.parseInt(text.substring(1), 16));
            } catch (NumberFormatException malformed) {
                return null;
            }
        }
        return null;
    }

    private static String text(JsonElement element, FxArgs args) {
        String text = element.getAsString();
        if (!text.startsWith("$")) {
            return text;
        }
        Id id = args.id(text.substring(1), null);
        return id == null ? args.text(text.substring(1), "") : id.toString();
    }

    private static int count(JsonObject object, String name, int fallback, int age, FxArgs args) {
        return (int) Math.max(0, Math.min(ShapeExpander.MAX_POINTS, Math.round(number(object, name, fallback, age, args))));
    }

    static double number(JsonObject object, String name, double fallback, int age, FxArgs args) {
        if (!object.has(name)) {
            return fallback;
        }
        JsonElement element = object.get(name);
        if (!element.isJsonPrimitive()) {
            return fallback;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (primitive.isNumber()) {
            return primitive.getAsDouble();
        }
        String text = primitive.getAsString();
        if (!text.startsWith("$")) {
            return fallback;
        }
        int bar = text.indexOf('|');
        String key = text.substring(1, bar < 0 ? text.length() : bar);
        double otherwise = fallback;
        if (bar >= 0) {
            try {
                otherwise = Double.parseDouble(text.substring(bar + 1));
            } catch (NumberFormatException malformed) {
                otherwise = fallback;
            }
        }
        if (key.equals("age")) {
            return age;
        }
        return args.number(key, otherwise);
    }
}
