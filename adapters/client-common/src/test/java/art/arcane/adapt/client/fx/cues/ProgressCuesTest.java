package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.ProgressMagic;
import art.arcane.adapt.api.fx.ProgressMagic.Spark;
import art.arcane.adapt.api.fx.ProgressMagic.Wake;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProgressCuesTest {
    private static final Id LINE = Shells.texture("line");
    private static final Id STAR = Shells.texture("star");

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    /** Everything one full cue draws: colours by texture and every particle. */
    private record Drawing(Map<Id, Set<Integer>> colours, List<ParticleSpec> particles) {
        Set<Integer> all() {
            Set<Integer> all = new HashSet<>();
            colours.values().forEach(all::addAll);
            return all;
        }
    }

    private static Drawing play(ProgressMagic magic, FxArgs args) {
        Recorder recorder = new Recorder();
        Map<Id, Set<Integer>> colours = new HashMap<>();
        for (int tick = 0; tick < magic.ticks(); tick++) {
            ProgressCues.draw(new CueKit(recorder, tick, magic.ticks(), false, Vec3.ZERO, args, -1, null, new Random(1)), magic);
            for (WorldMeshes.Batch batch : WorldMeshes.frame(0, 2, 6, 0.5F)) {
                Set<Integer> seen = colours.computeIfAbsent(batch.texture(), (Id ignored) -> new HashSet<>());
                for (int colour : batch.colors()) {
                    if (colour >>> 24 > 0) {
                        seen.add(colour & 0xFFFFFF);
                    }
                }
            }
            WorldMeshes.tick();
        }
        WorldMeshes.tick();
        assertTrue(WorldMeshes.frame(0, 2, 6, 1).isEmpty());
        return new Drawing(colours, recorder.particles);
    }

    private static FxArgs rank(String skill) {
        return FxArgs.builder().integer("level", 3).id("skill", Id.adapt(skill)).build();
    }

    @Test
    void foragersTableDrawsItsLeafStrokeInLeafGreenInsteadOfIvoryStars() {
        FxArgs args = FxArgs.builder().id("skill", Id.adapt("herbalism")).id("mastery", Id.adapt("herbalism/foragers_table")).build();
        Drawing drawing = play(ProgressMagic.LEVEL_UP, args);
        assertTrue(drawing.colours().get(LINE).contains(SkillMaterial.HERBALISM.primary().packed()));
        assertFalse(drawing.all().contains(ProgressMagic.IVORY));
        assertFalse(drawing.colours().containsKey(STAR), "leaf motes are leaf cards, not stars");
        assertTrue(drawing.colours().containsKey(Shells.texture("petal")));
    }

    @Test
    void aRankKeepsItsGoldAnswerButDrawsEveryMoteAsTheSkillsWake() {
        Drawing drawing = play(ProgressMagic.LEVEL_UP, rank("herbalism"));
        Set<Integer> lines = drawing.colours().get(LINE);
        assertTrue(lines.contains(SkillMaterial.HERBALISM.primary().packed()));
        assertTrue(lines.contains(ProgressMagic.GOLD));
        assertFalse(drawing.colours().containsKey(STAR));
        assertTrue(drawing.colours().containsKey(Shells.texture("petal")));
    }

    @Test
    void tamingMasterworkKeepsItsGoldAnswerBesideTheHideStroke() {
        Drawing drawing = play(ProgressMagic.MASTERWORK, FxArgs.builder().id("skill", Id.adapt("taming")).build());
        Set<Integer> lines = drawing.colours().get(LINE);
        assertTrue(lines.contains(SkillMaterial.TAMING.primary().packed()));
        assertTrue(lines.contains(ProgressMagic.GOLD));
    }

    @Test
    void aPairedRankAnswersInThePartnersMaterialNotGenericGold() {
        FxArgs args = FxArgs.builder().integer("level", 2).id("skill", Id.adapt("herbalism"))
                .id("lead", Id.adapt("herbalism")).id("partner", Id.adapt("swords")).build();
        Set<Integer> lines = play(ProgressMagic.LEVEL_UP, args).colours().get(LINE);
        assertTrue(lines.contains(SkillMaterial.HERBALISM.primary().packed()));
        assertTrue(lines.contains(SkillMaterial.SWORDS.primary().packed()));
        assertFalse(lines.contains(ProgressMagic.GOLD));
    }

    @Test
    void witherboundDrawsCrustWithASoulCoreWhileFireproofStaysEmber() {
        FxArgs wither = FxArgs.builder().id("skill", Id.adapt("nether")).id("mastery", Id.adapt("nether/witherbound")).build();
        Set<Integer> witherLines = play(ProgressMagic.LEVEL_UP, wither).colours().get(LINE);
        assertTrue(witherLines.contains(SkillMaterial.NETHER_CRUST.packed()));
        assertTrue(witherLines.contains(SkillMaterial.NETHER_SOUL.packed()));
        assertFalse(witherLines.contains(SkillMaterial.NETHER.primary().packed()));
        FxArgs fire = FxArgs.builder().id("skill", Id.adapt("nether")).id("mastery", Id.adapt("nether/fireproof")).build();
        Set<Integer> fireLines = play(ProgressMagic.LEVEL_UP, fire).colours().get(LINE);
        assertTrue(fireLines.contains(SkillMaterial.NETHER.primary().packed()));
        assertFalse(fireLines.contains(SkillMaterial.NETHER_SOUL.packed()));
    }

    @Test
    void witherboundShedsAFewAshFlakesAndGreySparksWhileOtherAshStrokesShedNone() {
        FxArgs wither = FxArgs.builder().id("skill", Id.adapt("nether")).id("mastery", Id.adapt("nether/witherbound")).build();
        Drawing drawing = play(ProgressMagic.LEVEL_UP, wither);
        List<ParticleSpec> ash = drawing.particles().stream().filter(spec -> spec.type().equals(Id.adapt("ash_fall"))).toList();
        assertFalse(ash.isEmpty());
        assertTrue(ash.size() <= 6, ash.size() + " flakes");
        assertTrue(drawing.all().contains(ProgressCues.WITHER_ASH));
        for (String other : List.of("tragoul/bonecaller", "excavation/gravediggers_lot", "chronos/still_point")) {
            String skill = other.substring(0, other.indexOf('/'));
            FxArgs args = FxArgs.builder().id("skill", Id.adapt(skill)).id("mastery", Id.adapt(other)).build();
            Drawing still = play(ProgressMagic.LEVEL_UP, args);
            assertTrue(still.particles().isEmpty(), other);
            assertFalse(still.all().contains(ProgressCues.WITHER_ASH), other);
        }
    }

    @Test
    void stormlordStrokeEndsWithTwoElectricSparksAndOtherStrokesWithNone() {
        FxArgs storm = FxArgs.builder().id("skill", Id.adapt("seaborne")).id("mastery", Id.adapt("seaborne/stormlord")).build();
        List<ParticleSpec> sparks = play(ProgressMagic.LEVEL_UP, storm).particles();
        assertEquals(2, sparks.size());
        assertTrue(sparks.stream().allMatch(spec -> spec.type().equals(Id.minecraft("electric_spark"))));
        FxArgs tide = FxArgs.builder().id("skill", Id.adapt("seaborne")).id("mastery", Id.adapt("seaborne/tideguard")).build();
        assertTrue(play(ProgressMagic.LEVEL_UP, tide).particles().isEmpty());
    }

    @Test
    void aRankLaysALowSealInTheSkillsMaterialAtTheFeetAndClearsIt() {
        FxArgs args = rank("axes");
        Recorder recorder = new Recorder();
        double widest = 0.0;
        double highest = 0.0;
        Set<Integer> colours = new HashSet<>();
        boolean lastTickClear = true;
        for (int tick = 0; tick < ProgressMagic.LEVEL_UP.ticks(); tick++) {
            ProgressCues.draw(new CueKit(recorder, tick, ProgressMagic.LEVEL_UP.ticks(), false, Vec3.ZERO, args, -1, null,
                    new Random(1)), ProgressMagic.LEVEL_UP);
            boolean seal = false;
            for (WorldMeshes.Batch batch : WorldMeshes.frame(0, 2, 6, 0.5F)) {
                if (!batch.texture().equals(MeshArt.BAND)) {
                    continue;
                }
                seal = true;
                for (int colour : batch.colors()) {
                    if (colour >>> 24 > 0) {
                        colours.add(colour & 0xFFFFFF);
                    }
                }
                float[] vertices = batch.vertices();
                for (int i = 0; i < vertices.length; i += WorldMeshes.STRIDE) {
                    double x = batch.originX() + vertices[i];
                    double y = batch.originY() + vertices[i + 1];
                    double z = batch.originZ() + vertices[i + 2];
                    widest = Math.max(widest, Math.hypot(x, z));
                    highest = Math.max(highest, y);
                }
            }
            // WorldMeshes keeps a mesh one tick past its last show so it can blend out.
            if (tick > ProgressMagic.SEAL_TICKS) {
                lastTickClear &= !seal;
            }
            WorldMeshes.tick();
        }
        assertTrue(colours.contains(SkillMaterial.AXES.primary().packed()));
        assertTrue(widest >= 1.0, "seal reaches " + widest);
        assertTrue(widest <= 1.25, "seal reaches " + widest);
        assertTrue(highest <= 0.3, "seal rises to " + highest);
        assertTrue(lastTickClear);
    }

    @Test
    void aMasterworkDrawsNothingInTheWorldBeforeItsActorsOwnEyesButEveryoneElseSeesIt() {
        FxArgs args = FxArgs.builder().id("skill", Id.adapt("axes")).build();
        Recorder actor = new Recorder();
        actor.actor = true;
        Recorder watcher = new Recorder();
        boolean actorSaw = false;
        boolean watcherSaw = false;
        for (int tick = 0; tick < ProgressMagic.MASTERWORK.ticks(); tick++) {
            ProgressCues.draw(new CueKit(actor, tick, ProgressMagic.MASTERWORK.ticks(), false, Vec3.ZERO, args, -1, null, new Random(1)),
                    ProgressMagic.MASTERWORK);
            actorSaw |= !WorldMeshes.frame(0, 2, 6, 0.5F).isEmpty() || !actor.particles.isEmpty();
            WorldMeshes.clear();
            ProgressCues.draw(new CueKit(watcher, tick, ProgressMagic.MASTERWORK.ticks(), false, Vec3.ZERO, args, -1, null, new Random(1)),
                    ProgressMagic.MASTERWORK);
            watcherSaw |= !WorldMeshes.frame(0, 2, 6, 0.5F).isEmpty();
            WorldMeshes.clear();
        }
        assertFalse(actorSaw, "the masterwork screen heralds it for its actor");
        assertTrue(watcherSaw);
    }

    @Test
    void aRankStrokeIsWideEnoughToReadFromEightBlocks() {
        for (ProgressMagic.Flight flight : ProgressMagic.LEVEL_UP.flights(Id.adapt("axes"), 15)) {
            assertTrue(flight.width() >= 0.12, "stroke " + flight.width());
        }
    }

    @Test
    void anAddonSkillKeepsTodaysIvoryCoreAndStars() {
        Drawing drawing = play(ProgressMagic.LEVEL_UP, FxArgs.builder().id("skill", Id.of("addon", "fishing")).build());
        assertTrue(drawing.all().contains(ProgressMagic.IVORY));
        assertTrue(drawing.colours().containsKey(STAR));
    }

    @Test
    void learningAnAdaptationKeepsTodaysIvoryStar() {
        Drawing drawing = play(ProgressMagic.LEARN, FxArgs.builder().id("adaptation", Id.adapt("herbalism/replant")).build());
        assertTrue(drawing.all().contains(ProgressMagic.IVORY));
        assertTrue(drawing.colours().containsKey(STAR));
    }

    @Test
    void eachWakeDrawsItsOwnMaterialAtNearParticleSize() {
        Map<Wake, Id> textures = new EnumMap<>(Wake.class);
        Spark spark = new Spark(new Vec3(0.4, 1.2, 0.3), 0.36, 0.7);
        Spark before = new Spark(new Vec3(0.3, 1.3, 0.3), 0.36, 0.6);
        for (Wake wake : Wake.values()) {
            WorldMeshes.clear();
            CueKit k = new CueKit(new Recorder(), 5, 30, false, Vec3.ZERO, FxArgs.EMPTY, -1, null, new Random(1));
            ProgressCues.mote(k, 0, wake, spark, before, 0x4DB344);
            List<WorldMeshes.Batch> frame = WorldMeshes.frame(0, 2, 6, 0.5F);
            assertEquals(1, frame.size(), wake.name());
            WorldMeshes.Batch batch = frame.getFirst();
            textures.put(wake, batch.texture());
            float[] vertices = batch.vertices();
            for (int i = 0; i < vertices.length; i += WorldMeshes.STRIDE) {
                double x = batch.originX() + vertices[i];
                double y = batch.originY() + vertices[i + 1];
                double z = batch.originZ() + vertices[i + 2];
                double reach = new Vec3(x, y, z).subtract(spark.at()).length();
                assertTrue(reach <= 0.2, wake.name() + " reaches " + reach);
            }
        }
        for (Wake starred : new Wake[]{Wake.GLINT, Wake.EMBER, Wake.STORM}) {
            assertEquals(STAR, textures.get(starred), starred.name());
        }
        for (Wake wake : Wake.values()) {
            if (wake != Wake.GLINT && wake != Wake.EMBER && wake != Wake.STORM) {
                assertNotEquals(STAR, textures.get(wake), wake.name());
            }
        }
        assertNotEquals(textures.get(Wake.LEAF), textures.get(Wake.VEIL));
        assertNotEquals(textures.get(Wake.ECHO), textures.get(Wake.VEIL));
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<ParticleSpec> particles = new ArrayList<>();
        private boolean actor;

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.play(key, ticks, frames);
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec);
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
            return actor;
        }
    }
}
