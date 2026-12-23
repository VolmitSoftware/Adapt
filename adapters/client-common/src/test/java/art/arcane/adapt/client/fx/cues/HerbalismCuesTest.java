package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRenderer;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Herbalism's redrawn cues: the shapes, timings, anchors and sounds their spec rows ask for. */
class HerbalismCuesTest {
    private static final Vec3 FEET = new Vec3(10.0D, 64.0D, 10.0D);
    private static final Vec3 BIN = new Vec3(10.5D, 64.5D, 10.5D);
    private static final int GROUND_CELL = 63;

    private record Vertex(Vec3 at, int alpha, int rgb, Id texture) {
    }

    private static final class Recorder implements CueKit.Sink {
        final List<Id> sounds = new ArrayList<>();
        final List<Id> particles = new ArrayList<>();
        final List<Vec3> particlePoints = new ArrayList<>();
        boolean firstPerson;
        CueKit.Camera camera;

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= GROUND_CELL ? 1.0D : Double.NaN;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec.type());
            particlePoints.add(new Vec3(x, y, z));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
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
            return FEET.add(-2.0D, 0.0D, 0.0D);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return firstPerson;
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.play(key, ticks, frames);
        }
    }

    @BeforeAll
    static void register() {
        SkillCues.registerAll();
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
        ItemFlight.clear();
    }

    private static CueSet.Coded coded(String name) {
        CueRenderer renderer = CueRuntime.coded().get(Id.adapt("herbalism/" + name));
        assertTrue(renderer instanceof CueSet.Coded, name + " is a coded cue");
        return (CueSet.Coded) renderer;
    }

    private static CueKit kit(Recorder sink, Vec3 anchor, int age, int lifetime, FxArgs args) {
        return new CueKit(sink, age, lifetime, false, anchor, args, -1, Id.adapt("herbalism"), new Random(7));
    }

    /** The meshes cue {@code name} shows at {@code age}, drawn alone. */
    private static List<Vertex> at(Recorder sink, String name, Vec3 anchor, FxArgs args, int age) {
        CueSet.Coded cue = coded(name);
        WorldMeshes.clear();
        cue.drawing().draw(kit(sink, anchor, age, cue.ticks(args), args));
        return frame();
    }

    /** Every tick of cue {@code name}, with played surfaces moving on between ticks; the meshes of the last tick. */
    private static List<Vertex> through(Recorder sink, String name, Vec3 anchor, FxArgs args, int last) {
        CueSet.Coded cue = coded(name);
        WorldMeshes.clear();
        List<Vertex> points = List.of();
        for (int age = 0; age <= last; age++) {
            WorldMeshes.tick();
            cue.drawing().draw(kit(sink, anchor, age, cue.ticks(args), args));
            points = frame();
        }
        return points;
    }

    private static List<Vertex> frame() {
        List<Vertex> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0, index = 0; at < v.length; at += WorldMeshes.STRIDE, index++) {
                int argb = batch.colors()[index];
                points.add(new Vertex(new Vec3(v[at], v[at + 1], v[at + 2]), argb >>> 24, argb & 0xFFFFFF, batch.texture()));
            }
        }
        return points;
    }

    private static long coloured(List<Vertex> points, int rgb) {
        return points.stream().filter((Vertex vertex) -> vertex.rgb() == rgb && vertex.alpha() > 0).count();
    }

    private static List<Vertex> textured(List<Vertex> points, String texture) {
        return points.stream().filter((Vertex vertex) -> vertex.texture().equals(Shells.texture(texture))).toList();
    }

    private static int playsOf(Recorder sink, String sound) {
        return (int) sink.sounds.stream().filter((Id id) -> id.equals(Id.minecraft(sound))).count();
    }

    private static void drawAll(Recorder sink, String name, Vec3 anchor, FxArgs args) {
        CueSet.Coded cue = coded(name);
        for (int age = 0; age < cue.ticks(args); age++) {
            cue.drawing().draw(kit(sink, anchor, age, cue.ticks(args), args));
        }
    }

    private static Recorder firstPerson() {
        Recorder sink = new Recorder();
        sink.firstPerson = true;
        sink.camera = new CueKit.Camera(new UiCamera(FEET.x(), FEET.y() + 1.62D, FEET.z(), 0.0F, 0.0F, 70.0D), 1920, 1080, true);
        return sink;
    }

    private static double horizontal(Vec3 a, Vec3 b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    @Test
    void cleaversSupperCrumbsFlyFromTheMobToTheMouthAndTheVoicedOneEats() {
        Recorder sink = new Recorder();
        UUID player = UUID.randomUUID();
        FxArgs args = FxArgs.builder().entity("player", player).integer("crumbs", 3).flag("voice", true).build();
        Vec3 mouth = FEET.add(-2.0D, 1.45D, 0.0D);

        List<Vertex> start = at(sink, "cleavers_supper", FEET, args, 1);
        List<Vertex> late = at(sink, "cleavers_supper", FEET, args, 7);
        double startGap = start.stream().mapToDouble((Vertex v) -> v.at().distance(mouth)).min().orElse(99.0D);
        double lateGap = late.stream().mapToDouble((Vertex v) -> v.at().distance(mouth)).min().orElse(99.0D);

        assertTrue(coloured(start, SkillMaterial.HERBALISM_ROOT.packed()) > 0);
        assertTrue(lateGap < startGap);
        drawAll(sink, "cleavers_supper", FEET, args);
        assertEquals(1, playsOf(sink, "entity.generic.eat"));

        Recorder quiet = new Recorder();
        drawAll(quiet, "cleavers_supper", FEET, FxArgs.builder().entity("player", player).integer("crumbs", 1).build());
        assertEquals(0, playsOf(quiet, "entity.generic.eat"));
    }

    @Test
    void lumberMoonRingRunsOutToTheRadiusAtTheGivenSpeed() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("radius", 8.0D).number("speed", 1.0D).integer("trees", 6).build();

        List<Vertex> early = at(sink, "lumber_moon", FEET, args, 1);
        List<Vertex> full = at(sink, "lumber_moon", FEET, args, 8);
        double earlyReach = early.stream().mapToDouble((Vertex v) -> horizontal(v.at(), FEET)).max().orElse(0.0D);
        double fullReach = full.stream().mapToDouble((Vertex v) -> horizontal(v.at(), FEET)).max().orElse(0.0D);

        assertTrue(coloured(full, SkillMaterial.HERBALISM_POLLEN.packed()) > 0);
        assertTrue(coloured(full, SkillMaterial.AXES_BARK.packed()) > 0);
        assertTrue(earlyReach < fullReach);
        assertTrue(Math.abs(fullReach - 8.0D) < 0.6D);
        drawAll(sink, "lumber_moon", FEET, args);
        assertEquals(1, playsOf(sink, "item.axe.strip"));
    }

    @Test
    void honeyedEdgeDripsForTheCoatAndPoolsAmberWhenStuck() {
        Recorder sink = new Recorder();
        FxArgs coat = FxArgs.builder().integer("ticks", 80).number("height", 1.95D).number("width", 0.6D).build();
        assertEquals(80, coded("honeyed_edge").ticks(coat));
        assertTrue(coloured(at(sink, "honeyed_edge", FEET, coat, 40), SkillMaterial.HERBALISM_POLLEN.packed()) > 0);
        drawAll(sink, "honeyed_edge", FEET, coat);
        assertEquals(1, playsOf(sink, "block.honey_block.slide"));

        Recorder held = new Recorder();
        FxArgs stuck = FxArgs.builder().integer("ticks", 30).flag("stuck", true).number("height", 1.95D).number("width", 0.6D).build();
        List<Vertex> pool = at(held, "honeyed_edge", FEET, stuck, 6);
        assertTrue(coloured(pool, SkillMaterial.AXES_AMBER.packed()) > 0);
        assertTrue(pool.stream().allMatch((Vertex v) -> v.at().y() < FEET.y() + 0.2D));
        drawAll(held, "honeyed_edge", FEET, stuck);
        assertEquals(1, playsOf(held, "block.honey_block.step"));
    }

    @Test
    void hedgerowLeavesOpenFromTheShieldOutToTheTipsAndFallWhenItWithers() {
        Recorder sink = new Recorder();
        FxArgs grow = FxArgs.builder().integer("width", 5).integer("height", 3).vector("facing", new Vec3(0.0D, 0.0D, 1.0D))
                .integer("ticks", 40).build();
        assertEquals(40, coded("hedgerow").ticks(grow));
        int leaf = SkillMaterial.HERBALISM_LEAF.packed();
        List<Vertex> early = at(sink, "hedgerow", FEET, grow, 4);
        List<Vertex> full = at(sink, "hedgerow", FEET, grow, 39);
        double earlyReach = early.stream().filter((Vertex v) -> v.rgb() == leaf).mapToDouble((Vertex v) -> Math.abs(v.at().x() - FEET.x())).max().orElse(0.0D);
        double fullReach = full.stream().filter((Vertex v) -> v.rgb() == leaf).mapToDouble((Vertex v) -> Math.abs(v.at().x() - FEET.x())).max().orElse(0.0D);

        assertTrue(earlyReach < fullReach);
        assertTrue(fullReach > 1.5D && fullReach < 2.6D);
        assertTrue(coloured(full, SkillMaterial.BLOCKING_SLATE.packed()) > 0);
        assertTrue(full.stream().filter((Vertex v) -> v.rgb() == leaf).allMatch((Vertex v) -> v.at().z() > FEET.z() + 0.3D));
        drawAll(sink, "hedgerow", FEET, grow);
        assertEquals(1, playsOf(sink, "block.azalea_leaves.place"));
        assertEquals(1, playsOf(sink, "block.vine.place"));

        Recorder wilt = new Recorder();
        FxArgs wither = FxArgs.builder().integer("width", 5).integer("height", 3).vector("facing", new Vec3(0.0D, 0.0D, 1.0D))
                .integer("ticks", 20).flag("wither", true).build();
        assertTrue(coloured(at(wilt, "hedgerow", FEET, wither, 10), SkillMaterial.HERBALISM_ROOT.packed()) > 0);
        drawAll(wilt, "hedgerow", FEET, wither);
        assertEquals(1, playsOf(wilt, "block.azalea_leaves.break"));
    }

    @Test
    void gutGuardRingsTheShieldAndDropsACrumbPerFoodPoint() {
        Recorder sink = new Recorder();
        FxArgs four = FxArgs.builder().number("food", 4).build();
        FxArgs two = FxArgs.builder().number("food", 2).build();
        assertTrue(coloured(at(sink, "gut_guard", FEET, four, 1), SkillMaterial.BLOCKING_GLASS.packed()) > 0);
        long many = coloured(at(sink, "gut_guard", FEET, four, 3), SkillMaterial.HERBALISM_ROOT.packed())
                + coloured(at(sink, "gut_guard", FEET, four, 3), SkillMaterial.HERBALISM_POLLEN.packed());
        long few = coloured(at(sink, "gut_guard", FEET, two, 3), SkillMaterial.HERBALISM_ROOT.packed())
                + coloured(at(sink, "gut_guard", FEET, two, 3), SkillMaterial.HERBALISM_POLLEN.packed());
        assertEquals(2 * few, many);
        assertEquals(4, HerbalismPairCuesF.crumbs(6.0D));
        Recorder whole = new Recorder();
        drawAll(whole, "gut_guard", FEET, four);
        assertEquals(1, playsOf(whole, "item.shield.block"));
        assertEquals(1, playsOf(whole, "entity.generic.eat"));
    }

    @Test
    void gutGuardFirstPersonStaysOutOfTheCentreThird() {
        Recorder sink = firstPerson();
        CueKit probe = kit(sink, FEET, 0, 12, FxArgs.EMPTY);
        for (int age = 0; age < 12; age++) {
            for (Vertex vertex : at(sink, "gut_guard", FEET, FxArgs.builder().number("food", 4).build(), age)) {
                assertFalse(probe.inCentreThird(vertex.at()), "nothing over the crosshair at tick " + age);
            }
        }
    }

    @Test
    void sporeBossBudsOneCapPerCharge() {
        Recorder sink = new Recorder();
        int cap = SkillMaterial.HERBALISM_ROOT.packed();
        long one = coloured(at(sink, "spore_boss_buds", FEET, FxArgs.builder().integer("charges", 1).build(), 8), cap);
        long three = coloured(at(sink, "spore_boss_buds", FEET, FxArgs.builder().integer("charges", 3).build(), 8), cap);

        assertTrue(one > 0);
        assertEquals(3 * one, three);
    }

    @Test
    void sporeBossPuffsToTheCloudSizeAndLingers() {
        Recorder sink = new Recorder();
        FxArgs small = FxArgs.builder().number("radius", 3).integer("charges", 1).integer("ticks", 80).build();
        FxArgs big = FxArgs.builder().number("radius", 7).integer("charges", 5).integer("ticks", 80).build();
        assertEquals(80, coded("spore_boss").ticks(big));
        double smallReach = reach(at(sink, "spore_boss", BIN, small, 5), SkillMaterial.HERBALISM_POLLEN.packed());
        double bigReach = reach(at(sink, "spore_boss", BIN, big, 5), SkillMaterial.HERBALISM_POLLEN.packed());

        assertTrue(smallReach < bigReach);
        assertTrue(coloured(at(sink, "spore_boss", BIN, big, 40), SkillMaterial.HERBALISM_LEAF.packed()) > 0);
        drawAll(sink, "spore_boss", BIN, big);
        assertEquals(1, playsOf(sink, "block.fungus.break"));
        assertEquals(1, playsOf(sink, "entity.puffer_fish.blow_up"));
    }

    private static double reach(List<Vertex> points, int rgb) {
        return points.stream().filter((Vertex v) -> v.rgb() == rgb).mapToDouble((Vertex v) -> v.at().subtract(BIN).length())
                .max().orElse(0.0D);
    }

    private static Vec3 centre(List<Vertex> points, int rgb) {
        double x = 0;
        double y = 0;
        double z = 0;
        int n = 0;
        for (Vertex vertex : points) {
            if (vertex.rgb() == rgb) {
                x += vertex.at().x();
                y += vertex.at().y();
                z += vertex.at().z();
                n++;
            }
        }
        assertTrue(n > 0);
        return new Vec3(x / n, y / n, z / n);
    }

    @Test
    void echoSwingLivesForTheTicksArgAndReadsItsHarvestTick() {
        for (int echo : new int[]{10, 20}) {
            FxArgs args = FxArgs.builder().integer("harvest", echo).integer("ticks", echo + 8).vector("direction", new Vec3(1, 0, 0)).build();
            assertEquals(echo + 8, coded("echo_swing").ticks(args));
            Recorder sink = new Recorder();
            drawAll(sink, "echo_swing", FEET.add(0, 0.8, 0), args);
            assertEquals(1, playsOf(sink, "block.sand.fall"));
        }
    }

    @Test
    void echoSwingArcReachesTheCropOnTheHarvestTick() {
        int harvest = 10;
        Vec3 anchor = new Vec3(10.5D, 64.8D, 10.5D);
        Vec3 crop = anchor.add(0.0D, -0.3D, 0.0D);
        FxArgs args = FxArgs.builder().integer("harvest", harvest).integer("ticks", harvest + 8).vector("direction", new Vec3(1, 0, 0)).build();

        double atStart = nearest(textured(through(new Recorder(), "echo_swing", anchor, args, harvest - 6), "chrono_arc"), crop);
        double atHarvest = nearest(textured(through(new Recorder(), "echo_swing", anchor, args, harvest), "chrono_arc"), crop);

        assertTrue(atHarvest < 0.2D, "the arc's edge is on the crop when it breaks: " + atHarvest);
        assertTrue(atStart > 0.5D, "the arc starts away from the crop: " + atStart);
    }

    private static double nearest(List<Vertex> points, Vec3 to) {
        double best = Double.MAX_VALUE;
        for (Vertex vertex : points) {
            if (vertex.alpha() > 0) {
                best = Math.min(best, vertex.at().distance(to));
            }
        }
        return best;
    }

    @Test
    void echoSwingUsesTheChronosArcAndGhostNotASwordSweep() {
        FxArgs args = FxArgs.builder().integer("harvest", 10).integer("ticks", 18).vector("direction", new Vec3(1, 0, 0)).build();
        Recorder sink = new Recorder();
        Vec3 anchor = new Vec3(10.5D, 64.8D, 10.5D);
        List<Vertex> drawn = through(sink, "echo_swing", anchor, args, 6);

        assertFalse(textured(drawn, "chrono_ghost").isEmpty());
        assertTrue(textured(drawn, "sweep").isEmpty());
        assertTrue(textured(drawn, "crescent").isEmpty());
        assertEquals(0, playsOf(sink, "entity.player.attack.sweep"));
    }

    @Test
    void echoSwingLeafConeFiresOnTheHarvestTick() {
        FxArgs args = FxArgs.builder().integer("harvest", 10).integer("ticks", 18).build();
        Recorder before = new Recorder();
        at(before, "echo_swing", FEET, args, 9);
        Recorder on = new Recorder();
        at(on, "echo_swing", FEET, args, 10);

        assertFalse(before.particles.contains(Id.adapt("leaf_fall")));
        assertTrue(on.particles.contains(Id.adapt("leaf_fall")));
        assertTrue(on.particles.contains(Id.adapt("sand_grain")));
    }

    @Test
    void brambleMailThrowsMoreSpikesForEachThornsLevelTowardTheAttacker() {
        FxArgs one = FxArgs.builder().vector("direction", new Vec3(0.0D, 0.0D, 1.0D)).integer("thorns", 1).build();
        FxArgs four = FxArgs.builder().vector("direction", new Vec3(0.0D, 0.0D, 1.0D)).integer("thorns", 4).build();
        int root = SkillMaterial.HERBALISM_ROOT.packed();
        List<Vertex> few = at(new Recorder(), "bramble_mail", FEET, one, 3);
        List<Vertex> many = at(new Recorder(), "bramble_mail", FEET, four, 3);

        assertTrue(coloured(many, root) > coloured(few, root));
        assertTrue(coloured(few, SkillMaterial.ENCHANTING_INK.packed()) > 0);
        assertEquals(4, HerbalismEnchantingCues.spikes(0));
        assertEquals(7, HerbalismEnchantingCues.spikes(4));
        assertEquals(9, HerbalismEnchantingCues.spikes(40));
        double reach = few.stream().filter((Vertex v) -> v.rgb() == root).mapToDouble((Vertex v) -> v.at().z() - FEET.z()).max().orElse(0.0D);
        assertTrue(reach > 0.3D, "the spikes point at the attacker");
        Recorder sink = new Recorder();
        drawAll(sink, "bramble_mail", FEET, one);
        assertEquals(1, playsOf(sink, "enchant.thorns.hit"));
        assertEquals(1, playsOf(sink, "block.sweet_berry_bush.break"));
    }

    @Test
    void spellseedDrawsInkGlyphsAtEveryPhaseAndPicksWithTheEnchantingTableSound() {
        int ink = SkillMaterial.ENCHANTING_INK.packed();
        for (int phase = 0; phase < 4; phase++) {
            FxArgs args = FxArgs.builder().integer("phase", phase).number("progress", 0.5D).build();
            assertTrue(coloured(at(new Recorder(), "spellseed", BIN, args, 4), ink) > 0, "phase " + phase);
        }
        FxArgs plant = FxArgs.builder().integer("phase", HerbalismEnchantingCues.PLANT).build();
        assertTrue(coloured(at(new Recorder(), "spellseed", BIN, plant, 6), SkillMaterial.HERBALISM_LEAF.packed()) > 0);
        FxArgs ripe = FxArgs.builder().integer("phase", HerbalismEnchantingCues.RIPE).build();
        assertTrue(coloured(at(new Recorder(), "spellseed", BIN, ripe, 3), SkillMaterial.ENCHANTING_EXPERIENCE.packed()) > 0);
        FxArgs early = FxArgs.builder().integer("phase", HerbalismEnchantingCues.GROW).number("progress", 0.0D).build();
        FxArgs late = FxArgs.builder().integer("phase", HerbalismEnchantingCues.GROW).number("progress", 1.0D).build();
        assertTrue(coloured(at(new Recorder(), "spellseed", BIN, late, 4), ink) > coloured(at(new Recorder(), "spellseed", BIN, early, 4), ink));
        Recorder picked = new Recorder();
        drawAll(picked, "spellseed", BIN, FxArgs.builder().integer("phase", HerbalismEnchantingCues.HARVEST).build());
        assertEquals(1, playsOf(picked, "block.enchantment_table.use"));
        assertEquals(1, playsOf(picked, "block.crop.break"));
    }

    @Test
    void compostMutationsPlayNoComposterFillAndDrawDistinctCues() {
        FxArgs args = FxArgs.builder().integer("levels", 2).entity("player", UUID.randomUUID()).flag("meal", true)
                .vector("node", new Vec3(1, 0, 0)).id("item0", Id.minecraft("wheat")).id("fish", Id.minecraft("cod"))
                .integer("layers", 3).integer("globes", 1).build();
        Set<Set<String>> looks = new HashSet<>();
        for (String name : List.of("void_compost", "fish_compost", "grave_compost")) {
            Recorder sink = new Recorder();
            Set<String> textures = new HashSet<>();
            CueSet.Coded cue = coded(name);
            WorldMeshes.clear();
            for (int age = 0; age < cue.ticks(args); age++) {
                WorldMeshes.tick();
                cue.drawing().draw(kit(sink, BIN, age, cue.ticks(args), args));
                for (Vertex vertex : frame()) {
                    textures.add(vertex.texture() + "#" + Integer.toHexString(vertex.rgb()));
                }
            }
            assertEquals(0, playsOf(sink, "block.composter.fill"), name);
            looks.add(textures);
        }
        assertEquals(3, looks.size());
        assertFalse(CueRuntime.coded(Id.adapt("herbalism/compost_fill")));
    }

    @Test
    void voidCompostOpensItsFoldAndDropsEachSentItem() {
        FxArgs args = FxArgs.builder().id("item0", Id.minecraft("wheat")).id("item1", Id.minecraft("carrot"))
                .id("item2", Id.minecraft("apple")).vector("direction", new Vec3(0, 0, 1)).build();
        Recorder sink = new Recorder();
        List<Vertex> open = through(sink, "void_compost", BIN, args, 6);
        ItemFlight.tick();

        assertTrue(coloured(open, SkillMaterial.RIFT_VIOLET.packed()) > 0);
        assertTrue(coloured(open, SkillMaterial.RIFT_VOID.packed()) > 0);
        assertEquals(3, ItemFlight.frame(1.0F).size());
        assertEquals(1, playsOf(sink, "block.ender_chest.open"));
    }

    @Test
    void theVoidCompostFoldOpensByTickThreeAndClosesByTickEleven() {
        double open = RiftFolds.VOID_COMPOST.fold(0.0D, 4.0D / 12.0D).length();
        double shut = RiftFolds.VOID_COMPOST.fold(0.0D, 12.0D / 12.0D).length();

        assertEquals(0.5D, open, 1.0E-9D);
        assertEquals(0.0D, shut, 1.0E-9D);
    }

    @Test
    void fishCompostSitsOnTheContentsAndFlopsLikeTheFish() {
        double base = BIN.y() - 0.5D;
        assertEquals(base + 3.0D / 16.0D + 0.01D, HerbalismPairCues.compostSurface(BIN.y(), 1), 1.0E-9D);
        assertEquals(base + 15.0D / 16.0D + 0.01D, HerbalismPairCues.compostSurface(BIN.y(), 7), 1.0E-9D);
        assertEquals("minecraft:entity.salmon.flop", HerbalismPairCues.flop(Id.minecraft("salmon")));
        assertEquals("minecraft:entity.puffer_fish.flop", HerbalismPairCues.flop(Id.minecraft("pufferfish")));
        assertEquals("minecraft:block.wet_grass.place", HerbalismPairCues.flop(Id.minecraft("seagrass")));

        List<Vertex> foam = textured(at(new Recorder(), "fish_compost", BIN, FxArgs.builder().integer("layers", 1).build(), 9), "foam");
        assertFalse(foam.isEmpty());
        for (Vertex vertex : foam) {
            assertEquals(HerbalismPairCues.compostSurface(BIN.y(), 1), vertex.at().y(), 1.0E-3D);
        }
        assertTrue(coloured(at(new Recorder(), "fish_compost", BIN, FxArgs.EMPTY, 10), SkillMaterial.SEABORNE_WATER.packed()) > 0);
    }

    @Test
    void graveCompostVeinsStartOnTickTenAndReachPastTheBlock() {
        FxArgs args = FxArgs.builder().integer("globes", 0).build();
        int blood = SkillMaterial.TRAGOUL_BLOOD.packed();
        assertEquals(0, coloured(at(new Recorder(), "grave_compost", BIN, args, 9), blood));
        double reach = 0.0D;
        for (Vertex vertex : at(new Recorder(), "grave_compost", BIN, args, 22)) {
            if (vertex.rgb() == blood) {
                reach = Math.max(reach, horizontal(vertex.at(), BIN));
            }
        }
        assertTrue(reach > 1.4D, "veins show past the composter: " + reach);
        assertTrue(coloured(at(new Recorder(), "grave_compost", BIN, args, 22), SkillMaterial.TRAGOUL_IVORY.packed()) > 0);
        Recorder sink = new Recorder();
        drawAll(sink, "grave_compost", BIN, args);
        assertEquals(List.of(Id.minecraft("block.bone_block.place")), sink.sounds);
    }

    @Test
    void bloodFeedGrowsByTickEightFadesAfterAndPlaysOnlyThePlaceWithItsFlag() {
        int blood = SkillMaterial.TRAGOUL_BLOOD.packed();
        double grown = spread(at(new Recorder(), "blood_feed", FEET, FxArgs.EMPTY, 8), blood);
        double later = spread(at(new Recorder(), "blood_feed", FEET, FxArgs.EMPTY, 10), blood);
        assertEquals(grown, later, 1.0E-3D);
        assertTrue(grown > 0.25D && grown < 0.45D, "radius 0.4 seep: " + grown);
        long full = coloured(at(new Recorder(), "blood_feed", FEET, FxArgs.EMPTY, 9), blood);
        assertTrue(full > 0);
        assertTrue(maxAlpha(at(new Recorder(), "blood_feed", FEET, FxArgs.EMPTY, 13), blood)
                < maxAlpha(at(new Recorder(), "blood_feed", FEET, FxArgs.EMPTY, 9), blood));

        Recorder silent = new Recorder();
        drawAll(silent, "blood_feed", FEET, FxArgs.EMPTY);
        assertTrue(silent.sounds.isEmpty());
        Recorder first = new Recorder();
        drawAll(first, "blood_feed", FEET, FxArgs.builder().flag("sound", true).build());
        assertEquals(List.of(Id.minecraft("block.honey_block.place")), first.sounds);
    }

    private static double spread(List<Vertex> points, int rgb) {
        double reach = 0.0D;
        for (Vertex vertex : points) {
            if (vertex.rgb() == rgb && vertex.at().y() < FEET.y() + 0.02D) {
                reach = Math.max(reach, horizontal(vertex.at(), FEET));
            }
        }
        return reach;
    }

    private static int maxAlpha(List<Vertex> points, int rgb) {
        int alpha = 0;
        for (Vertex vertex : points) {
            if (vertex.rgb() == rgb) {
                alpha = Math.max(alpha, vertex.alpha());
            }
        }
        return alpha;
    }

    @Test
    void handAccentsStayOutOfTheCentreThirdInFirstPerson() {
        Recorder sink = firstPerson();
        CueKit probe = kit(sink, FEET, 0, 14, FxArgs.EMPTY);
        FxArgs lunch = FxArgs.builder().flag("off", true).id("pick", Id.minecraft("iron_pickaxe")).build();
        for (int age = 0; age < 12; age++) {
            for (Vertex vertex : at(sink, "miners_lunch", FEET, lunch, age)) {
                assertFalse(probe.inCentreThird(vertex.at()));
            }
            for (Vertex vertex : at(sink, "second_helping", FEET, FxArgs.builder().id("food", Id.minecraft("apple")).build(), age)) {
                assertFalse(probe.inCentreThird(vertex.at()));
            }
        }
        assertFalse(probe.inCentreThird(probe.handView(false)));
        assertFalse(probe.inCentreThird(probe.handView(true)));
    }

    @Test
    void minersLunchShakesStoneDustOnlyWithAPickaxe() {
        Recorder with = new Recorder();
        drawAll(with, "miners_lunch", FEET, FxArgs.builder().flag("off", true).id("pick", Id.minecraft("iron_pickaxe")).build());
        Recorder without = new Recorder();
        drawAll(without, "miners_lunch", FEET, FxArgs.EMPTY);

        assertEquals(3, with.particles.stream().filter((Id id) -> id.equals(Id.minecraft("block"))).count());
        assertEquals(1, playsOf(with, "block.stone.hit"));
        assertTrue(without.particles.isEmpty());
        assertTrue(without.sounds.isEmpty());
        assertTrue(coloured(at(new Recorder(), "miners_lunch", FEET, FxArgs.EMPTY, 2), HerbalismArt.GLOW_BERRY.packed()) > 0);
    }

    @Test
    void secondHelpingDropsCrumbsOfTheFoodAndALeafForPlantFoods() {
        Recorder apple = new Recorder();
        assertTrue(coloured(at(apple, "second_helping", FEET, FxArgs.builder().id("food", Id.minecraft("apple")).build(), 0), 0xC83A2A) > 0);
        assertTrue(apple.particles.contains(Id.adapt("leaf_fall")));
        Recorder bread = new Recorder();
        at(bread, "second_helping", FEET, FxArgs.builder().id("food", Id.minecraft("cooked_beef")).build(), 0);
        assertFalse(bread.particles.contains(Id.adapt("leaf_fall")));
        assertTrue(bread.sounds.isEmpty());
    }

    @Test
    void hungerGuardDrawsCrumbBoxesNotDustAndSkipsTheFrontInFirstPerson() {
        Recorder sink = new Recorder();
        List<Vertex> crumbs = at(sink, "hunger_guard", FEET, FxArgs.builder().integer("intensity", 6).build(), 3);
        assertTrue(coloured(crumbs, SkillMaterial.HERBALISM_ROOT.packed()) > 0);
        assertFalse(sink.particles.contains(Id.minecraft("dust")));
        assertEquals(14, coded("hunger_guard").lifetime());

        Vec3 ahead = new Vec3(0, 0, 1);
        for (int i = 0; i < 6; i++) {
            Vec3 out = HerbalismHitCues.ring(i, 6, ahead, true);
            assertTrue(Math.toDegrees(Math.acos(out.dot(ahead))) > 44.9D, "piece " + i + " falls outside the view");
        }
        Recorder sounds = new Recorder();
        drawAll(sounds, "hunger_guard", FEET, FxArgs.EMPTY);
        assertEquals(0, playsOf(sounds, "item.shield.block"));
        assertEquals(1, playsOf(sounds, "entity.generic.eat"));
        Recorder broken = new Recorder();
        drawAll(broken, "hunger_break", FEET, FxArgs.EMPTY);
        assertEquals(List.of(Id.minecraft("block.big_dripleaf.tilt_down")), broken.sounds);
    }

    @Test
    void compostReadyGrowsAStalkAndTheRingRisesOnMoss() {
        Recorder sink = new Recorder();
        List<Vertex> stalk = at(sink, "compost_ready", BIN, FxArgs.EMPTY, 6);
        assertTrue(coloured(stalk, SkillMaterial.HERBALISM_LEAF.packed()) > 0);
        assertFalse(sink.particles.contains(Id.adapt("sprout")));
        double top = stalk.stream().mapToDouble((Vertex vertex) -> vertex.at().y()).max().orElse(0);
        assertTrue(top > BIN.y() + 1.2D);

        Recorder ring = new Recorder();
        drawAll(ring, "cascade_ring", BIN, FxArgs.EMPTY);
        assertEquals(0, playsOf(ring, "block.note_block.hat"));
        assertEquals(4, playsOf(ring, "block.moss.place"));
        assertEquals(1, playsOf(ring, "block.composter.fill"));
    }

    @Test
    void sporeBloomRollsSporesInWithNoLightRibbonsOrEndermanVoice() {
        Recorder sink = new Recorder();
        List<Vertex> charge = at(sink, "bloom_charge", FEET, FxArgs.EMPTY, 0);
        assertTrue(textured(charge, "light_rise").isEmpty());
        assertTrue(textured(charge, "swirl").isEmpty());
        assertFalse(textured(charge, "creep").isEmpty());
        assertEquals(8, sink.particles.stream().filter((Id id) -> id.equals(Id.adapt("spore"))).count());
        Recorder sounds = new Recorder();
        drawAll(sounds, "bloom_charge", FEET, FxArgs.EMPTY);
        drawAll(sounds, "bloom_settle", FEET, FxArgs.EMPTY);
        assertEquals(0, playsOf(sounds, "entity.enderman.ambient"));
        assertEquals(1, playsOf(sounds, "block.moss.place"));
        assertEquals(1, playsOf(sounds, "block.moss_carpet.place"));
    }

    @Test
    void sporeCreepShedsTheSurfaceItTurnsInto() {
        assertEquals(Id.minecraft("mycelium"), creep("mycelium"));
        assertEquals(Id.adapt("spore"), creep("moss_block"));
        assertEquals(Id.minecraft("dust"), creep("podzol"));
        assertEquals(Id.minecraft("white_ash"), creep("grass_block"));
    }

    private static Id creep(String surface) {
        Recorder sink = new Recorder();
        at(sink, "spore_creep", FEET, FxArgs.builder().id("surface", Id.minecraft(surface)).vector("from", FEET.add(3, 0, 0)).build(), 0);
        assertEquals(1, sink.particles.size());
        return sink.particles.get(0);
    }

    @Test
    void warmFlushShowsWispsToOthersAndNothingToTheOwnerInFirstPerson() {
        FxArgs args = FxArgs.builder().integer("ticks", 400).build();
        assertEquals(400, coded("warm_flush").ticks(args));
        assertTrue(coloured(at(new Recorder(), "warm_flush", FEET, args, 25), SkillMaterial.UNARMED.secondary().packed()) > 0);
        assertTrue(at(firstPerson(), "warm_flush", FEET, args, 25).isEmpty());
    }

    @Test
    void warmKnuckleFlashesARingAndFlicksAScrap() {
        List<Vertex> hit = at(new Recorder(), "warm_knuckle", FEET.add(0, 1, 0), FxArgs.EMPTY, 1);
        assertFalse(textured(hit, "impact").isEmpty());
        assertTrue(coloured(hit, SkillMaterial.UNARMED.primary().packed()) > 0);
        Recorder sink = new Recorder();
        drawAll(sink, "warm_knuckle", FEET.add(0, 1, 0), FxArgs.EMPTY);
        assertEquals(List.of(Id.minecraft("block.wool.hit")), sink.sounds);
    }

    @Test
    void plantedFeetRootGrowsAlongTheKnockbackAndTheWrapClearsTheLeg() {
        Vec3 attacker = new Vec3(0, 0, 1);
        List<Vertex> drawn = at(new Recorder(), "planted_feet", FEET, FxArgs.builder().vector("direction", attacker).build(), 5);
        Vec3 root = centre(drawn, 0x996541);
        assertTrue(root.z() < FEET.z(), "the root digs in away from the attacker");

        Vec3 side = CueKit.side(attacker.multiply(-1.0D));
        Vec3 leg = FEET.add(side.multiply(0.125D));
        for (Vertex vertex : drawn) {
            if (vertex.rgb() == SkillMaterial.UNARMED.primary().packed()) {
                assertTrue(horizontal(vertex.at(), leg) >= 0.15D);
                assertTrue(vertex.at().y() < FEET.y() + 0.2D);
            }
        }
        Recorder sink = new Recorder();
        drawAll(sink, "planted_feet", FEET, FxArgs.builder().vector("direction", attacker).build());
        assertEquals(1, playsOf(sink, "block.rooted_dirt.place"));
        assertEquals(1, playsOf(sink, "block.wool.hit"));
    }

    @Test
    void beesRiseFromThePlantAndSettleInPollen() {
        Recorder quiet = new Recorder();
        List<Vertex> rise = at(quiet, "bees_rise", FEET, FxArgs.builder().id("plant", Id.minecraft("wheat")).build(), 2);
        assertTrue(coloured(rise, 0x6FA83A) > 0);
        drawAll(quiet, "bees_rise", FEET, FxArgs.EMPTY);
        assertTrue(quiet.sounds.isEmpty());
        Recorder loud = new Recorder();
        drawAll(loud, "bees_rise", FEET, FxArgs.builder().flag("sound", true).build());
        assertEquals(1, playsOf(loud, "block.azalea_leaves.step"));
        Recorder settle = new Recorder();
        drawAll(settle, "bees_settle", FEET, FxArgs.EMPTY);
        assertEquals(3, settle.particles.size());
    }

    @Test
    void thistledownKeepsTheActorsOwnTrailOutOfTheirEye() {
        Vec3 eye = FEET.add(0.0D, 1.62D, 0.0D);
        FxArgs args = FxArgs.builder().integer("ticks", 60).build();
        Recorder own = new Recorder();
        own.firstPerson = true;
        List<Vertex> trail = at(own, "thistledown", FEET, args, 6);
        assertFalse(trail.isEmpty());
        assertTrue(trail.stream().allMatch((Vertex vertex) -> vertex.texture().equals(MeshArt.BAND)));
        assertTrue(trail.stream().allMatch((Vertex vertex) -> vertex.at().distance(eye) > CueKit.NEAR_CAMERA));
        assertEquals(1, own.particlePoints.size());
        assertTrue(own.particlePoints.getFirst().distance(eye) > CueKit.NEAR_CAMERA);
    }

    @Test
    void thistledownTrailsCloseBehindTheBodyWithSeedsForOthers() {
        Vec3 body = FEET.add(0.0D, 1.0D, 0.0D);
        FxArgs args = FxArgs.builder().integer("ticks", 60).build();
        List<Vertex> drift = at(new Recorder(), "thistledown", FEET, args, 6);
        double nearest = drift.stream().filter((Vertex vertex) -> vertex.texture().equals(MeshArt.BAND))
                .mapToDouble((Vertex vertex) -> vertex.at().distance(body)).min().orElseThrow();
        assertEquals(0.35D, nearest, 0.02D);
        assertTrue(drift.stream().anyMatch((Vertex vertex) -> vertex.at().y() > FEET.y() + 1.9D));
    }

    @Test
    void theStoredForceCoilStandsOutForOnlookersAndStaysFaintInFirstPerson() {
        FxArgs args = FxArgs.builder().number("fill", 1.0D).build();
        List<Vertex> coil = at(new Recorder(), "coiled_gut_store", FEET, args, 10);
        double widest = 0.0D;
        for (int quad = 0; quad < coil.size(); quad += 4) {
            widest = Math.max(widest, coil.get(quad + 1).at().distance(coil.get(quad + 2).at()));
        }
        assertEquals(0.075D, widest, 1.0E-3D);
        assertEquals(0.85D * 255.0D, coil.getFirst().alpha(), 1.0D);
        Recorder own = new Recorder();
        own.firstPerson = true;
        assertEquals(0.5D * 255.0D, at(own, "coiled_gut_store", FEET, args, 10).getFirst().alpha(), 1.0D);
    }

    @Test
    void swarmPatchLiesOnTheGround() {
        double ground = GROUND_CELL + 1.0D + CueKit.GROUND_LIFT;
        List<Vertex> patch = at(new Recorder(), "swarm_patch", FEET.add(0, 0.5, 0), FxArgs.builder().number("radius", 4).build(), 3);
        assertFalse(patch.isEmpty());
        for (Vertex vertex : patch) {
            assertEquals(ground, vertex.at().y(), 0.05D);
        }
    }

    @Test
    void echoStartPutsTheLeadingEdgeOnTheCrop() {
        Vec3 centre = new Vec3(0, 0, 0);
        assertEquals(-180.0D, HerbalismCues.echoStart(centre, new Vec3(1, 0, 0)), 1.0E-9D);
        assertNotEquals(HerbalismCues.echoStart(centre, new Vec3(0, 0, 1)), HerbalismCues.echoStart(centre, new Vec3(1, 0, 0)));
    }
}
