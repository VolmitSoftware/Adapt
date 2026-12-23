package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The agility cues' geometry, arguments and sounds, drawn through a recording sink over flat ground at y 64. */
class AgilityCuesTest {
    private static final int GROUND_CELL = 63;
    private static final Vec3 FEET = new Vec3(0.5D, 64.0D, 0.5D);
    private static final Id SAND = Id.minecraft("sand");
    private static final UUID TARGET = new UUID(4L, 2L);

    private record Vertex(Vec3 at, int alpha, int rgb, Id texture) {
    }

    private record Particle(Id id, Vec3 at) {
    }

    private record Sound(Id id, Vec3 at) {
    }

    private static final class Recorder implements CueKit.Sink {
        final List<Particle> particles = new ArrayList<>();
        final List<Sound> sounds = new ArrayList<>();
        boolean firstPerson;
        Vec3 target;
        CueKit.Camera camera;

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= GROUND_CELL ? 1.0D : Double.NaN;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(new Particle(spec.type(), new Vec3(x, y, z)));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(new Sound(sound, at));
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
            return TARGET.equals(entity) ? target : null;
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

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static CueKit kit(Recorder sink, Vec3 anchor, int age, int lifetime, FxArgs args) {
        return new CueKit(sink, age, lifetime, false, anchor, args, -1, Id.adapt("agility"), new Random(5));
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

    /** Every frame of a cue drawn tick by tick from its first tick to {@code lastAge}, flourishes advancing with it. */
    private static List<List<Vertex>> run(Recorder sink, Vec3 anchor, int lifetime, int lastAge, FxArgs args, Consumer<CueKit> drawing) {
        List<List<Vertex>> frames = new ArrayList<>();
        for (int age = 0; age <= lastAge; age++) {
            if (age < lifetime) {
                drawing.accept(kit(sink, anchor, age, lifetime, args));
            }
            frames.add(frame());
            WorldMeshes.tick();
        }
        return frames;
    }

    private static List<Vertex> all(List<List<Vertex>> frames) {
        List<Vertex> all = new ArrayList<>();
        frames.forEach(all::addAll);
        return all;
    }

    private static boolean hasColour(List<Vertex> vertices, int rgb) {
        return vertices.stream().anyMatch((Vertex v) -> v.rgb() == rgb && v.alpha() > 0);
    }

    @Test
    void runningGuardWakeStreamsBehindTheShieldInBothParentColours() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().vector("direction", new Vec3(0, 0, 1)).build();
        AgilityPairCuesE.runningGuard(kit(sink, FEET, 6, 20, args));
        List<Vertex> drawn = frame();
        assertTrue(hasColour(drawn, SkillMaterial.AGILITY_AIR.packed()));
        assertTrue(hasColour(drawn, SkillMaterial.BLOCKING_GLASS.packed()));
        assertTrue(drawn.stream().allMatch((Vertex v) -> v.at().y() > FEET.y() && v.at().y() < FEET.y() + 1.6D));
    }

    @Test
    void kiteShieldStreakPointsBackAtTheShooterAndARefundGusts() {
        Recorder sink = new Recorder();
        Vec3 toward = new Vec3(1, 0, 0);
        FxArgs plain = FxArgs.builder().vector("toward", toward).flag("main", false).flag("refund", false).build();
        List<Vertex> streak = all(run(sink, FEET, AgilityPairCuesE.RETURN_TICKS, 4, plain, AgilityPairCuesE::kiteShield)).stream()
                .filter((Vertex v) -> v.rgb() == SkillMaterial.AGILITY_AIR.packed()).toList();
        assertFalse(streak.isEmpty());
        assertTrue(streak.stream().anyMatch((Vertex v) -> v.at().x() > FEET.x() + 1.5D));
        WorldMeshes.clear();
        FxArgs refund = FxArgs.builder().vector("toward", toward).flag("main", false).flag("refund", true).build();
        List<Vertex> gust = all(run(sink, FEET, AgilityPairCuesE.RETURN_TICKS, 4, refund, AgilityPairCuesE::kiteShield)).stream()
                .filter((Vertex v) -> v.rgb() == SkillMaterial.AGILITY_AIR.packed() && v.at().y() < FEET.y() + 0.3D).toList();
        assertFalse(gust.isEmpty());
    }

    @Test
    void sparePlatesBurstInFrontOfTheWearersOwnEyes() {
        FxArgs args = FxArgs.builder().id("item", Id.minecraft("iron_chestplate")).build();
        Recorder others = new Recorder();
        run(others, FEET, 12, 0, args, AgilityPairCuesCrafting::sparePlates);
        clear();
        Recorder own = new Recorder();
        own.firstPerson = true;
        run(own, FEET, 12, 0, args, AgilityPairCuesCrafting::sparePlates);

        assertTrue(others.particles.stream().allMatch((Particle p) -> flatDistance(p.at()) < 0.5D));
        assertTrue(own.particles.stream().allMatch((Particle p) -> flatDistance(p.at()) > 1.5D));
    }

    private static double flatDistance(Vec3 at) {
        return Math.hypot(at.x() - FEET.x(), at.z() - FEET.z());
    }

    @Test
    void slideTackleFlashesTheBannerAndThrowsDustAhead() {
        Recorder sink = new Recorder();
        Rgb banner = new Rgb(170, 30, 30);
        FxArgs args = FxArgs.builder().vector("direction", new Vec3(0, 0, 1)).color("banner", banner).number("power", 1.0D).build();
        Vec3 contact = FEET.add(0.0D, 0.6D, 1.0D);
        AgilityPairCuesE.slideTackle(kit(sink, contact, 1, AgilityPairCuesE.TACKLE_TICKS, args));
        List<Vertex> drawn = frame();
        assertTrue(hasColour(drawn, banner.packed()));
        assertTrue(drawn.stream().filter((Vertex v) -> v.rgb() == SkillMaterial.AGILITY_AIR.packed())
                .anyMatch((Vertex v) -> v.at().z() > contact.z() + 0.5D));
        AgilityPairCuesE.slideTackle(kit(sink, contact, 0, AgilityPairCuesE.TACKLE_TICKS, args));
        assertEquals(2, sink.sounds.size());
        assertFalse(sink.particles.isEmpty());
    }

    @Test
    void lookoutLeapOpensABrassRingWithAGlintPerMarkAndOneSpyglassSound() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().integer("loot", 2).integer("caves", 1).number("reach", 160.0D).build();
        List<List<Vertex>> frames = run(sink, FEET, AgilityPairCuesDiscovery.LOOKOUT_TICKS, 12, args,
                AgilityPairCuesDiscovery::lookoutLeap);
        List<Vertex> drawn = all(frames);
        assertTrue(hasColour(drawn, SkillMaterial.DISCOVERY_BRASS.packed()));
        assertTrue(hasColour(drawn, SkillMaterial.AGILITY_AIR.packed()));
        assertTrue(hasColour(drawn, SkillMaterial.DISCOVERY_GLINT.packed()));
        assertTrue(drawn.stream().allMatch((Vertex v) -> v.at().y() >= FEET.y() && v.at().y() < FEET.y() + 0.5D));
        assertEquals(List.of(new Sound(Id.minecraft("item.spyglass.use"), FEET)), sink.sounds);
    }

    @Test
    void waymarkInkRunsAlongTheGroundTowardTheDestination() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().vector("toward", new Vec3(1, 0, 0)).number("distance", 200.0D).build();
        List<Vertex> drawn = all(run(sink, FEET, AgilityPairCuesDiscovery.WAYMARK_TICKS, 8, args, AgilityPairCuesDiscovery::waymarkRun));
        List<Vertex> ink = drawn.stream().filter((Vertex v) -> v.rgb() == SkillMaterial.DISCOVERY_BRASS.packed()).toList();
        assertFalse(ink.isEmpty());
        assertTrue(ink.stream().anyMatch((Vertex v) -> v.at().x() > FEET.x() + 1.5D));
        assertTrue(ink.stream().allMatch((Vertex v) -> Math.abs(v.at().z() - FEET.z()) < 0.2D && v.at().y() < FEET.y() + 0.2D));
        assertTrue(sink.sounds.isEmpty());
    }

    @Test
    void studiedDodgeTurnsFromAirToBrassAsTheSpeciesIsKnown() {
        Recorder sink = new Recorder();
        FxArgs strange = FxArgs.builder().number("known", 0.0D).vector("from", new Vec3(0, 0, 1)).build();
        List<Vertex> unknown = all(run(sink, FEET, AgilityPairCuesDiscovery.DODGE_TICKS, 4, strange, AgilityPairCuesDiscovery::studiedDodge));
        WorldMeshes.clear();
        FxArgs hunted = FxArgs.builder().number("known", 1.0D).vector("from", new Vec3(0, 0, 1)).build();
        List<Vertex> known = all(run(sink, FEET, AgilityPairCuesDiscovery.DODGE_TICKS, 4, hunted, AgilityPairCuesDiscovery::studiedDodge));
        assertTrue(hasColour(unknown, SkillMaterial.AGILITY_AIR.packed()));
        assertTrue(hasColour(known, SkillMaterial.DISCOVERY_BRASS.packed()));
        assertFalse(sink.particles.isEmpty());
    }

    @Test
    void studiedDodgeDrawsAReadableLineFromTheShooterPastTheBody() {
        FxArgs args = FxArgs.builder().number("known", 1.0D).vector("from", new Vec3(0, 0, 1)).build();
        AgilityPairCuesDiscovery.studiedDodge(kit(new Recorder(), FEET, 2, AgilityPairCuesDiscovery.DODGE_TICKS, args));
        List<Vertex> line = frame();
        Vec3 chest = FEET.add(0.0D, 1.1D, 0.0D);
        assertEquals(0.03D, thickness(line, chest.add(0.0D, 0.0D, -1.8D)), 0.005D);
        assertEquals(0.1D, thickness(line, chest.add(CueKit.side(new Vec3(0, 0, 1)).multiply(0.35D))), 0.005D);
    }

    /** How far apart the edges of a ribbon lie at the knot {@code at}. */
    private static double thickness(List<Vertex> ribbon, Vec3 at) {
        List<Vec3> edges = ribbon.stream().map(Vertex::at).filter((Vec3 point) -> point.distance(at) < 0.15D).toList();
        assertFalse(edges.isEmpty(), "no line at " + at);
        double widest = 0.0D;
        for (Vec3 a : edges) {
            for (Vec3 b : edges) {
                widest = Math.max(widest, a.distance(b));
            }
        }
        return widest;
    }

    @Test
    void bloodlineTetherEndsAtTheChestAndNeverReachesACamera() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("dx", 4.0D).number("dy", 0.0D).number("dz", 0.0D).build();
        List<Vertex> far = run(sink, FEET, 9, 6, args, AgilityPairCuesA::bloodlineDrain).get(6);
        Vec3 chest = FEET.add(4.0D, 0.9D, 0.0D);
        assertTrue(far.stream().anyMatch((Vertex v) -> v.at().distance(chest) < 0.1D));
        WorldMeshes.clear();
        sink.camera = new CueKit.Camera(new UiCamera(chest.x(), chest.y(), chest.z(), 0.0F, 0.0F, 70.0D), 800, 600, true);
        for (List<Vertex> frame : run(sink, FEET, 9, 8, args, AgilityPairCuesA::bloodlineDrain)) {
            for (Vertex v : frame) {
                assertTrue(v.at().distance(chest) >= CueKit.NEAR_CAMERA - 0.06D);
            }
        }
        assertTrue(sink.sounds.stream().noneMatch((Sound s) -> s.id().path().contains("burp")));
    }

    @Test
    void earthswimRipplesUnderTheGroundToTheExitAndErupts() {
        Recorder sink = new Recorder();
        FxArgs dive = FxArgs.builder().id("block", SAND).number("dx", 0.0D).number("dz", 6.0D).build();
        List<Vertex> drawn = all(run(sink, new Vec3(1.5D, 64.5D, 0.5D), 16, 15, dive, AgilityPairCuesExcavation::earthswim));
        assertFalse(drawn.isEmpty());
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.texture().equals(TradeArt.blockTexture(SAND))));
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.at().z() > 4.0D));
        assertTrue(sink.sounds.stream().anyMatch((Sound s) -> s.id().path().equals("block.gravel.break")));
        WorldMeshes.clear();
        Recorder erupt = new Recorder();
        FxArgs burst = FxArgs.builder().id("block", SAND).flag("erupt", true).number("radius", 2.5D).build();
        List<Vertex> ring = all(run(erupt, new Vec3(1.5D, 64.5D, 6.5D), 16, 8, burst, AgilityPairCuesExcavation::earthswim));
        assertFalse(ring.isEmpty());
        assertFalse(erupt.particles.isEmpty());
        assertTrue(erupt.sounds.stream().anyMatch((Sound s) -> s.id().path().equals("block.rooted_dirt.break")));
    }

    @Test
    void rollingLoamLaysARidgeOfTheGroundAndThudsAtItsEnd() {
        Recorder sink = new Recorder();
        FxArgs step = FxArgs.builder().id("block", SAND).number("dx", 0.0D).number("dz", 1.0D).build();
        List<Vertex> ridge = all(run(sink, new Vec3(1.5D, 64.5D, 3.5D), 8, 7, step, AgilityPairCuesExcavation::rollingLoam));
        assertFalse(ridge.isEmpty());
        assertTrue(ridge.stream().allMatch((Vertex v) -> v.texture().equals(TradeArt.blockTexture(SAND))));
        assertTrue(sink.sounds.stream().noneMatch((Sound s) -> s.id().path().equals("block.rooted_dirt.break")));
        WorldMeshes.clear();
        Recorder end = new Recorder();
        FxArgs stop = FxArgs.builder().id("block", SAND).number("dx", 0.0D).number("dz", 1.0D).flag("end", true).build();
        run(end, new Vec3(1.5D, 64.5D, 9.5D), 8, 7, stop, AgilityPairCuesExcavation::rollingLoam);
        assertTrue(end.sounds.stream().anyMatch((Sound s) -> s.id().path().equals("block.rooted_dirt.break")));
    }

    @Test
    void grazingStrideLiftsPollenAndChewsOnlyWhenAsked() {
        Rgb pollen = new Rgb(250, 220, 90);
        Recorder quiet = new Recorder();
        FxArgs brush = FxArgs.builder().color("pollen", pollen).id("plant", Id.minecraft("poppy")).number("count", 2).build();
        List<Vertex> drawn = all(run(quiet, FEET, AgilityPairCuesHerbalism.GRAZE_TICKS, 9, brush, AgilityPairCuesHerbalism::grazingStride));
        assertTrue(hasColour(drawn, pollen.packed()));
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.texture().equals(TradeArt.blockTexture(Id.minecraft("poppy")))));
        assertTrue(quiet.sounds.stream().noneMatch((Sound s) -> s.id().path().equals("entity.generic.eat")));
        WorldMeshes.clear();
        Recorder chewing = new Recorder();
        FxArgs chew = FxArgs.builder().color("pollen", pollen).number("count", 3).flag("chew", true).build();
        run(chewing, FEET, AgilityPairCuesHerbalism.GRAZE_TICKS, 9, chew, AgilityPairCuesHerbalism::grazingStride);
        assertTrue(chewing.sounds.stream().anyMatch((Sound s) -> s.id().path().equals("entity.generic.eat")));
    }

    @Test
    void brambleDashCagesTheCaughtInVinesAndLinesThePath() {
        Recorder caged = new Recorder();
        FxArgs snare = FxArgs.builder().flag("snare", true).number("ticks", 20).number("width", 0.6D)
                .color("vine", SkillMaterial.HERBALISM_LEAF).color("thorn", SkillMaterial.HERBALISM_ROOT).build();
        List<List<Vertex>> frames = run(caged, FEET, AgilityPairCuesHerbalism.BRAMBLE_TICKS, 30, snare, AgilityPairCuesHerbalism::brambleDash);
        List<Vertex> held = frames.get(10);
        assertTrue(held.stream().anyMatch((Vertex v) -> v.texture().equals(TradeArt.blockTexture(Id.minecraft("vine")))));
        assertTrue(hasColour(held, SkillMaterial.HERBALISM_ROOT.packed()));
        assertTrue(caged.sounds.stream().anyMatch((Sound s) -> s.id().path().equals("block.sweet_berry_bush.pick_berries")));
        WorldMeshes.clear();
        Recorder lined = new Recorder();
        FxArgs path = FxArgs.builder().number("dx", 0.0D).number("dz", 1.0D).color("vine", SkillMaterial.HERBALISM_LEAF).build();
        List<Vertex> vines = all(run(lined, FEET, AgilityPairCuesHerbalism.BRAMBLE_TICKS, 16, path, AgilityPairCuesHerbalism::brambleDash));
        assertTrue(vines.stream().anyMatch((Vertex v) -> v.at().z() > FEET.z() + 2.0D));
    }

    @Test
    void swarmWakeStreamsPollenTowardTheTarget() {
        Rgb pollen = new Rgb(250, 220, 90);
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("dx", 4.0D).number("dy", 1.0D).number("dz", 0.0D).number("bees", 3)
                .color("pollen", pollen).build();
        List<Vertex> drawn = all(run(sink, FEET, AgilityPairCuesHerbalism.SWARM_TICKS, 13, args, AgilityPairCuesHerbalism::swarmWake));
        assertTrue(hasColour(drawn, pollen.packed()));
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.at().x() > FEET.x() + 2.0D));
        assertTrue(sink.sounds.stream().anyMatch((Sound s) -> s.id().path().equals("entity.bee.pollinate")));
    }

    @Test
    void runItDownDrawsABloodLineToTheQuarryAndNothingWithoutOne() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().entity("target", TARGET).build();
        assertTrue(all(run(sink, FEET, 6, 4, args, AgilityPairCuesB::runItDown)).isEmpty());
        WorldMeshes.clear();
        sink.target = new Vec3(8.0D, 64.0D, 2.0D);
        List<Vertex> drawn = all(run(sink, FEET, 6, 4, args, AgilityPairCuesB::runItDown));
        assertTrue(hasColour(drawn, SkillMaterial.HUNTER_BLOOD.packed()));
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.at().x() > FEET.x() + 4.0D));
    }

    @Test
    void theQuarryLinesLeaveTheWaistWideEnoughToRead() {
        Vec3 waist = FEET.add(0.0D, 0.7D, 0.0D);
        Recorder chase = new Recorder();
        chase.target = new Vec3(8.0D, 64.0D, 2.0D);
        AgilityPairCuesB.runItDown(kit(chase, FEET, 4, 6, FxArgs.builder().entity("target", TARGET).build()));
        assertEquals(0.03D, thickness(frame(), waist.add(chase.target.subtract(FEET).multiply(0.4D))), 0.003D);

        WorldMeshes.clear();
        Vec3 next = new Vec3(14.0D, 65.0D, 2.0D);
        AgilityPairCuesB.nextQuarry(kit(new Recorder(), FEET, 9, 16, FxArgs.builder().vector("to", next).build()));
        List<Vertex> tracer = frame();
        assertEquals(0.03D, thickness(tracer, waist.add(next.subtract(waist).multiply(0.4D))), 0.003D);
        assertEquals(0.8D * 255.0D, tracer.stream().mapToInt(Vertex::alpha).max().orElseThrow(), 1.0D);
    }

    @Test
    void slidingTackleLightsOneBloodPipPerStackGiven() {
        Recorder none = new Recorder();
        assertFalse(hasColour(all(run(none, FEET, 9, 4, FxArgs.EMPTY, AgilityPairCuesB::slidingTackle)),
                SkillMaterial.HUNTER_BLOOD.packed()));
        WorldMeshes.clear();
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().integer("stacks", 4).flag("player", false).build();
        List<Vertex> drawn = all(run(sink, FEET, 9, 4, args, AgilityPairCuesB::slidingTackle));
        assertTrue(hasColour(drawn, SkillMaterial.HUNTER_BLOOD.packed()));
        assertTrue(sink.sounds.stream().anyMatch((Sound s) -> s.id().path().equals("block.tripwire.attach")));
    }

    @Test
    void nextQuarryRelightsThePipsAndRunsATracerToTheNextQuarry() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().integer("charges", 3).vector("to", new Vec3(14.0D, 65.0D, 2.0D)).build();
        List<Vertex> drawn = all(run(sink, FEET, 8, 5, args, AgilityPairCuesB::nextQuarry));
        assertTrue(hasColour(drawn, SkillMaterial.AGILITY_AIR.packed()));
        assertTrue(hasColour(drawn, SkillMaterial.HUNTER_BLOOD.packed()));
        assertTrue(sink.sounds.stream().anyMatch((Sound s) -> s.id().path().equals("item.goat_horn.sound.1")));
        WorldMeshes.clear();
        Recorder bare = new Recorder();
        assertFalse(hasColour(all(run(bare, FEET, 8, 5, FxArgs.builder().integer("charges", 3).build(),
                AgilityPairCuesB::nextQuarry)), SkillMaterial.HUNTER_BLOOD.packed()));
    }

    @Test
    void boreDashCracksTheMouthAndBurstsTheRockAhead() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().id("block", Id.minecraft("stone")).number("dx", 1.0D).number("dz", 0.0D).build();
        List<Vertex> drawn = all(run(sink, new Vec3(1.5D, 64.5D, 0.5D), 10, 9, args, AgilityPairCuesPickaxe::boreDash));
        assertFalse(drawn.isEmpty());
        assertFalse(sink.particles.isEmpty());
        assertEquals(1, sink.sounds.stream().filter((Sound s) -> s.id().path().equals("block.stone.break")).count());
    }

    @Test
    void iceAxeChipsTheWallAndSparksOnlyOnDeepslate() {
        Recorder stone = new Recorder();
        FxArgs plain = FxArgs.builder().id("block", Id.minecraft("stone")).number("fx", 1.0D).number("fy", 65.0D)
                .number("fz", 0.5D).number("nx", -1.0D).number("nz", 0.0D).build();
        List<Vertex> chips = all(run(stone, new Vec3(0.6D, 64.2D, 0.5D), 8, 7, plain, AgilityPairCuesPickaxe::iceAxe));
        assertFalse(chips.isEmpty());
        assertTrue(stone.particles.isEmpty());
        assertEquals(1, stone.sounds.size());
        WorldMeshes.clear();
        Recorder deep = new Recorder();
        FxArgs slate = FxArgs.builder().id("block", Id.minecraft("deepslate")).number("fx", 1.0D).number("fy", 65.0D)
                .number("fz", 0.5D).number("nx", -1.0D).number("nz", 0.0D).build();
        run(deep, new Vec3(0.6D, 64.2D, 0.5D), 8, 7, slate, AgilityPairCuesPickaxe::iceAxe);
        assertFalse(deep.particles.isEmpty());
    }

    @Test
    void tunnelRunnerThrowsMoreChipsAtTopRunShare() {
        Recorder slow = new Recorder();
        run(slow, new Vec3(0.5D, 64.5D, 0.5D), 6, 5, FxArgs.builder().id("block", Id.minecraft("stone")).number("share", 0.0D).build(),
                AgilityPairCuesPickaxe::tunnelRunner);
        Recorder fast = new Recorder();
        run(fast, new Vec3(0.5D, 64.5D, 0.5D), 6, 5, FxArgs.builder().id("block", Id.minecraft("stone")).number("share", 1.0D).build(),
                AgilityPairCuesPickaxe::tunnelRunner);
        assertTrue(fast.particles.size() > slow.particles.size());
    }

    @Test
    void riftLineDrawsAnAirLineAndTearsAtBothEndsAndSpeaksOnce() {
        FxArgs args = FxArgs.builder().number("dx", 0.0D).number("dy", 2.0D).number("dz", 30.0D).build();
        Recorder sink = new Recorder();
        List<Vertex> drawn = all(run(sink, FEET, AgilityPairCuesRift.LINE_TICKS, AgilityPairCuesRift.LINE_TICKS - 1, args,
                AgilityPairCuesRift::riftLine));
        assertTrue(hasColour(drawn, SkillMaterial.AGILITY_AIR.packed()));
        assertTrue(hasColour(drawn, SkillMaterial.RIFT_VIOLET.packed()));
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.at().z() > FEET.z() + 25.0D));
        assertEquals(1, sink.sounds.size());
    }

    @Test
    void returnRiftFlickersATearAtBothEndsOfTheShotsJump() {
        FxArgs args = FxArgs.builder().number("dx", 0.0D).number("dy", 0.0D).number("dz", 12.0D).build();
        Recorder sink = new Recorder();
        List<Vertex> drawn = all(run(sink, FEET.add(0, 1, 0), AgilityPairCuesRift.RETURN_TICKS, 3, args, AgilityPairCuesRift::returnRift));
        assertTrue(hasColour(drawn, SkillMaterial.RIFT_VIOLET.packed()));
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.at().z() < FEET.z() + 2.0D));
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.at().z() > FEET.z() + 10.0D));
        assertEquals(1, sink.sounds.size());
    }

    @Test
    void saddleDropPlaysThePigsOwnSaddle() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().id("mount", Id.minecraft("pig")).id("floor", SAND).number("height", 0.9D).number("width", 0.9D)
                .build();
        List<Vertex> drawn = all(run(sink, FEET, 10, 9, args, AgilityPairCuesB::saddleDrop));
        List<String> sounds = sink.sounds.stream().map((Sound s) -> s.id().path()).toList();
        assertEquals(List.of("entity.pig.saddle", "entity.pig.step"), sounds);
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.texture().equals(TradeArt.blockTexture(SAND))));
        assertTrue(hasColour(drawn, SkillMaterial.AGILITY_LEATHER.packed()));
    }

    @Test
    void runningPackGlintsOnlyAtACollar() {
        int gold = SkillMaterial.TAMING_GOLD.packed();
        Recorder wolf = new Recorder();
        List<Vertex> wolfDrawn = all(run(wolf, FEET, 8, 7, FxArgs.builder().id("pet", Id.minecraft("wolf")).id("floor", SAND).build(),
                AgilityPairCuesB::runningPack));
        assertTrue(hasColour(wolfDrawn, gold));
        assertTrue(wolfDrawn.stream().anyMatch((Vertex v) -> v.texture().equals(TradeArt.blockTexture(SAND))));
        assertFalse(wolf.particles.isEmpty());
        WorldMeshes.clear();
        Recorder parrot = new Recorder();
        List<Vertex> parrotDrawn = all(run(parrot, FEET, 8, 7, FxArgs.builder().id("pet", Id.minecraft("parrot")).id("floor", SAND)
                .build(), AgilityPairCuesB::runningPack));
        assertFalse(hasColour(parrotDrawn, gold));
    }

    @Test
    void windStrapsDrawOnePerBracketAndNothingInFirstPerson() {
        int leather = SkillMaterial.AGILITY_LEATHER.packed();
        Recorder sink = new Recorder();
        AgilityMoveCues.windStraps(kit(sink, FEET, 5, 6, FxArgs.builder().integer("bracket", 1).build()));
        long one = frame().stream().filter((Vertex v) -> v.rgb() == leather).count();
        WorldMeshes.clear();
        AgilityMoveCues.windStraps(kit(sink, FEET, 5, 6, FxArgs.builder().integer("bracket", 3).build()));
        long three = frame().stream().filter((Vertex v) -> v.rgb() == leather).count();
        assertTrue(one > 0);
        assertEquals(one * 3, three);
        WorldMeshes.clear();
        sink.firstPerson = true;
        AgilityMoveCues.windStraps(kit(sink, FEET, 5, 6, FxArgs.builder().integer("bracket", 4).build()));
        assertTrue(frame().isEmpty());
    }

    @Test
    void fearlessRollLaysAFlatScuffOfTheFloor() {
        assertEquals(3.3D, AgilityMoveCues.scuffLength(90.0D), 1.0E-9D);
        assertEquals(2.2D, AgilityMoveCues.scuffLength(10.0D), 1.0E-9D);
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().id("floor", SAND).vector("direction", new Vec3(0, 0, 1)).number("fall", 30.0D).build();
        AgilityMoveCues.fearlessRoll(kit(sink, FEET, 0, 16, args));
        List<Vertex> scuff = frame().stream().filter((Vertex v) -> v.texture().equals(TradeArt.blockTexture(SAND))).toList();
        assertFalse(scuff.isEmpty());
        double y = scuff.get(0).at().y();
        assertTrue(scuff.stream().allMatch((Vertex v) -> Math.abs(v.at().y() - y) < 1.0E-3D));
        assertTrue(sink.sounds.stream().noneMatch((Sound s) -> s.id().path().contains("note_block")));
    }

    @Test
    void windIgniteKicksFloorGritWithNoFire() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().id("floor", SAND).vector("direction", new Vec3(0, 0, 1)).build();
        List<Vertex> drawn = all(run(sink, FEET, 8, 7, args, AgilityMoveCues::windIgnite));
        assertTrue(hasColour(drawn, SkillMaterial.AGILITY_AIR.packed()));
        assertFalse(sink.particles.isEmpty());
        for (Particle p : sink.particles) {
            assertFalse(p.id().path().contains("flame") || p.id().path().contains("spark"), p.id().toString());
        }
        for (Sound s : sink.sounds) {
            assertFalse(s.id().path().contains("blaze") || s.id().path().contains("fire"), s.id().toString());
        }
    }

    @Test
    void platesShedLoosensTheStrapsWithNoGreyShell() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().integer("bracket", 2).vector("direction", new Vec3(0, 0, 1)).build();
        List<Vertex> drawn = all(run(sink, FEET, 9, 8, args, AgilityMoveCues::platesShed));
        assertTrue(hasColour(drawn, SkillMaterial.AGILITY_LEATHER.packed()));
        assertFalse(hasColour(drawn, 0xC8CCD4));
        assertTrue(sink.sounds.stream().noneMatch((Sound s) -> s.id().path().contains("iron") || s.id().path().contains("anvil")
                || s.id().path().contains("netherite")));
    }

    @Test
    void hamstringNickHoldsAtTheShinAndDropsEndOnTheGround() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("dx", 1.0D).number("dz", 0.0D).number("height", 1.9D).build();
        List<Vertex> drawn = all(run(sink, FEET, 8, 12, args, AgilityPairCuesA::hamstring));
        assertTrue(hasColour(drawn, SkillMaterial.TRAGOUL_BLOOD.packed()));
        assertTrue(drawn.stream().allMatch((Vertex v) -> v.at().y() >= 64.0D));
        assertTrue(sink.sounds.stream().noneMatch((Sound s) -> s.id().path().contains("hurt") || s.id().path().contains("sweep")));
    }

    @Test
    void inkKickTintsItsInkAndAddsAPaleWake() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("dx", 0.0D).number("dz", 1.0D).color("tint", AgilityPairCuesA.INK).build();
        List<Vertex> drawn = all(run(sink, FEET, 10, 9, args, AgilityPairCuesA::inkKick));
        assertTrue(hasColour(drawn, SkillMaterial.AGILITY_AIR.packed()));
        assertNotEquals(0, sink.particles.size());
        assertEquals(List.of(new Sound(Id.minecraft("entity.squid.squirt"), FEET)), sink.sounds);
    }

    @Test
    void anInkFieldAlreadyPlaysTheSquirtSoItsKickIsSilent() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("dz", 1.0D).flag("field", true).build();
        run(sink, FEET, 10, 9, args, AgilityPairCuesA::inkKick);
        assertTrue(sink.sounds.isEmpty());
        assertFalse(sink.particles.isEmpty());
    }

    @Test
    void waterRunnerDrawsAWakeBehindTheFeetWithOneSplash() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("dz", 1.0D).flag("start", true).build();
        List<Vertex> drawn = all(run(sink, FEET, 10, 9, args, AgilityPairCuesSeaborne::waterRunner));
        assertTrue(hasColour(drawn, SkillMaterial.SEABORNE_WATER.packed()));
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.at().z() < FEET.z() - 0.8D));
        assertTrue(drawn.stream().allMatch((Vertex v) -> v.at().y() < FEET.y() + 0.6D));
        assertEquals(1, sink.sounds.size());
    }

    @Test
    void harpoonArrivalShowsTheWaterRingAndASingleTridentHit() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().flag("arrive", true).number("radius", 2.0D).flag("wet", true).build();
        List<Vertex> drawn = all(run(sink, FEET, 12, 11, args, AgilityPairCuesSeaborne::harpoonLeap));
        assertTrue(hasColour(drawn, SkillMaterial.SEABORNE_WATER.packed()));
        assertTrue(drawn.stream().anyMatch((Vertex v) -> v.at().distance(FEET) > 1.5D));
        assertEquals(1, sink.sounds.size());
        assertEquals(Id.minecraft("item.trident.hit"), sink.sounds.getFirst().id());
    }

    @Test
    void vaultPlantsALeatherPalmOnTheRailAndKicksTheRailsChipsBack() {
        Recorder sink = new Recorder();
        Vec3 rail = new Vec3(2.3D, 65.0D, 0.5D);
        Id fence = Id.minecraft("spruce_fence");
        FxArgs args = FxArgs.builder().vector("direction", new Vec3(1, 0, 0)).vector("rail", rail).id("block", fence).build();
        List<List<Vertex>> frames = run(sink, FEET.add(1.8D, 1.7D, 0.0D), 10, 9, args, AgilityMoveCues::vault);

        List<Vertex> palm = frames.get(0).stream()
                .filter((Vertex v) -> v.rgb() == SkillMaterial.AGILITY_LEATHER.packed() && v.alpha() > 0).toList();
        assertFalse(palm.isEmpty());
        assertTrue(palm.stream().allMatch((Vertex v) -> v.at().distance(rail) < 0.2D && Math.abs(v.at().y() - rail.y()) < 0.03D));
        List<Vertex> chips = all(frames).stream().filter((Vertex v) -> v.texture().equals(TradeArt.blockTexture(fence))).toList();
        assertFalse(chips.isEmpty());
        assertTrue(chips.stream().allMatch((Vertex v) -> v.at().x() <= rail.x() + 0.15D), "chips kick back off the rail");
        assertTrue(hasColour(all(frames), SkillMaterial.AGILITY_AIR.packed()));
        assertEquals(List.of(new Sound(Id.minecraft("item.armor.equip_leather"), rail)), sink.sounds);
    }

    @Test
    void everyEmberWakePatchStaysWhenTheNextOneIsLaid() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().integer("life", 40).build();
        Vec3 next = FEET.add(2.0D, 0.0D, 0.0D);
        AgilityPairCuesNether.emberWake(kit(sink, FEET, 3, AgilityPairCuesNether.WAKE_TICKS, args));
        AgilityPairCuesNether.emberWake(kit(sink, next, 1, AgilityPairCuesNether.WAKE_TICKS, args));

        List<Vertex> patches = frame();
        assertTrue(patches.stream().anyMatch((Vertex v) -> CueKit.flat(v.at().subtract(FEET)).length() < 0.6D));
        assertTrue(patches.stream().anyMatch((Vertex v) -> CueKit.flat(v.at().subtract(next)).length() < 0.6D));
    }

    @Test
    void aKernelVaultPlantsOnTheObstacleAheadOfTheTakeOff() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("height", 1.5D).vector("direction", new Vec3(1, 0, 0)).build();
        List<Vertex> first = run(sink, FEET, 10, 0, args, AgilityMoveCues::vault).get(0);

        Vec3 rail = FEET.add(0.8D, 1.0D, 0.0D);
        List<Vertex> palm = first.stream().filter((Vertex v) -> v.rgb() == SkillMaterial.AGILITY_LEATHER.packed()).toList();
        assertFalse(palm.isEmpty());
        assertTrue(palm.stream().allMatch((Vertex v) -> v.at().distance(rail) < 0.2D));
        assertEquals(1, sink.sounds.size());
    }
}
