package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRenderer;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every coded cue draws something: a particle or a world mesh. A cue may draw nothing only when {@code cue-coverage.tsv}
 * lists it as {@code sound} (sound only on purpose), {@code pending} (a spec row gives it a drawing that has not landed)
 * or {@code unreached} (it draws only with live world state). Each run tries the cue one-shot and attached, with no
 * arguments and with the arguments its server calls send. Every cue the server names has a drawing, coded or JSON.
 */
class CueCoverageTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);
    private static final int MAX_TICKS = 40;
    /** Fewer resolved names than this means the source scan broke, not that every name has a drawing. */
    private static final int LEAST_NAMES = 1000;
    private static final List<String> KINDS = List.of("sound", "pending", "unreached");
    private static final List<String[]> LISTED = CueSources.table("/fx/cue-coverage.tsv");
    private static Map<Id, CueSet.Coded> coded;
    private static Map<Id, FxArgs> samples;
    private static Set<Id> blank;
    /** Each cue the server sources name with the first place that names it. */
    private static Map<Id, String> named;

    /** Counts what a drawing puts in the world. */
    private static final class Counter implements CueKit.Sink {
        private int drawn;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn++;
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
        }

        @Override
        public boolean known(Id particle) {
            return true;
        }

        @Override
        public double density() {
            return 1.0D;
        }

        @Override
        public Vec3 motion(int entityId) {
            return null;
        }

        @Override
        public Vec3 look(int entityId) {
            return null;
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return false;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            drawn++;
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            drawn++;
        }
    }

    @BeforeAll
    static void register() {
        SkillCues.registerAll();
        CueSources sources = CueSources.read();
        Set<String> skills = new HashSet<>();
        for (CueSources.Registration registration : sources.registrations()) {
            skills.add(registration.skill());
        }
        coded = new HashMap<>();
        for (Map.Entry<Id, CueRenderer> entry : CueRuntime.coded().entrySet()) {
            String path = entry.getKey().toString().substring(entry.getKey().toString().indexOf(':') + 1);
            boolean shipped = skills.contains(path.substring(0, Math.max(0, path.indexOf('/'))));
            if (entry.getValue() instanceof CueSet.Coded cue && shipped) {
                coded.put(entry.getKey(), cue);
            }
        }
        named = sources.named();
        samples = samples(sources.calls());
        blank = new TreeSet<>((Id a, Id b) -> a.toString().compareTo(b.toString()));
        for (Map.Entry<Id, CueSet.Coded> entry : coded.entrySet()) {
            if (!draws(entry.getKey(), entry.getValue())) {
                blank.add(entry.getKey());
            }
        }
    }

    /** One argument set per cue holding every key its server calls write, each with a typical value of its type. */
    private static Map<Id, FxArgs> samples(List<CueSources.Call> calls) {
        Map<Id, FxArgs.Builder> builders = new HashMap<>();
        for (CueSources.Call call : calls) {
            FxArgs.Builder builder = builders.computeIfAbsent(call.cue(), (Id ignored) -> FxArgs.builder());
            for (Map.Entry<String, String> key : call.keys().entrySet()) {
                switch (key.getValue()) {
                    case "number" -> builder.number(key.getKey(), 0.6D);
                    case "integer" -> builder.integer(key.getKey(), 4);
                    case "flag" -> builder.flag(key.getKey(), true);
                    case "vector" -> builder.vector(key.getKey(), ANCHOR.add(0.6D, 0.5D, 0.8D));
                    case "color" -> builder.color(key.getKey(), new Rgb(200, 120, 60));
                    case "id" -> builder.id(key.getKey(), Id.minecraft("stone"));
                    case "entity" -> builder.entity(key.getKey(), new UUID(1L, 2L));
                    default -> builder.text(key.getKey(), "sample");
                }
            }
        }
        Map<Id, FxArgs> built = new HashMap<>();
        builders.forEach((Id cue, FxArgs.Builder builder) -> built.put(cue, builder.build()));
        return built;
    }

    private static boolean draws(Id id, CueSet.Coded cue) {
        List<FxArgs> argSets = new ArrayList<>();
        argSets.add(FxArgs.EMPTY);
        if (samples.containsKey(id)) {
            argSets.add(samples.get(id));
        }
        for (FxArgs args : argSets) {
            for (boolean attached : new boolean[]{false, true}) {
                int lifetime = cue.ticks(args);
                int ticks = attached ? MAX_TICKS : Math.min(MAX_TICKS, lifetime);
                Counter counter = new Counter();
                try {
                    for (int age = 0; age < ticks && counter.drawn == 0; age++) {
                        cue.drawing().draw(new CueKit(counter, age, lifetime, attached, ANCHOR, args, -1,
                                Id.adapt(id.path().substring(0, Math.max(0, id.path().indexOf('/')))), new Random(5)));
                    }
                } catch (RuntimeException | LinkageError unreadable) {
                    continue;
                }
                if (counter.drawn > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void theScanReadsTheCueNamesOfTheServer() {
        assertTrue(named.size() >= LEAST_NAMES, "only " + named.size() + " server cue names resolved");
    }

    @Test
    void everyCueTheServerNamesHasADrawing() {
        List<String> missing = new ArrayList<>();
        named.forEach((Id cue, String site) -> {
            String json = "/assets/" + cue.namespace() + "/adapt_fx/cues/" + cue.path() + ".json";
            if (!CueRuntime.coded(cue) && CueCoverageTest.class.getResource(json) == null) {
                missing.add(cue + "\t" + site);
            }
        });

        assertTrue(missing.isEmpty(), missing.size() + " cues have no drawing, so a client with the mod sees and hears "
                + "nothing; register one for each or drop the name:\n" + String.join("\n", missing));
    }

    @Test
    void everyCodedCueDrawsUnlessListed() {
        Set<String> allowed = new TreeSet<>();
        for (String kind : KINDS) {
            allowed.addAll(CueSources.column(LISTED, kind, 1));
        }
        List<String> unlisted = new ArrayList<>();
        for (Id id : blank) {
            if (!allowed.contains(id.toString())) {
                unlisted.add(id.toString());
            }
        }

        assertTrue(unlisted.isEmpty(), unlisted.size() + " cues draw nothing; give each a drawing, or list it in "
                + "cue-coverage.tsv as sound only on purpose:\n" + String.join("\n", unlisted));
    }

    @Test
    void aListedCueThatNowDrawsLeavesTheList() {
        List<String> stale = new ArrayList<>();
        for (String kind : KINDS) {
            for (String cue : CueSources.column(LISTED, kind, 1)) {
                Id id = Id.parse(cue);
                if (!coded.containsKey(id) || !blank.contains(id)) {
                    stale.add(kind + "\t" + cue);
                }
            }
        }

        assertTrue(stale.isEmpty(), stale.size() + " listed cues now draw or are gone; remove them from cue-coverage.tsv:\n"
                + String.join("\n", stale));
    }
}
