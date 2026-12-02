package art.arcane.adapt.client.art;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.platform.value.Id;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * The dev-only preview command: {@code /adaptart play <cue|particle|palette> <id> [vanilla] [level=N] [every=T]
 * [loop] [key=value...]} plays at the crosshair, once or every {@code T} ticks, and {@code /adaptart stop} ends a loop.
 * It is offered only with {@code -Dadapt.art.preview=true}. The effects runtime supplies the {@link Target}.
 */
public final class ArtPreview {
    public static final String PROPERTY = "adapt.art.preview";
    private static final int DEFAULT_EVERY = 20;

    /** What a preview plays. */
    public enum Kind {
        CUE, PARTICLE, PALETTE
    }

    /**
     * One preview. For {@link Kind#PALETTE}, {@code id} is the skill and {@code vanilla} the particle whose swap plays;
     * otherwise {@code vanilla} is null.
     */
    public record Request(Kind kind, Id id, Id vanilla, int level, Map<String, String> args) {
        public Request {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
            args = Collections.unmodifiableMap(new LinkedHashMap<>(args));
        }
    }

    /** Plays a request at the player's crosshair; false when the id is unknown. */
    @FunctionalInterface
    public interface Target {
        boolean play(Request request);
    }

    private static volatile Target target;
    private static Request looping;
    private static int every = DEFAULT_EVERY;
    private static int age;
    private static boolean ticking;

    private ArtPreview() {
    }

    public static boolean enabled() {
        return Boolean.getBoolean(PROPERTY);
    }

    public static void target(Target value) {
        target = Objects.requireNonNull(value, "value");
    }

    /** The command tree for any command source; {@code feedback} shows a line to the player. */
    public static <S> LiteralArgumentBuilder<S> command(BiConsumer<S, String> feedback) {
        return LiteralArgumentBuilder.<S>literal("adaptart")
                .then(LiteralArgumentBuilder.<S>literal("stop").executes((CommandContext<S> context) -> {
                    stop();
                    feedback.accept(context.getSource(), "Preview stopped");
                    return 1;
                }))
                .then(LiteralArgumentBuilder.<S>literal("play")
                        .then(RequiredArgumentBuilder.<S, String>argument("request", StringArgumentType.greedyString())
                                .executes((CommandContext<S> context) -> {
                                    String result = run(StringArgumentType.getString(context, "request"));
                                    feedback.accept(context.getSource(), result);
                                    return 1;
                                })));
    }

    /** Parses and plays a request line, returning the line to show. */
    static String run(String line) {
        ParsedRequest parsed;
        try {
            parsed = parse(line);
        } catch (IllegalArgumentException invalid) {
            return invalid.getMessage();
        }
        Target current = target;
        if (current == null) {
            return "No effects runtime is loaded to play previews";
        }
        if (!current.play(parsed.request())) {
            return "Unknown " + parsed.request().kind().name().toLowerCase(Locale.ROOT) + " " + parsed.request().id();
        }
        if (parsed.loop()) {
            loop(parsed.request(), parsed.every());
            return "Looping every " + parsed.every() + " ticks";
        }
        return "Played";
    }

    record ParsedRequest(Request request, boolean loop, int every) {
    }

    static ParsedRequest parse(String line) {
        String[] words = line.trim().split("\\s+");
        if (words.length < 2) {
            throw new IllegalArgumentException("Usage: play <cue|particle|palette> <id> [vanilla] [level=N] [every=T] [loop]");
        }
        Kind kind;
        try {
            kind = Kind.valueOf(words[0].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new IllegalArgumentException("Unknown kind " + words[0] + "; use cue, particle or palette");
        }
        Id id = id(words[1]);
        int next = 2;
        Id vanilla = null;
        if (kind == Kind.PALETTE) {
            if (words.length < 3) {
                throw new IllegalArgumentException("A palette preview names the skill and the vanilla particle");
            }
            vanilla = Id.tryParse(words[2].contains(":") ? words[2] : "minecraft:" + words[2]);
            if (vanilla == null) {
                throw new IllegalArgumentException("Not a particle id: " + words[2]);
            }
            next = 3;
        }
        int level = 1;
        int interval = DEFAULT_EVERY;
        boolean loop = false;
        Map<String, String> args = new LinkedHashMap<>();
        for (int index = next; index < words.length; index++) {
            String word = words[index];
            int equals = word.indexOf('=');
            if (word.equals("loop")) {
                loop = true;
            } else if (equals <= 0) {
                throw new IllegalArgumentException("Expected key=value, got " + word);
            } else {
                String key = word.substring(0, equals);
                String value = word.substring(equals + 1);
                switch (key) {
                    case "level" -> level = number(key, value, 1, 1000);
                    case "every" -> {
                        interval = number(key, value, 1, 1200);
                        loop = true;
                    }
                    default -> args.put(key, value);
                }
            }
        }
        return new ParsedRequest(new Request(kind, id, vanilla, level, args), loop, interval);
    }

    private static Id id(String text) {
        Id id = text.contains(":") ? Id.tryParse(text) : Id.tryParseAdapt(text);
        if (id == null) {
            throw new IllegalArgumentException("Not an id: " + text);
        }
        return id;
    }

    private static int number(String key, String value, int min, int max) {
        try {
            int number = Integer.parseInt(value);
            if (number >= min && number <= max) {
                return number;
            }
        } catch (NumberFormatException ignored) {
        }
        throw new IllegalArgumentException(key + " must be a whole number from " + min + " to " + max);
    }

    private static synchronized void loop(Request request, int interval) {
        looping = request;
        every = interval;
        age = 0;
        AdaptClient client = AdaptClient.instance();
        if (!ticking && client != null) {
            ticking = true;
            client.onTick(ArtPreview::tick);
        }
    }

    static synchronized void stop() {
        looping = null;
    }

    private static synchronized void tick() {
        Target current = target;
        if (looping == null || current == null) {
            return;
        }
        age++;
        if (age % every == 0 && !current.play(looping)) {
            looping = null;
        }
    }
}
