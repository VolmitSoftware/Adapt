package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.client.ui.UiCamera;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Swords pair cues of the effect pass, drawn against a recording sink. */
class SwordsPairCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);
    private static final int GROUND_CELL = 63;
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final UUID SELF = new UUID(7L, 9L);
    private static final UUID PET = new UUID(3L, 4L);
    private static final UUID MOB = new UUID(5L, 6L);
    private static final int ENTITY = 11;
    private static final CueKit.Blade THIRD_PERSON_BLADE = new CueKit.Blade(FEET.add(-0.35D, 0.9D, 0.4D),
            FEET.add(-0.35D, 1.6D, 1.2D), FEET.add(0.35D, 0.9D, 0.4D), false);

    private record Particle(Id type, Vec3 at) {
    }

    private record Drawn(Object key, WorldMeshes.Mesh mesh) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final boolean firstPerson;
        private final List<String> sounds = new ArrayList<>();
        private final List<Particle> particles = new ArrayList<>();
        private final List<Drawn> meshes = new ArrayList<>();
        private final Map<UUID, Vec3> positions = new HashMap<>();
        private CueKit.Camera camera;
        private CueKit.Blade blade;
        private double bodyYaw = Double.NaN;

        Recorder(boolean firstPerson) {
            this.firstPerson = firstPerson;
        }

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
            sounds.add(sound.toString());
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
            return SOUTH;
        }

        @Override
        public Vec3 position(UUID entity) {
            return positions.get(entity);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return firstPerson;
        }

        @Override
        public boolean self(UUID entity) {
            return SELF.equals(entity);
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

        @Override
        public double bodyYaw(int entityId) {
            return bodyYaw;
        }

        @Override
        public CueKit.Blade blade(int entityId) {
            return blade;
        }

        @Override
        public CueKit.Blade blade(UUID entity) {
            return SELF.equals(entity) ? blade : null;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(new Drawn(key, mesh));
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            meshes.add(new Drawn(key, frames.apply(0)));
        }

        List<Id> particleTypes() {
            List<Id> types = new ArrayList<>();
            for (Particle particle : particles) {
                types.add(particle.type());
            }
            return types;
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static Recorder draw(Recorder sink, int age, int lifetime, FxArgs args, Consumer<CueKit> drawing) {
        drawing.accept(new CueKit(sink, age, lifetime, true, FEET, args, ENTITY, Id.adapt("swords"), new Random(3)));
        return sink;
    }

    private static WorldMeshes.Batch batch(WorldMeshes.Mesh mesh) {
        WorldMeshes.clear();
        WorldMeshes.show("probe", mesh);
        List<WorldMeshes.Batch> batches = WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F);
        assertEquals(1, batches.size());
        return batches.get(0);
    }

    private static List<Vec3> points(WorldMeshes.Mesh mesh) {
        WorldMeshes.Batch batch = batch(mesh);
        float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
        List<Vec3> points = new ArrayList<>();
        for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
            points.add(new Vec3(v[at], v[at + 1], v[at + 2]));
        }
        return points;
    }

    private static Vec3 centre(List<Vec3> points) {
        Vec3 sum = Vec3.ZERO;
        for (Vec3 point : points) {
            sum = sum.add(point);
        }
        return sum.multiply(1.0D / points.size());
    }

    private static double span(List<Vec3> points) {
        double longest = 0.0D;
        for (Vec3 a : points) {
            for (Vec3 b : points) {
                longest = Math.max(longest, a.subtract(b).length());
            }
        }
        return longest;
    }

    private static List<WorldMeshes.Mesh> textured(Recorder sink, Id texture) {
        List<WorldMeshes.Mesh> found = new ArrayList<>();
        for (Drawn drawn : sink.meshes) {
            if (batch(drawn.mesh()).texture().equals(texture)) {
                found.add(drawn.mesh());
            }
        }
        return found;
    }

    private static int rgb(WorldMeshes.Mesh mesh) {
        return batch(mesh).colors()[0] & 0xFFFFFF;
    }

    /** A first-person camera at eye height looking south, with the blade low at the main-hand corner. */
    private static Recorder firstPerson(double fov, int width, int height) {
        Recorder sink = new Recorder(true);
        Vec3 eye = FEET.add(0.0D, 1.62D, 0.0D);
        sink.camera = new CueKit.Camera(new UiCamera(eye.x(), eye.y(), eye.z(), 0.0F, 0.0F, fov), width, height, true);
        sink.blade = new CueKit.Blade(eye.add(-0.45D, -0.45D, 0.6D), eye.add(-0.15D, -0.05D, 1.1D), null, true);
        return sink;
    }

    private static FxArgs draught(int count, boolean extended) {
        return FxArgs.builder().color("color", Rgb.of(0x7CAFC6)).integer("count", count).flag("extended", extended).build();
    }

    @Test
    void tonicEdgeDrawsNeitherAClockNorAnExperienceGlint() {
        Recorder sink = new Recorder(false);
        sink.blade = THIRD_PERSON_BLADE;
        for (int age = 0; age < 20; age++) {
            draw(sink, age, 20, draught(3, true), SwordsPairCues::tonicEdge);
        }
        assertFalse(sink.particleTypes().contains(Id.adapt("xp_glint")));
        for (Drawn drawn : sink.meshes) {
            WorldMeshes.clear();
            WorldMeshes.show("probe", drawn.mesh());
            List<WorldMeshes.Batch> batches = WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F);
            if (batches.isEmpty()) {
                continue;
            }
            Id texture = batches.get(0).texture();
            assertFalse(texture.path().contains("clock") || texture.path().contains("xp"), texture.toString());
        }
    }

    @Test
    void tonicEdgeWispCountFollowsTheCountClampedOneToFive() {
        assertEquals(5, textured(draw(new Recorder(false), 8, 20, draught(7, false), SwordsPairCues::tonicEdge), SwordsPairCues.VEIL).size());
        assertEquals(1, textured(draw(new Recorder(false), 8, 20, draught(0, false), SwordsPairCues::tonicEdge), SwordsPairCues.VEIL).size());
        assertEquals(2, textured(draw(new Recorder(false), 8, 20, draught(2, false), SwordsPairCues::tonicEdge), SwordsPairCues.VEIL).size());
    }

    @Test
    void tonicEdgeWispsHangStillFromTickSixToFourteenInThePotionColour() {
        WorldMeshes.Mesh early = textured(draw(new Recorder(false), 6, 20, draught(1, false), SwordsPairCues::tonicEdge), SwordsPairCues.VEIL).get(0);
        WorldMeshes.Mesh late = textured(draw(new Recorder(false), 14, 20, draught(1, false), SwordsPairCues::tonicEdge), SwordsPairCues.VEIL).get(0);
        Vec3 a = centre(points(early));
        Vec3 b = centre(points(late));
        assertTrue(a.subtract(b).length() < 1.0E-4D, a + " " + b);
        assertEquals(0x7CAFC6, rgb(early));
    }

    @Test
    void tonicEdgeShowsTheWielderOneWispLowBesideTheSword() {
        Recorder sink = draw(firstPerson(70.0D, 1920, 1080), 8, 20, draught(3, false), SwordsPairCues::tonicEdge);
        List<WorldMeshes.Mesh> wisps = textured(sink, SwordsPairCues.VEIL);
        assertEquals(1, wisps.size());
        CueKit kit = new CueKit(sink, 8, 20, true, FEET, FxArgs.EMPTY, ENTITY, Id.adapt("swords"), new Random(3));
        for (Vec3 point : points(wisps.get(0))) {
            assertFalse(kit.inCentreThird(point), point.toString());
        }
    }

    @Test
    void tonicEdgeGlintsTheBladeOnEveryHitAndRunsBrighterOnAKillExtension() {
        Recorder bare = new Recorder(false);
        Recorder hit = new Recorder(false);
        hit.blade = THIRD_PERSON_BLADE;
        Recorder extended = new Recorder(false);
        extended.blade = THIRD_PERSON_BLADE;
        int without = draw(bare, 1, 20, draught(1, false), SwordsPairCues::tonicEdge).meshes.size();
        int withHit = draw(hit, 1, 20, draught(1, false), SwordsPairCues::tonicEdge).meshes.size();
        int withKill = draw(extended, 1, 20, draught(1, true), SwordsPairCues::tonicEdge).meshes.size();
        assertEquals(without + 1, withHit);
        assertEquals(withHit, withKill);
    }

    @Test
    void splashCutDrawsTwoRingsAndAStainAtTheSlashCentre() {
        FxArgs args = FxArgs.builder().color("color", Rgb.of(0x7CAFC6)).number("radius", 4.5D).build();
        assertEquals(3, draw(new Recorder(false), 2, 14, args, SwordsPairCues::splashCut).meshes.size());
    }

    @Test
    void theFirstPersonBladeCutStaysOutOfTheCentreThirdAtWideAndSquareScreens() {
        for (int[] screen : new int[][]{{1920, 1080}, {1024, 768}}) {
            Recorder sink = firstPerson(70.0D, screen[0], screen[1]);
            sink.blade = new CueKit.Blade(sink.blade.hilt(), sink.camera.position().add(0.0D, 0.0D, 1.5D), null, true);
            CueKit kit = new CueKit(sink, 0, 12, true, FEET, FxArgs.EMPTY, ENTITY, Id.adapt("swords"), new Random(3));
            BladeLine blade = BladeLine.of(kit);
            double reach = blade.reach(kit);
            assertTrue(reach < 1.0D);
            assertFalse(kit.inCentreThird(blade.along(reach)));
        }
    }

    @Test
    void stolenSecondLaysSandDownTheBladeThatGrowsAndGlintsAtTheTip() {
        double last = 0.0D;
        for (int age = 0; age <= 4; age++) {
            Recorder sink = new Recorder(false);
            sink.blade = THIRD_PERSON_BLADE;
            draw(sink, age, 12, FxArgs.EMPTY, SwordsPairCues::stolenSecond);
            List<Vec3> all = new ArrayList<>();
            for (WorldMeshes.Mesh band : textured(sink, SwordsPairCues.TIME_SAND)) {
                all.addAll(points(band));
            }
            double length = span(all);
            assertTrue(length >= last - 1.0E-6D, "age " + age);
            last = length;
            assertFalse(sink.sounds.contains("minecraft:block.note_block.chime"));
        }
        Recorder sink = new Recorder(false);
        sink.blade = THIRD_PERSON_BLADE;
        draw(sink, 4, 12, FxArgs.EMPTY, SwordsPairCues::stolenSecond);
        Vec3 glint = centre(points(sink.meshes.get(sink.meshes.size() - 1).mesh()));
        assertTrue(glint.subtract(THIRD_PERSON_BLADE.tip()).length() < 0.05D, glint.toString());
    }

    @Test
    void learnedWeaknessLiftsAPageAndFlingsSteelStarsAndOnlyAPiercingHitAddsTheRing() {
        Recorder plain = new Recorder(false);
        Recorder pierced = new Recorder(false);
        for (int age = 0; age < 9; age++) {
            draw(plain, age, 10, FxArgs.builder().flag("pierce", false).build(), SwordsDiscoveryCues::learnedWeakness);
            draw(pierced, age, 10, FxArgs.builder().flag("pierce", true).build(), SwordsDiscoveryCues::learnedWeakness);
        }
        assertTrue(plain.sounds.contains("minecraft:entity.player.attack.crit"));
        assertTrue(plain.particleTypes().contains(Id.adapt("swords/glint")));
        assertFalse(plain.meshes.isEmpty());
        assertTrue(pierced.meshes.size() > plain.meshes.size());
    }

    @Test
    void delverOpensABrassRingAndAPalerOneWithAChime() {
        Recorder sink = new Recorder(false);
        for (int age = 0; age < 10; age++) {
            draw(sink, age, 12, FxArgs.EMPTY, SwordsDiscoveryCues::delver);
        }
        assertTrue(sink.sounds.contains("minecraft:block.amethyst_block.resonate"));
        assertTrue(sink.meshes.size() >= 2);
    }

    @Test
    void duelNotesDrawsOnlyForItsOwnerAndTheStruckCreatureTurnsAPage() {
        FxArgs mine = FxArgs.builder().entity("viewer", SELF).vector("from", FEET.add(0.0D, 0.0D, -4.0D)).flag("origin", true).build();
        FxArgs theirs = FxArgs.builder().entity("viewer", new UUID(1L, 2L)).vector("from", FEET).flag("origin", true).build();
        Recorder owner = new Recorder(false);
        Recorder stranger = new Recorder(false);
        for (int age = 0; age < 10; age++) {
            draw(owner, age, 14, mine, SwordsDiscoveryCues::duelNotes);
            draw(stranger, age, 14, theirs, SwordsDiscoveryCues::duelNotes);
        }
        assertTrue(owner.sounds.contains("minecraft:item.book.page_turn"));
        assertFalse(owner.meshes.isEmpty());
        assertTrue(stranger.meshes.isEmpty());
        assertTrue(stranger.sounds.isEmpty());
    }

    @Test
    void duelNotesRunsALineToEachMemberAndChimesForIt() {
        FxArgs args = FxArgs.builder().entity("viewer", SELF).vector("from", FEET.add(0.0D, 0.0D, -6.0D)).flag("origin", false).build();
        Recorder sink = new Recorder(false);
        for (int age = 0; age < 12; age++) {
            draw(sink, age, 14, args, SwordsDiscoveryCues::duelNotes);
        }
        assertTrue(sink.sounds.contains("minecraft:block.amethyst_block.chime"));
        assertTrue(sink.meshes.size() >= 2);
    }

    @Test
    void stolenRunesInkIsVioletAndLandsOnTheWieldersOwnBlade() {
        Recorder sink = firstPerson(70.0D, 1920, 1080);
        sink.positions.put(SELF, FEET.add(0.0D, 0.0D, -2.0D));
        FxArgs args = FxArgs.builder().entity("to", SELF).build();
        draw(sink, 0, 14, args, SwordsPairCues::stolenRunes);
        assertEquals(SkillMaterial.ENCHANTING_INK.packed(), rgb(sink.meshes.get(0).mesh()));
        Recorder landing = firstPerson(70.0D, 1920, 1080);
        landing.positions.put(SELF, FEET.add(0.0D, 0.0D, -2.0D));
        landing.blade = sink.blade;
        draw(landing, 9, 14, args, SwordsPairCues::stolenRunes);
        assertTrue(landing.particleTypes().contains(Id.adapt("xp_glint")));
        Vec3 middle = sink.blade.hilt().add(sink.blade.tip()).multiply(0.5D);
        for (Particle particle : landing.particles) {
            if (particle.type().equals(Id.adapt("xp_glint"))) {
                assertTrue(particle.at().subtract(middle).length() < 1.0E-6D);
            }
        }
    }

    @Test
    void flowingScriptWritesAsFarAsTheStacksReachAndRaisedAddsTheGreenTip() {
        double one = scriptLength(1, false);
        double five = scriptLength(5, false);
        double nine = scriptLength(9, false);
        assertTrue(one < five);
        assertEquals(five, nine, 1.0E-6D);
        Recorder plain = new Recorder(false);
        plain.blade = THIRD_PERSON_BLADE;
        draw(plain, 8, 16, FxArgs.builder().integer("stacks", 5).build(), SwordsPairCues::flowingScript);
        assertEquals(SkillMaterial.ENCHANTING_INK.packed(), rgb(textured(plain, SwordsPairCues.RUNE_BAND).get(0)));
        Recorder raised = new Recorder(false);
        raised.blade = THIRD_PERSON_BLADE;
        draw(raised, 8, 16, FxArgs.builder().integer("stacks", 5).flag("raised", true).build(), SwordsPairCues::flowingScript);
        assertEquals(plain.meshes.size() + 1, raised.meshes.size());
        assertTrue(raised.sounds.contains("minecraft:entity.experience_orb.pickup"));
        assertFalse(plain.sounds.contains("minecraft:entity.experience_orb.pickup"));
    }

    @Test
    void flowingScriptRunsBesideTheWieldersBladeClearOfTheCentreThird() {
        for (int[] screen : new int[][]{{1920, 1080}, {1024, 768}}) {
            Recorder sink = firstPerson(70.0D, screen[0], screen[1]);
            draw(sink, 8, 30, FxArgs.builder().integer("stacks", 5).build(), SwordsPairCues::flowingScript);
            CueKit kit = new CueKit(sink, 8, 30, true, FEET, FxArgs.EMPTY, ENTITY, Id.adapt("swords"), new Random(3));
            List<Vec3> corners = points(textured(sink, SwordsPairCues.RUNE_BAND).get(0));
            assertTrue(span(corners) > 0.4D, "long enough to read");
            for (Vec3 corner : corners) {
                assertFalse(kit.inCentreThird(corner), corner.toString());
            }
        }
    }

    private static double scriptLength(int stacks, boolean raised) {
        Recorder sink = new Recorder(false);
        sink.blade = THIRD_PERSON_BLADE;
        draw(sink, 8, 16, FxArgs.builder().integer("stacks", stacks).flag("raised", raised).build(), SwordsPairCues::flowingScript);
        return span(points(textured(sink, SwordsPairCues.RUNE_BAND).get(0)));
    }

    @Test
    void windCutterRingReachesTheThrownMobsByTickTwoAndHitsShowOnlyOnThem() {
        Recorder sink = new Recorder(false);
        Vec3 mob = FEET.add(0.0D, 0.0D, 2.5D);
        sink.positions.put(MOB, mob);
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).number("radius", 4.0D).number("reach", 2.5D)
                .entity("m0", MOB).build();
        draw(sink, 2, 10, args, SwordsPairCues::windCutter);
        List<WorldMeshes.Mesh> rings = textured(sink, SwordsPairCues.GUST);
        assertEquals(1, rings.size());
        double furthest = 0.0D;
        for (Vec3 point : points(rings.get(0))) {
            furthest = Math.max(furthest, CueKit.flat(point.subtract(FEET)).length());
        }
        assertEquals(2.5D, furthest, 0.02D);
        List<WorldMeshes.Mesh> hits = textured(sink, SwordsPairCues.IMPACT);
        assertEquals(1, hits.size());
        assertTrue(centre(points(hits.get(0))).subtract(mob.add(0.0D, 1.0D, 0.0D)).length() < 0.35D);
        Recorder later = new Recorder(false);
        later.positions.put(MOB, mob);
        draw(later, 3, 10, args, SwordsPairCues::windCutter);
        assertTrue(textured(later, SwordsPairCues.IMPACT).isEmpty());
    }

    @Test
    void windCutterLeavesTheQuarterAheadOfTheEyesOpenInFirstPerson() {
        Recorder sink = firstPerson(70.0D, 1920, 1080);
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).number("radius", 4.0D).number("reach", 2.0D).build();
        draw(sink, 3, 10, args, SwordsPairCues::windCutter);
        for (Vec3 point : points(sink.meshes.get(0).mesh())) {
            Vec3 out = CueKit.flat(point.subtract(FEET));
            double angle = Math.toDegrees(Math.acos(Math.max(-1.0D, Math.min(1.0D, out.normalize().dot(SOUTH)))));
            assertTrue(angle >= 44.0D, "angle " + angle);
        }
    }

    @Test
    void packDuelCollarFollowsThePetAndDrawsNoRope() {
        Recorder first = new Recorder(false);
        first.positions.put(PET, FEET.add(2.0D, 0.0D, 0.0D));
        FxArgs args = FxArgs.builder().entity("pet", PET).number("neck", 0.6D).number("girth", 0.35D).build();
        draw(first, 2, 12, args, SwordsPairCues::packDuel);
        Recorder moved = new Recorder(false);
        moved.positions.put(PET, FEET.add(4.0D, 0.0D, 1.0D));
        draw(moved, 2, 12, args, SwordsPairCues::packDuel);
        Vec3 a = centre(points(first.meshes.get(0).mesh()));
        Vec3 b = centre(points(moved.meshes.get(0).mesh()));
        assertEquals(2.0D, b.x() - a.x(), 0.05D);
        assertEquals(1.0D, b.z() - a.z(), 0.05D);
        assertEquals(FEET.y() + 0.6D, a.y(), 0.1D);
        assertTrue(draw(new Recorder(false), 2, 12, args, SwordsPairCues::packDuel).meshes.isEmpty());
    }

    @Test
    void executionBurstDomeIsHalvedForACameraInsideAndWholeOutside() {
        FxArgs args = FxArgs.builder().number("radius", 4.0D).build();
        Recorder inside = new Recorder(false);
        inside.camera = new CueKit.Camera(new UiCamera(FEET.x() + 1.0D, FEET.y() + 1.6D, FEET.z(), 90.0F, 0.0F, 70.0D), 1920, 1080, false);
        draw(inside, 4, 30, args, SwordsPairCues::executionBurst);
        Recorder outside = new Recorder(false);
        outside.camera = new CueKit.Camera(new UiCamera(FEET.x() + 9.0D, FEET.y() + 1.6D, FEET.z(), 90.0F, 0.0F, 70.0D), 1920, 1080, false);
        draw(outside, 4, 30, args, SwordsPairCues::executionBurst);
        List<WorldMeshes.Mesh> half = textured(inside, SwordsPairCues.BLOOD_GLOBE);
        List<WorldMeshes.Mesh> whole = textured(outside, SwordsPairCues.BLOOD_GLOBE);
        boolean nearSide = false;
        for (Vec3 point : points(whole.get(0))) {
            nearSide |= point.x() > FEET.x() + 1.0D;
        }
        assertTrue(nearSide);
        for (Vec3 point : points(half.get(0))) {
            assertTrue(point.x() <= FEET.x() + 0.05D, point.toString());
        }
    }

    @Test
    void executionBurstRimReachesTheRadiusByTickSix() {
        Recorder sink = new Recorder(false);
        draw(sink, 6, 30, FxArgs.builder().number("radius", 4.0D).build(), SwordsPairCues::executionBurst);
        double furthest = 0.0D;
        for (Vec3 point : points(sink.meshes.get(0).mesh())) {
            furthest = Math.max(furthest, CueKit.flat(point.subtract(FEET)).length());
        }
        assertEquals(4.0D, furthest, 0.05D);
    }

    @Test
    void brokenBladeSwapDrawsNoShardsAndNeitherPathPlaysTheItemBreak() {
        Recorder swap = new Recorder(false);
        swap.blade = THIRD_PERSON_BLADE;
        Recorder broke = new Recorder(false);
        broke.blade = THIRD_PERSON_BLADE;
        for (int age = 0; age < 10; age++) {
            draw(swap, age, 10, FxArgs.EMPTY, SwordsPairCues::brokenBlade);
            draw(broke, age, 10, FxArgs.builder().flag("broke", true).build(), SwordsPairCues::brokenBlade);
        }
        assertFalse(swap.particleTypes().contains(Id.adapt("swords/shard")));
        assertTrue(broke.particleTypes().contains(Id.adapt("swords/shard")));
        assertFalse(swap.sounds.contains("minecraft:entity.item.break"));
        assertFalse(broke.sounds.contains("minecraft:entity.item.break"));
    }

    @Test
    void brokenBladeWrapsOneFistInFirstPersonAndBothInThirdPerson() {
        Recorder own = firstPerson(70.0D, 1920, 1080);
        draw(own, 3, 10, FxArgs.EMPTY, SwordsPairCues::brokenBlade);
        Recorder seen = new Recorder(false);
        seen.blade = THIRD_PERSON_BLADE;
        draw(seen, 3, 10, FxArgs.EMPTY, SwordsPairCues::brokenBlade);
        assertEquals(1, textured(own, SwordsPairCues.STITCH).size());
        assertEquals(2, textured(seen, SwordsPairCues.STITCH).size());
        Vec3 wrap = centre(points(textured(own, SwordsPairCues.STITCH).get(0)));
        assertTrue(wrap.subtract(own.blade.hilt()).length() < 0.05D);
    }

    @Test
    void blindsideMarkSitsOnTheTargetsSideFacingTheAttacker() {
        Recorder sink = new Recorder(false);
        Vec3 target = FEET.add(0.0D, 0.0D, 2.0D);
        sink.positions.put(MOB, target);
        FxArgs args = FxArgs.builder().entity("target", MOB).number("height", 1.1D).number("skin", 0.32D).build();
        draw(sink, 1, 12, args, SwordsPairCues::blindsideMark);
        assertEquals(2, sink.meshes.size());
        Vec3 nick = centre(points(sink.meshes.get(0).mesh()));
        assertEquals(target.z() - 0.32D, nick.z(), 0.05D);
        assertEquals(target.y() + 1.1D, nick.y(), 0.1D);
        assertTrue(draw(new Recorder(false), 1, 12, args, SwordsPairCues::blindsideMark).meshes.isEmpty());
    }

    @Test
    void witherWoundKeepsItsAngleInTheTargetsBodyFrame() {
        FxArgs args = FxArgs.builder().integer("ticks", 60).number("angle", 90.0D).number("chest", 1.1D).number("skin", 0.32D).build();
        Recorder facingSouth = new Recorder(false);
        facingSouth.bodyYaw = 0.0D;
        draw(facingSouth, 5, 60, args, SwordsCues::witherWound);
        Recorder turned = new Recorder(false);
        turned.bodyYaw = 90.0D;
        draw(turned, 5, 60, args, SwordsCues::witherWound);
        Vec3 a = centre(points(facingSouth.meshes.get(0).mesh())).subtract(FEET);
        Vec3 b = centre(points(turned.meshes.get(0).mesh())).subtract(FEET);
        assertTrue(a.x() < -0.3D, a.toString());
        assertTrue(b.z() < -0.3D, b.toString());
    }

    @Test
    void witherbladeHitPlaysNoWitherHurt() {
        Recorder sink = new Recorder(false);
        for (int age = 0; age < 8; age++) {
            draw(sink, age, 8, FxArgs.builder().vector("direction", SOUTH).build(), SwordsCues::witherHit);
        }
        assertFalse(sink.sounds.contains("minecraft:entity.wither.hurt"));
        assertNotEquals(0, sink.meshes.size());
    }

    @Test
    void orreryOpensAChalkRingAndPlacesStoneWhenItForms() {
        Recorder sink = new Recorder(false);
        draw(sink, 0, 10, orrery(0), SwordsPairCues::orrery);
        assertNotEquals(0, sink.meshes.size());
        assertEquals(SkillMaterial.ARCHITECT_CHALK.packed(), rgb(sink.meshes.get(0).mesh()));
        assertEquals(List.of("minecraft:block.stone.place"), sink.sounds);
    }

    @Test
    void orreryStrikesCatchesAndReturnsWithTheirOwnSounds() {
        assertEquals(List.of("minecraft:block.stone.hit"), draw(new Recorder(false), 0, 10, orrery(1), SwordsPairCues::orrery).sounds);
        assertEquals(List.of("minecraft:entity.arrow.hit"), draw(new Recorder(false), 0, 10, orrery(2), SwordsPairCues::orrery).sounds);
        Recorder back = draw(new Recorder(false), 0, 10, orrery(3), SwordsPairCues::orrery);
        assertEquals(List.of("minecraft:entity.item.pickup"), back.sounds);
        assertNotEquals(0, back.meshes.size());
    }

    @Test
    void loadBearingBurstsChipsWithALowStoneBreak() {
        Recorder sink = new Recorder(false);
        draw(sink, 0, 10, FxArgs.builder().id("block", Id.minecraft("cobblestone")).build(), SwordsPairCues::loadBearing);
        assertNotEquals(0, sink.meshes.size());
        assertEquals(List.of("minecraft:block.stone.break"), sink.sounds);
    }

    @Test
    void bulwarkOutlinesTheWallInChalkOnTwoBeats() {
        Recorder sink = new Recorder(false);
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).integer("width", 5).integer("height", 3)
                .id("block", Id.minecraft("cobblestone")).build();
        for (int age = 0; age < 3; age++) {
            draw(sink, age, 10, args, SwordsPairCues::bulwark);
        }
        assertEquals(SkillMaterial.ARCHITECT_CHALK.packed(), rgb(sink.meshes.get(0).mesh()));
        assertEquals(List.of("minecraft:block.stone.place", "minecraft:block.stone.place"), sink.sounds);
    }

    @Test
    void guardbreakerBreaksTheShieldOrStripsTheArmorWithAStrongHit() {
        Recorder shield = draw(new Recorder(false), 0, 8, FxArgs.builder().vector("direction", SOUTH).flag("shield", true).build(), SwordsPairCues::guardbreaker);
        assertEquals(List.of("minecraft:item.shield.break", "minecraft:entity.player.attack.strong"), shield.sounds);
        assertNotEquals(0, shield.meshes.size());
        Recorder armor = draw(new Recorder(false), 0, 8, FxArgs.builder().vector("direction", SOUTH).build(), SwordsPairCues::guardbreaker);
        assertEquals(List.of("minecraft:item.axe.strip", "minecraft:entity.player.attack.strong"), armor.sounds);
    }

    @Test
    void flyingEdgeThrowRunsASteelThreadToTheTargetAndTheHitNicksIt() {
        FxArgs throwArgs = FxArgs.builder().vector("to", FEET.add(0.0D, 1.0D, 12.0D)).build();
        Recorder thrown = draw(new Recorder(false), 0, 14, throwArgs, SwordsPairCues::flyingEdge);
        assertEquals(List.of("minecraft:item.trident.throw"), thrown.sounds);
        assertEquals(SkillMaterial.SWORDS_STEEL.packed(), rgb(thrown.meshes.get(0).mesh()));
        Recorder hit = draw(new Recorder(false), 0, 14, FxArgs.builder().flag("hit", true).vector("direction", SOUTH).build(), SwordsPairCues::flyingEdge);
        assertEquals(List.of("minecraft:entity.player.attack.sweep"), hit.sounds);
        assertNotEquals(0, hit.meshes.size());
        assertEquals(List.of("minecraft:item.trident.return"), draw(new Recorder(false), 0, 14, FxArgs.builder().flag("back", true).build(), SwordsPairCues::flyingEdge).sounds);
        assertEquals(List.of("minecraft:item.shield.block"), draw(new Recorder(false), 0, 14, FxArgs.builder().flag("blocked", true).build(), SwordsPairCues::flyingEdge).sounds);
    }

    @Test
    void barkbloodSettlesMoreBarkForEachStackWithALowWoodPlace() {
        Recorder one = draw(new Recorder(false), 0, 12, FxArgs.builder().integer("stacks", 1).build(), SwordsPairCues::barkblood);
        Recorder four = draw(new Recorder(false), 0, 12, FxArgs.builder().integer("stacks", 4).build(), SwordsPairCues::barkblood);
        assertEquals(List.of("minecraft:block.wood.place"), one.sounds);
        assertTrue(four.meshes.size() + four.particles.size() > one.meshes.size() + one.particles.size());
    }

    private static FxArgs orrery(int phase) {
        return FxArgs.builder().integer("phase", phase).id("block", Id.minecraft("cobblestone")).number("radius", 2.5D).build();
    }
}
