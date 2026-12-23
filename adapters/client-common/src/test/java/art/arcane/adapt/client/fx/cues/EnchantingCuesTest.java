package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnchantingCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);
    private static final Id SKILL = Id.adapt("enchanting");
    private static final UUID VICTIM = new UUID(1L, 1L);
    private static final UUID OWNER = new UUID(2L, 2L);
    private static final UUID GOLEM = new UUID(3L, 3L);

    private record Sound(Id id, Vec3 at, float volume, float pitch) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<ParticleSpec> particles = new ArrayList<>();
        private final List<Sound> sounds = new ArrayList<>();
        private final Map<UUID, Vec3> entities = new HashMap<>();
        private final Map<Long, CueKit.Fluid> fluids = new HashMap<>();
        private CueKit.Camera camera;
        private boolean firstPerson;
        private int meshes;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec);
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(new Sound(sound, at, volume, pitch));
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
            return Vec3.ZERO;
        }

        @Override
        public Vec3 look(int entityId) {
            return new Vec3(0.0D, 0.0D, 1.0D);
        }

        @Override
        public Vec3 position(UUID entity) {
            return entities.get(entity);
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
        public CueKit.Fluid fluid(int x, int y, int z) {
            return fluids.get(cell(x, y, z));
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes++;
            WorldMeshes.show(key, mesh);
        }

        private static long cell(int x, int y, int z) {
            return ((long) x * 73856093L) ^ ((long) y * 19349663L) ^ ((long) z * 83492791L);
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, boolean attached, FxArgs args) {
        return new CueKit(sink, age, lifetime, attached, ANCHOR, args, 7, SKILL, new Random(3));
    }

    private static List<WorldMeshes.Batch> frame() {
        return WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F);
    }

    private static List<Vec3> vertices(List<WorldMeshes.Batch> batches) {
        List<Vec3> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : batches) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(v[at], v[at + 1], v[at + 2]));
            }
        }
        return points;
    }

    private static double maxAlpha(List<WorldMeshes.Batch> batches) {
        double alpha = 0.0D;
        for (WorldMeshes.Batch batch : batches) {
            for (int color : batch.colors()) {
                alpha = Math.max(alpha, (color >>> 24) / 255.0D);
            }
        }
        return alpha;
    }

    /** A feed curve from the anchor to a book 2 blocks east and 1 up, as the server writes it. */
    private static FxArgs.Builder feed() {
        return FxArgs.builder().number("x0", 0.0D).number("y0", 0.0D).number("z0", 0.0D)
                .number("x1", 0.67D).number("y1", 0.58D).number("z1", 0.0D)
                .number("x2", 1.33D).number("y2", 0.92D).number("z2", 0.0D)
                .number("x3", 2.0D).number("y3", 1.0D).number("z3", 0.0D);
    }

    @Test
    void feedRibbonReachesTheBookWithinTravelAndStaysShort() {
        Vec3 book = ANCHOR.add(2.0D, 1.0D, 0.0D);
        int arrival = EnchantedInk.arrival(1, EnchantingPairCues.FEED_TRAVEL);
        for (int age = 1; age <= arrival + 1; age++) {
            Recorder sink = new Recorder();
            EnchantedInk.feed(kit(sink, age, 10, false, feed().build()), 0, 1, EnchantingPairCues.FEED_TRAVEL, true);
            List<Vec3> points = vertices(frame());
            assertFalse(points.isEmpty(), "ribbon drawn at " + age);
            double nearest = Double.MAX_VALUE;
            double low = Double.MAX_VALUE;
            double high = -Double.MAX_VALUE;
            for (Vec3 point : points) {
                nearest = Math.min(nearest, point.distance(book));
                low = Math.min(low, point.x());
                high = Math.max(high, point.x());
            }
            assertTrue(high - low <= EnchantedInk.FEED_LENGTH + EnchantedInk.FEED_HEAD_WIDTH, "short at " + age);
            if (age >= arrival) {
                assertTrue(nearest < 0.1D, "head at the book by " + age);
            }
            WorldMeshes.clear();
        }
        Recorder gone = new Recorder();
        EnchantedInk.feed(kit(gone, arrival + 2, 10, false, feed().build()), 0, 1, EnchantingPairCues.FEED_TRAVEL, true);
        assertEquals(0, gone.meshes);
    }

    @Test
    void feedArrivalTurnsAPageAtTheBookOnce() {
        Vec3 book = ANCHOR.add(2.0D, 1.0D, 0.0D);
        int pages = 0;
        for (int age = 0; age < 10; age++) {
            Recorder sink = new Recorder();
            EnchantedInk.feed(kit(sink, age, 10, false, feed().build()), 0, 2, EnchantingPairCues.FEED_TRAVEL, true);
            for (Sound sound : sink.sounds) {
                assertEquals(Id.minecraft("item.book.page_turn"), sound.id());
                assertTrue(sound.at().distance(book) < 1.0E-6D);
                assertEquals(0.35F, sound.volume(), 1.0E-6F);
                assertTrue(sound.pitch() >= 1.2F && sound.pitch() <= 1.4F);
                pages++;
            }
        }
        assertEquals(1, pages);
    }

    @Test
    void feedRibbonFadesBesideTheCamera() {
        Recorder sink = new Recorder();
        Vec3 book = ANCHOR.add(2.0D, 1.0D, 0.0D);
        sink.camera = new CueKit.Camera(new UiCamera(book.x(), book.y(), book.z(), 0.0F, 0.0F, 70.0D), 1920, 1080, true);
        int arrival = EnchantedInk.arrival(0, EnchantingPairCues.FEED_TRAVEL);
        EnchantedInk.feed(kit(sink, arrival, 10, false, feed().build()), 0, 0, EnchantingPairCues.FEED_TRAVEL, false);
        assertEquals(0, sink.meshes, "a head at the camera is not drawn");
    }

    @Test
    void awakenCurlStaysCloseToTheHandAndHoldsNoGold() {
        for (int age = 0; age < 12; age++) {
            Recorder sink = new Recorder();
            EnchantedInk.awaken(kit(sink, age, 12, false, FxArgs.EMPTY));
            List<WorldMeshes.Batch> batches = frame();
            for (Vec3 point : vertices(batches)) {
                assertTrue(point.distance(ANCHOR) <= 0.45D, "within reach at " + age);
            }
            for (WorldMeshes.Batch batch : batches) {
                for (int color : batch.colors()) {
                    int rgb = color & 0xFFFFFF;
                    assertTrue(rgb == SkillMaterial.ENCHANTING_INK.packed() || rgb == SkillMaterial.ENCHANTING_EXPERIENCE.packed(),
                            "violet or green, got " + Integer.toHexString(rgb));
                }
            }
            WorldMeshes.clear();
        }
        Recorder late = new Recorder();
        EnchantedInk.awaken(kit(late, 11, 12, false, FxArgs.EMPTY));
        assertTrue(maxAlpha(frame()) < 0.5D, "nearly gone by tick 12");
    }

    @Test
    void shieldRunesTakeTheEnchantmentColourAndFlameOnlyForFireAspect() {
        Recorder plain = new Recorder();
        EnchantingBlockingCues.shieldRunes(kit(plain, 1, EnchantingBlockingCues.RUNES_LIFE, false,
                FxArgs.builder().integer("kind", 2).vector("dir", new Vec3(0.0D, 0.0D, 1.0D)).build()));
        int blood = runeTint(frame(), SkillMaterial.HUNTER_BLOOD.packed());
        int plainMeshes = plain.meshes;
        WorldMeshes.clear();
        Recorder fire = new Recorder();
        EnchantingBlockingCues.shieldRunes(kit(fire, 0, EnchantingBlockingCues.RUNES_LIFE, false,
                FxArgs.builder().integer("kind", 3).flag("flame", true).vector("dir", new Vec3(0.0D, 0.0D, 1.0D)).build()));
        assertTrue(blood > 0, "glyphs in the Sharpness colour");
        assertTrue(fire.meshes > plainMeshes, "Fire Aspect adds the flame face");
        assertFalse(fire.particles.isEmpty());
        assertEquals(Id.minecraft("item.shield.block"), fire.sounds.get(0).id());
        WorldMeshes.clear();
        Recorder gone = new Recorder();
        EnchantingBlockingCues.shieldRunes(kit(gone, EnchantingBlockingCues.RUNES_LIFE - 1, EnchantingBlockingCues.RUNES_LIFE, false,
                FxArgs.EMPTY));
        assertTrue(maxAlpha(frame()) < 0.3D, "faded out by the last tick");
    }

    @Test
    void spellWardShowsOneGlyphPerChargeAndABurstOnRelease() {
        for (int charges = 1; charges <= 3; charges++) {
            Recorder held = new Recorder();
            EnchantingBlockingCues.spellWard(kit(held, 4, EnchantingBlockingCues.WARD_LIFE, false,
                    FxArgs.builder().integer("charges", charges).vector("dir", new Vec3(0.0D, 0.0D, 1.0D)).build()));
            assertEquals(2 + charges, held.meshes, "pane, ring and one glyph per charge");
            WorldMeshes.clear();
        }
        Recorder burst = new Recorder();
        EnchantingBlockingCues.spellWard(kit(burst, 3, EnchantingBlockingCues.WARD_LIFE, false,
                FxArgs.builder().flag("release", true).integer("charges", 3).number("radius", 4.0D).build()));
        assertTrue(burst.meshes >= 2, "two expanding rings");
        WorldMeshes.clear();
        Recorder start = new Recorder();
        EnchantingBlockingCues.spellWard(kit(start, 0, EnchantingBlockingCues.WARD_LIFE, false,
                FxArgs.builder().flag("release", true).number("radius", 4.0D).build()));
        assertEquals(Id.minecraft("entity.evoker.cast_spell"), start.sounds.get(0).id());
        assertEquals(0.6F, start.sounds.get(0).pitch(), 1.0E-6F);
    }

    @Test
    void sigilCircleLiesFlatOnTheGroundAndFadesInOverThreeTicksAndOutOverSix() {
        Recorder first = new Recorder();
        EnchantingBlockingCues.sigilCircle(kit(first, 0, EnchantingBlockingCues.CIRCLE_LIFE, false,
                FxArgs.builder().number("cut", 0.3D).vector("dir", new Vec3(1.0D, 0.0D, 0.0D)).build()));
        double opening = maxAlpha(frame());
        WorldMeshes.clear();
        Recorder middle = new Recorder();
        EnchantingBlockingCues.sigilCircle(kit(middle, 5, EnchantingBlockingCues.CIRCLE_LIFE, false, FxArgs.EMPTY));
        double full = maxAlpha(frame());
        assertTrue(opening < full, "still opening on the first tick");
        for (Vec3 point : vertices(frame())) {
            assertTrue(point.y() < ANCHOR.y() + 0.5D, "no part rises above the ground ring");
        }
        WorldMeshes.clear();
        Recorder last = new Recorder();
        EnchantingBlockingCues.sigilCircle(kit(last, EnchantingBlockingCues.CIRCLE_LIFE - 1, EnchantingBlockingCues.CIRCLE_LIFE, false,
                FxArgs.EMPTY));
        assertTrue(maxAlpha(frame()) < full, "closing on the last tick");
        assertEquals(Id.minecraft("block.amethyst_block.hit"), soundsAtZero().get(0).id());
    }

    @Test
    void sigilCircleShowsToItsOwnerWhoLooksDown() {
        Recorder sink = new Recorder();
        Vec3 eye = ANCHOR.add(0.0D, 1.62D, 0.0D);
        sink.camera = new CueKit.Camera(new UiCamera(eye.x(), eye.y(), eye.z(), 0.0F, 60.0F, 70.0D), 1920, 1080, true);
        EnchantingBlockingCues.sigilCircle(kit(sink, 5, EnchantingBlockingCues.CIRCLE_LIFE, false, FxArgs.EMPTY));
        assertEquals(2, sink.meshes);
    }

    private static List<Sound> soundsAtZero() {
        Recorder sink = new Recorder();
        EnchantingBlockingCues.sigilCircle(kit(sink, 0, EnchantingBlockingCues.CIRCLE_LIFE, false, FxArgs.EMPTY));
        WorldMeshes.clear();
        return sink.sounds;
    }

    private static int runeTint(List<WorldMeshes.Batch> batches, int rgb) {
        int found = 0;
        for (WorldMeshes.Batch batch : batches) {
            for (int color : batch.colors()) {
                found += (color & 0xFFFFFF) == rgb ? 1 : 0;
            }
        }
        return found;
    }

    @Test
    void siphonNotchesCountTheStacksUpToFiveAndNeedTheVictim() {
        for (int stacks : new int[]{1, 3, 7}) {
            Recorder sink = new Recorder();
            sink.entities.put(VICTIM, ANCHOR.add(2.0D, 0.0D, 0.0D));
            EnchantingCombatCues.notch(kit(sink, 0, EnchantingCombatCues.NOTCH_LIFE, true, FxArgs.builder().entity("victim", VICTIM)
                    .integer("stacks", stacks).vector("hit", new Vec3(-0.3D, 1.0D, 0.0D)).build()));
            assertEquals(Math.min(stacks, EnchantingCombatCues.MAX_NOTCHES) + 1, sink.meshes, "nicks plus the violet line");
            assertEquals(1.0F + 0.06F * stacks, sink.sounds.get(0).pitch(), 1.0E-5F);
            WorldMeshes.clear();
        }
        Recorder unseen = new Recorder();
        EnchantingCombatCues.notch(kit(unseen, 0, EnchantingCombatCues.NOTCH_LIFE, true,
                FxArgs.builder().entity("victim", VICTIM).integer("stacks", 2).build()));
        assertEquals(0, unseen.meshes);
        assertTrue(unseen.sounds.isEmpty());
    }

    @Test
    void thornsStabSeventhsOfABlockIntoTheAttacker() {
        Vec3 dir = new Vec3(1.0D, 0.0D, 0.0D);
        Recorder sink = new Recorder();
        EnchantingCombatCues.thornBinding(kit(sink, 2, EnchantingCombatCues.THORN_LIFE, false,
                FxArgs.builder().integer("thorns", 1).vector("dir", dir).build()));
        double deepest = -Double.MAX_VALUE;
        double shallowest = Double.MAX_VALUE;
        for (Vec3 point : vertices(frame())) {
            double along = point.subtract(ANCHOR).dot(dir);
            deepest = Math.max(deepest, along);
            shallowest = Math.min(shallowest, along);
        }
        assertEquals(0.07D, deepest, 0.01D, "embedded tip");
        assertEquals(-0.18D, shallowest, 0.01D, "outside length");
        WorldMeshes.clear();
        Recorder many = new Recorder();
        EnchantingCombatCues.thornBinding(kit(many, 2, EnchantingCombatCues.THORN_LIFE, false,
                FxArgs.builder().integer("thorns", 9).vector("dir", dir).build()));
        assertEquals(EnchantingCombatCues.MAX_THORNS * 2 + 3, many.meshes, "five thorns, five bands, three drops");
    }

    @Test
    void knuckleWrapShowsOnlyOnABareHandAndNotToTheWearersOwnEyes() {
        FxArgs bare = FxArgs.builder().flag("bare", true).integer("ticks", 100).build();
        Recorder seen = new Recorder();
        EnchantingCombatCues.knuckleWrap(kit(seen, 10, 100, true, bare));
        assertEquals(2, seen.meshes);
        for (Vec3 point : vertices(frame())) {
            assertEquals(ANCHOR.y() + EnchantingCombatCues.WRIST_HEIGHT, point.y(), 0.05D);
            assertTrue(Math.abs(Math.hypot(point.x() - ANCHOR.x(), point.z() - ANCHOR.z()) - EnchantingCombatCues.WRIST_SIDE) < 0.08D);
        }
        Recorder gloved = new Recorder();
        EnchantingCombatCues.knuckleWrap(kit(gloved, 10, 100, true, FxArgs.builder().integer("ticks", 100).build()));
        assertEquals(0, gloved.meshes);
        Recorder own = new Recorder();
        own.firstPerson = true;
        EnchantingCombatCues.knuckleWrap(kit(own, 10, 100, true, bare));
        assertEquals(0, own.meshes);
    }

    @Test
    void sinkingBondFadesOutOverSixTicks() {
        Recorder sink = new Recorder();
        int x = (int) Math.floor(ANCHOR.x());
        int z = (int) Math.floor(ANCHOR.z());
        for (int y = 63; y <= 66; y++) {
            sink.fluids.put(Recorder.cell(x, y, z), new CueKit.Fluid(Id.minecraft("lava"), 1.0D));
        }
        int drawn = 0;
        for (int age = 0; age < 12; age++) {
            int before = sink.meshes;
            EnchantingCombatCues.fireproofBond(new CueKit(sink, age, 1, true, ANCHOR, FxArgs.EMPTY, 991, SKILL, new Random(1)));
            if (sink.meshes > before) {
                drawn = age + 1;
            }
        }
        assertTrue(drawn > 0 && drawn <= EnchantingCombatCues.BOND_SINK_TICKS, "drawn for " + drawn + " ticks");
        Recorder floats = new Recorder();
        floats.fluids.putAll(sink.fluids);
        EnchantingCombatCues.fireproofBond(new CueKit(floats, 20, 1, true, ANCHOR, FxArgs.builder().flag("floats", true).build(), 992,
                SKILL, new Random(1)));
        assertEquals(2, floats.meshes);
        assertTrue(floats.particles.size() >= 1, "an ember in lava");
    }

    @Test
    void runeLinkThreadReachesAnOwnerInRangeOnly() {
        FxArgs.Builder args = FxArgs.builder().entity("golem", GOLEM).entity("owner", OWNER).number("gyaw", 0.0D).number("gh", 2.7D)
                .number("gw", 1.4D);
        Recorder near = new Recorder();
        near.entities.put(GOLEM, ANCHOR.add(2.0D, 0.0D, 0.0D));
        near.entities.put(OWNER, ANCHOR.add(6.0D, 0.0D, 0.0D));
        EnchantingPairCuesE.runeLink(kit(near, 3, EnchantingPairCuesE.LINK_LIFE, false, args.build()));
        Recorder far = new Recorder();
        far.entities.put(GOLEM, ANCHOR.add(2.0D, 0.0D, 0.0D));
        far.entities.put(OWNER, ANCHOR.add(40.0D, 0.0D, 0.0D));
        EnchantingPairCuesE.runeLink(kit(far, 3, EnchantingPairCuesE.LINK_LIFE, false, args.build()));
        assertTrue(near.meshes > far.meshes + 6, "thread drawn near, skipped far");
    }

    @Test
    void toolingDrawsGlyphsOnTheChestAndAGlintOnABreak() {
        Recorder chest = new Recorder();
        chest.entities.put(GOLEM, ANCHOR.add(2.0D, 0.0D, 0.0D));
        FxArgs.Builder inscribe = FxArgs.builder().entity("golem", GOLEM).number("gyaw", 0.0D).number("gh", 2.7D).number("gw", 1.4D)
                .integer("stage", EnchantingPairCuesE.STAGE_INSCRIBE).integer("count", 2);
        EnchantingPairCuesE.tooling(kit(chest, 3, EnchantingPairCuesE.TOOLING_LIFE, false, inscribe.build()));
        assertTrue(chest.meshes >= 3, "a rim and a glyph each");
        Recorder pop = new Recorder();
        EnchantingPairCuesE.tooling(kit(pop, 1, EnchantingPairCuesE.TOOLING_LIFE, false,
                FxArgs.builder().integer("stage", EnchantingPairCuesE.STAGE_FORTUNE).build()));
        assertTrue(pop.meshes >= 1, "the glint draws");
    }

    @Test
    void catchTravelGrowsWithTheLineUpToSixTicks() {
        assertEquals(3, EnchantingPairCues.catchTravel(1.0D));
        assertEquals(5, EnchantingPairCues.catchTravel(7.0D));
        assertEquals(6, EnchantingPairCues.catchTravel(30.0D));
    }

    @Test
    void ruinRuneHoldsUntilThirtyAndIsGoneByForty() {
        Recorder held = new Recorder();
        EnchantingPairCues.ruin(kit(held, 29, EnchantingPairCues.RUIN_LIFE, false, FxArgs.EMPTY));
        assertEquals(1.0D, maxAlpha(frame()), 0.01D);
        WorldMeshes.clear();
        Recorder late = new Recorder();
        EnchantingPairCues.ruin(kit(late, 39, EnchantingPairCues.RUIN_LIFE, false, FxArgs.EMPTY));
        assertTrue(maxAlpha(frame()) < 0.2D);
        assertTrue(late.sounds.isEmpty() && held.sounds.isEmpty());
    }

    @Test
    void ascendantDraughtRaisesOneGlyphPerRaisedPieceAndFades() {
        FxArgs args = FxArgs.builder().integer("slots", 0b000101).build();
        Recorder middle = new Recorder();
        EnchantingBrewingCues.ascendantDraught(kit(middle, 6, EnchantingBrewingCues.DRAUGHT_LIFE, true, args));
        assertEquals(3, middle.meshes, "a glyph for the main hand and the head, and the vapour ring");
        double full = maxAlpha(frame());
        assertTrue(runeTint(frame(), SkillMaterial.ENCHANTING_INK.packed()) > 0);
        WorldMeshes.clear();
        Recorder first = new Recorder();
        EnchantingBrewingCues.ascendantDraught(kit(first, 0, EnchantingBrewingCues.DRAUGHT_LIFE, true, args));
        assertTrue(maxAlpha(frame()) < full, "still opening on the first tick");
        WorldMeshes.clear();
        Recorder sound = new Recorder();
        EnchantingBrewingCues.ascendantDraught(kit(sound, 1, EnchantingBrewingCues.DRAUGHT_LIFE, true, args));
        assertEquals(Id.minecraft("block.enchantment_table.use"), sound.sounds.get(0).id());
        WorldMeshes.clear();
        Recorder brewed = new Recorder();
        EnchantingBrewingCues.ascendantDraught(kit(brewed, 4, EnchantingBrewingCues.DRAUGHT_LIFE, false,
                FxArgs.builder().flag("brewed", true).integer("bottles", 3).build()));
        assertEquals(3, brewed.meshes, "a glyph over each bottle");
    }

    @Test
    void coatedSteelHitFlingsDropsInThePotionColour() {
        int poison = 0x87A363;
        Recorder sink = new Recorder();
        EnchantingBrewingCues.coatedSteel(kit(sink, 0, EnchantingBrewingCues.COAT_LIFE, false,
                FxArgs.builder().integer("kind", 1).color("color", art.arcane.adapt.platform.value.Rgb.of(poison)).build()));
        assertTrue(runeTint(frame(), poison) > 0, "drops take the potion colour");
        assertEquals(Id.minecraft("entity.splash_potion.break"), sink.sounds.get(0).id());
        WorldMeshes.clear();
        Recorder coat = new Recorder();
        EnchantingBrewingCues.coatedSteel(kit(coat, 0, EnchantingBrewingCues.COAT_LIFE, false,
                FxArgs.builder().integer("kind", 0).color("color", art.arcane.adapt.platform.value.Rgb.of(poison)).build()));
        assertTrue(coat.meshes > 0, "the bottle tips over the steel");
        assertEquals(Id.minecraft("item.bottle.empty"), coat.sounds.get(0).id());
    }

    @Test
    void runedSplashLaysRunesOnTheGroundAndSparksEachHit() {
        Recorder sink = new Recorder();
        EnchantingBrewingCues.runedSplash(kit(sink, 3, EnchantingBrewingCues.SPLASH_LIFE, false, FxArgs.builder()
                .integer("hits", 2).vector("hit0", new Vec3(1.0D, 0.6D, 0.0D)).vector("hit1", new Vec3(-1.0D, 0.6D, 0.0D))
                .color("rune", SkillMaterial.ENCHANTING_INK).build()));
        assertEquals(4, sink.meshes, "the rune ring, the spreading brew and two sparks");
        assertTrue(runeTint(frame(), SkillMaterial.ENCHANTING_INK.packed()) > 0);
        WorldMeshes.clear();
        Recorder start = new Recorder();
        EnchantingBrewingCues.runedSplash(kit(start, 0, EnchantingBrewingCues.SPLASH_LIFE, false, FxArgs.EMPTY));
        for (Vec3 point : vertices(frame())) {
            assertTrue(point.y() < ANCHOR.y() + 0.5D, "the runes lie on the ground");
        }
        assertEquals(Id.minecraft("block.enchantment_table.use"), start.sounds.get(0).id());
    }

    @Test
    void runicNovaRingsTheFloorAndMarksEachStruckCreature() {
        FxArgs args = FxArgs.builder().integer("hits", 2).vector("hit0", new Vec3(1.0D, 1.0D, 0.0D))
                .vector("hit1", new Vec3(-1.0D, 1.0D, 0.0D)).flag("burning", true).color("rune", SkillMaterial.ENCHANTING_INK).build();
        Recorder sink = new Recorder();
        EnchantingCombatCues.runicNova(kit(sink, 3, EnchantingCombatCues.NOVA_LIFE, false, args));

        assertEquals(4, sink.meshes, "the blood line, the glyph circle and two marks");
        assertTrue(sink.particles.isEmpty());
        assertTrue(runeTint(frame(), SkillMaterial.ENCHANTING_INK.packed()) > 0);

        Recorder start = new Recorder();
        EnchantingCombatCues.runicNova(kit(start, 0, EnchantingCombatCues.NOVA_LIFE, false, args));
        assertEquals(6, start.particles.size());
        assertEquals(1, start.sounds.size());
        assertEquals(Id.minecraft("block.enchantment_table.use"), start.sounds.get(0).id());
    }
}
