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
import static org.junit.jupiter.api.Assertions.assertTrue;

class HunterCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);

    private record Drawn(int tick, ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private record Surface(int tick, Id texture, List<Vec3> points, int alpha, int rgb) {
    }

    private record Played(int tick, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();
        private final List<Surface> surfaces = new ArrayList<>();
        private final List<Played> played = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private int tick;
        private Vec3 motion;
        private Vec3 look;
        private boolean ownEyes;
        private boolean self;
        private CueKit.Camera camera;

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            surfaces.addAll(surfaces(tick, mesh));
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            played.add(new Played(tick, ticks, frames));
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(new Drawn(tick, spec, new Vec3(x, y, z), new Vec3(vx, vy, vz)));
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
            return motion;
        }

        @Override
        public Vec3 look(int entityId) {
            return look;
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return ownEyes;
        }

        @Override
        public boolean self(int entityId) {
            return self;
        }

        private List<Surface> at(int age) {
            return surfaces.stream().filter((Surface one) -> one.tick() == age).toList();
        }

        private List<Drawn> of(Id type) {
            return drawn.stream().filter((Drawn one) -> one.spec().type().equals(type)).toList();
        }
    }

    @AfterEach
    void clearMeshes() {
        WorldMeshes.clear();
    }

    /** The world points and colour of one mesh as the draw places them. */
    private static List<Surface> surfaces(int tick, WorldMeshes.Mesh mesh) {
        WorldMeshes.clear();
        WorldMeshes.show("probe", mesh);
        List<Surface> found = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] vertices = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            List<Vec3> points = new ArrayList<>();
            for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(vertices[at], vertices[at + 1], vertices[at + 2]));
            }
            int alpha = 0;
            int rgb = 0;
            for (int color : batch.colors()) {
                alpha = Math.max(alpha, color >>> 24);
                rgb = color & 0xFFFFFF;
            }
            found.add(new Surface(tick, batch.texture(), points, alpha, rgb));
        }
        WorldMeshes.clear();
        return found;
    }

    private static Recorder run(Recorder sink, CueSet.Drawing drawing, int lifetime, boolean attached, FxArgs args) {
        return run(sink, drawing, lifetime, attached, args, (Integer age) -> ANCHOR);
    }

    private static Recorder run(Recorder sink, CueSet.Drawing drawing, int lifetime, boolean attached, FxArgs args,
                                java.util.function.Function<Integer, Vec3> anchor) {
        for (int age = 0; age < lifetime; age++) {
            sink.tick = age;
            drawing.draw(new CueKit(sink, age, lifetime, attached, anchor.apply(age), args, 7, Id.adapt("hunter"), new Random(3)));
        }
        return sink;
    }

    private static Vec3 centre(List<Vec3> points) {
        Vec3 sum = Vec3.ZERO;
        for (Vec3 point : points) {
            sum = sum.add(point);
        }
        return sum.multiply(1.0D / points.size());
    }

    private static void eachPoint(Recorder sink, Consumer<Vec3> check) {
        for (Surface surface : sink.surfaces) {
            surface.points().forEach(check);
        }
    }

    private static Recorder burn(boolean ownEyes) {
        Recorder sink = new Recorder();
        sink.ownEyes = ownEyes;
        return run(sink, HunterCues::fireBlooded, 12, false, FxArgs.EMPTY);
    }

    @Test
    void theBurningPlayerSeesNoFlameRing() {
        Recorder own = burn(true);
        Recorder onlooker = burn(false);
        assertFalse(own.drawn.isEmpty());
        for (Drawn drawn : own.drawn) {
            assertEquals(Id.adapt("ember"), drawn.spec().type());
            assertTrue(drawn.at().y() <= ANCHOR.y() + 0.6D);
            assertEquals(ANCHOR.y() + HunterCues.FIRE_OWN_EMBER_TOP, drawn.at().add(drawn.velocity().multiply(7.0D - drawn.tick())).y(), 1.0E-6D);
        }
        for (int age = 0; age <= 10; age++) {
            assertTrue(own.at(age).size() < onlooker.at(age).size(), "tick " + age);
        }
        assertTrue(own.surfaces.stream().noneMatch((Surface s) -> s.texture().equals(ElementLooks.FLAME_TEXTURE)));
    }

    @Test
    void onlookersSeeTheRingCloseOnTheBody() {
        double last = Double.MAX_VALUE;
        for (int age = 0; age < 10; age++) {
            double radius = HunterCues.fireRingRadius(age);
            assertTrue(radius <= last, "tick " + age);
            last = radius;
        }
        assertTrue(last < 0.8D);
    }

    @Test
    void theRingIsDrawnAsASurfaceEveryTickItBurns() {
        Recorder seen = burn(false);
        for (int age = 0; age < 11; age++) {
            assertFalse(seen.at(age).isEmpty(), "tick " + age);
        }
        Recorder own = burn(true);
        for (int age = 0; age <= 5; age++) {
            assertFalse(own.at(age).isEmpty(), "tick " + age);
        }
    }

    @Test
    void fireBloodedHissesOnceWithNoHeartbeatAndLaysItsVeinsOnTheScorch() {
        Recorder seen = burn(false);
        assertEquals(List.of(Id.minecraft("block.fire.extinguish")), seen.sounds);
        List<Surface> veins = seen.at(1).stream().filter((Surface s) -> s.texture().equals(MeshArt.BAND)).toList();
        assertEquals(HunterCues.FIRE_VEINS * 2, veins.size());
        for (Surface vein : veins) {
            for (Vec3 point : vein.points()) {
                assertEquals(ANCHOR.y() + 0.03D, point.y(), 1.0E-4D);
            }
        }
    }

    @Test
    void aBigGameHitOpensItsNickOnTheNearFaceOfTheBody() {
        FxArgs args = FxArgs.builder().number("mid", 1.0D).number("half_width", 0.6D).vector("direction", SOUTH).build();
        Recorder sink = run(new Recorder(), HunterBodyCues::bigGame, 6, false, args);
        Surface nick = sink.at(0).getFirst();
        Vec3 middle = centre(nick.points());
        assertEquals(ANCHOR.z() - 0.62D, middle.z(), 0.03D);
        assertEquals(ANCHOR.y() + 1.0D, middle.y(), 0.05D);
        assertEquals(SkillMaterial.HUNTER_BLOOD.packed(), nick.rgb());
        assertEquals(List.of(Id.minecraft("entity.player.attack.crit")), sink.sounds);
        assertEquals(2, sink.of(Id.adapt("blood_drop")).size());
    }

    @Test
    void bigGameFallsInADustRingWithBoneChipsThatStayOnTheGround() {
        Recorder sink = run(new Recorder(), HunterBodyCues::bigGameFall, 14, false, FxArgs.EMPTY);
        assertTrue(sink.drawn.isEmpty());
        for (int age = 0; age < 12; age++) {
            assertFalse(sink.at(age).isEmpty(), "tick " + age);
        }
        assertTrue(sink.surfaces.stream().anyMatch((Surface s) -> s.texture().equals(GearMeshes.SPLAT)));
        Id bone = TradeArt.blockTexture(HunterBodyCues.BONE_BLOCK);
        assertTrue(sink.surfaces.stream().filter((Surface s) -> s.texture().equals(bone)).count() >= 4);
        sink.surfaces.stream().filter((Surface s) -> s.texture().equals(bone)).forEach((Surface s) -> s.points().forEach((Vec3 point) -> {
            assertTrue(point.y() >= ANCHOR.y() - 0.12D, "below the ground: " + point);
            assertTrue(point.y() < ANCHOR.y() + 0.4D, "too high: " + point);
        }));
        assertEquals(List.of(Id.minecraft("entity.ravager.step"), Id.minecraft("block.bone_block.break")), sink.sounds);
    }

    @Test
    void regenDrawsThreeDropsIntoTheChestWithAWetDraw() {
        Recorder sink = new Recorder();
        sink.look = SOUTH;
        run(sink, HunterBodyCues::regen, 10, false, FxArgs.EMPTY);
        for (int age = 1; age <= 6; age++) {
            assertEquals(3, sink.at(age).size(), "tick " + age);
        }
        assertFalse(sink.at(8).isEmpty());
        assertEquals(List.of(Id.minecraft("block.honey_block.slide")), sink.sounds);
    }

    @Test
    void throughTheirOwnEyesRegenDropsStayLowAndSkipTheChestBead() {
        Recorder sink = new Recorder();
        sink.look = SOUTH;
        sink.ownEyes = true;
        run(sink, HunterBodyCues::regen, 10, false, FxArgs.EMPTY);
        eachPoint(sink, (Vec3 point) -> assertTrue(point.y() <= ANCHOR.y() + HunterBodyCues.REGEN_OWN_TOP + 0.03D, "" + point));
        for (int age = HunterBodyCues.REGEN_TRAVEL; age < 10; age++) {
            assertTrue(sink.at(age).isEmpty(), "tick " + age);
        }
    }

    @Test
    void thePredictedPushOffIsOnlyItsSound() {
        Recorder sink = run(new Recorder(), HunterBodyCues::speedBurst, 2, false, FxArgs.EMPTY);
        assertTrue(sink.surfaces.isEmpty());
        assertEquals(List.of(Id.minecraft("entity.goat.long_jump"), Id.minecraft("block.rooted_dirt.step")), sink.sounds);
    }

    private static FxArgs runArgs() {
        return FxArgs.builder().vector("ground", ANCHOR).id("block", Id.minecraft("grass_block")).vector("direction", SOUTH)
                .integer("ticks", 30).build();
    }

    @Test
    void theSpeedBurstLeavesChipsAndAScuffWhereThePushOffWas() {
        Recorder still = run(new Recorder(), HunterBodyCues::speedBurstRun, 20, true, runArgs());
        Recorder running = run(new Recorder(), HunterBodyCues::speedBurstRun, 20, true, runArgs(),
                (Integer age) -> ANCHOR.add(0.0D, 0.0D, age * 0.4D));
        assertFalse(still.at(3).isEmpty());
        for (int age = 0; age < 20; age++) {
            List<Surface> a = still.at(age);
            List<Surface> b = running.at(age);
            assertEquals(a.size(), b.size(), "tick " + age);
            for (int index = 0; index < a.size(); index++) {
                assertEquals(a.get(index).points(), b.get(index).points(), "tick " + age);
            }
        }
        double heel = ANCHOR.y() + 0.02D;
        eachPoint(still, (Vec3 point) -> assertTrue(point.y() >= heel - 0.12D && point.y() < heel + 0.4D, "" + point));
        assertEquals(2, still.sounds.size());
    }

    @Test
    void theSpeedBurstDrawsNothingWithoutGroundAndStaysQuietForTheRunner() {
        Recorder air = run(new Recorder(), HunterBodyCues::speedBurstRun, 20, true,
                FxArgs.builder().id("block", Id.minecraft("grass_block")).integer("ticks", 30).build());
        assertTrue(air.surfaces.isEmpty());
        Recorder runner = new Recorder();
        runner.self = true;
        run(runner, HunterBodyCues::speedBurstRun, 20, true, runArgs());
        assertTrue(runner.sounds.isEmpty());
    }

    @Test
    void sharedInstinctLightsTheGolemsFaceByItsBodyAndTurnsWithItsLook() {
        Recorder sink = new Recorder();
        sink.look = new Vec3(1.0D, 0.0D, 0.0D);
        sink.motion = SOUTH;
        run(sink, HunterBodyCues::sharedInstinct, 40, true, FxArgs.builder().integer("ticks", 40).text("body", "iron").build());
        List<Surface> first = sink.at(2);
        Vec3 eye = centre(first.getFirst().points());
        assertTrue(eye.x() > ANCHOR.x() + 0.2D, "eyes on the look side: " + eye);
        assertEquals(ANCHOR.y() + 0.88D * 2.7D, eye.y(), 0.05D);
        Recorder frost = run(new Recorder(), HunterBodyCues::sharedInstinct, 40, true, FxArgs.builder().integer("ticks", 40).text("body", "frost").build());
        assertEquals(ANCHOR.y() + 0.84D * 1.9D, centre(frost.at(2).getFirst().points()).y(), 0.05D);
        assertTrue(sink.at(38).getFirst().alpha() < sink.at(20).getFirst().alpha());
        assertEquals(List.of(Id.minecraft("block.copper.place")), sink.sounds);
        assertTrue(sink.surfaces.stream().anyMatch((Surface s) -> s.rgb() == SkillMaterial.HUNTER_BLOOD.packed() && s.tick() <= 6));
        assertTrue(sink.surfaces.stream().noneMatch((Surface s) -> s.rgb() == SkillMaterial.HUNTER_BLOOD.packed() && s.tick() > 6));
    }

    @Test
    void aQuietGolemSharesTheLightWithoutTheClick() {
        Recorder sink = run(new Recorder(), HunterBodyCues::sharedInstinct, 10, true,
                FxArgs.builder().integer("ticks", 10).text("body", "copper").flag("quiet", true).build());
        assertTrue(sink.sounds.isEmpty());
        assertFalse(sink.surfaces.isEmpty());
    }

    @Test
    void theEdgedArrowTrailsBehindItAndStopsWhenItLands() {
        Recorder flying = new Recorder();
        flying.motion = new Vec3(0.0D, 0.0D, 2.0D);
        run(flying, HunterBodyCues::spookedShot, 8, true, FxArgs.EMPTY);
        assertTrue(flying.at(0).isEmpty());
        assertEquals(2, flying.at(3).size());
        eachPoint(flying, (Vec3 point) -> assertTrue(point.z() <= ANCHOR.z() + 1.0E-4D, "" + point));
        assertEquals(List.of(Id.minecraft("entity.arrow.shoot")), flying.sounds);
        Recorder stuck = new Recorder();
        stuck.motion = new Vec3(0.0D, 0.0D, 0.1D);
        run(stuck, HunterBodyCues::spookedShot, 8, true, FxArgs.EMPTY);
        assertTrue(stuck.surfaces.isEmpty());
    }

    @Test
    void thePinShaftStandsOnTheShootersSideAndStaysInTheGround() {
        FxArgs args = FxArgs.builder().vector("ground", ANCHOR).vector("direction", SOUTH).integer("ticks", 20).build();
        Recorder still = run(new Recorder(), HunterBodyCues::spookedPin, 20, true, args);
        Recorder moved = run(new Recorder(), HunterBodyCues::spookedPin, 20, true, args, (Integer age) -> ANCHOR.add(0.3D, 0.0D, 0.0D));
        Surface shaft = still.at(5).getFirst();
        Vec3 base = HunterBodyCues.shaftBase(ANCHOR, SOUTH);
        assertTrue(shaft.points().stream().allMatch((Vec3 p) -> p.z() < ANCHOR.z() && p.distance(base) < 0.6D));
        assertEquals(shaft.points(), moved.at(5).getFirst().points());
        assertEquals(List.of(Id.minecraft("entity.arrow.hit"), Id.minecraft("block.tripwire.attach")), still.sounds);
    }

    @Test
    void aDesperateBleedNicksTheNearFaceAndDripsOnceForEachDrip() {
        Vec3 ground = ANCHOR.add(0.0D, 0.0D, 0.0D);
        FxArgs args = FxArgs.builder().color("tint", SkillMaterial.HUNTER_BLOOD).integer("drips", 4).number("mid", 1.0D)
                .vector("direction", SOUTH).number("half_width", 0.4D).vector("ground", ground).build();
        Recorder sink = run(new Recorder(), HunterBodyCues::desperateBleed, 18, false, args,
                (Integer age) -> ANCHOR.add(0.0D, 0.0D, age * 0.1D));
        Vec3 nick = centre(sink.at(0).get(1).points());
        assertEquals(ANCHOR.z() - 0.42D, nick.z(), 0.03D);
        assertEquals(4, sink.played.size());
        for (Played drop : sink.played) {
            List<Surface> first = surfaces(drop.tick(), drop.frames().apply(0));
            Vec3 start = first.getFirst().points().getFirst();
            assertEquals(ANCHOR.z() + drop.tick() * 0.1D - 0.42D, start.z(), 0.05D, "drop left the wound where it was");
            List<Surface> late = surfaces(drop.tick(), drop.frames().apply(drop.ticks() - 2));
            late.forEach((Surface s) -> s.points().forEach((Vec3 p) -> assertEquals(start.z(), p.z(), 0.1D)));
        }
        assertTrue(sink.sounds.stream().noneMatch((Id sound) -> sound.path().contains("drip_lava")));
        assertEquals(2, sink.sounds.size());
    }

    @Test
    void theSnareRiftPullsTheCordTautAndOpensAFoldBehindTheHunter() {
        Vec3 mob = ANCHOR.add(0.0D, 0.0D, 1.5D);
        FxArgs args = FxArgs.builder().vector("mob", mob).build();
        Recorder sink = run(new Recorder(), HunterBodyCues::snareRift, 12, false, args);
        List<Surface> cord = sink.at(3).stream().filter((Surface s) -> s.texture().equals(GearMeshes.ROPE)).toList();
        assertFalse(cord.isEmpty());
        cord.forEach((Surface s) -> s.points().forEach((Vec3 p) -> assertTrue(p.z() >= ANCHOR.z() - 0.1D && p.z() <= mob.z() + 0.1D)));
        assertFalse(sink.played.isEmpty());
        for (Played fold : sink.played) {
            surfaces(0, fold.frames().apply(0)).forEach((Surface s) ->
                    assertTrue(centre(s.points()).z() < ANCHOR.z(), "the fold stands behind the arrival, away from the mob"));
        }
        assertEquals(List.of(Id.minecraft("entity.enderman.teleport"), Id.minecraft("block.tripwire.click_on")), sink.sounds);
    }

    @Test
    void aLuckyCatchGlintsBoneWhiteOverTheItem() {
        Recorder sink = run(new Recorder(), HunterHitCues::luckFind, HunterHitCues.LUCK_FIND_TICKS, false, FxArgs.EMPTY);
        assertFalse(sink.surfaces.isEmpty());
        for (Surface surface : sink.surfaces) {
            assertEquals(SkillMaterial.HUNTER_BONE.packed() & 0xFFFFFF, surface.rgb());
            assertTrue(centre(surface.points()).y() > ANCHOR.y(), "the glint sits on the item, not under it");
        }
        assertEquals(List.of(Id.minecraft("entity.fox.sniff")), sink.sounds);
    }

    @Test
    void stalkersPounceRakesTheFaceTheHunterStruck() {
        Vec3 contact = ANCHOR.add(0.0D, 1.0D, 0.3D);
        FxArgs args = FxArgs.builder().vector("contact", contact).vector("direction", SOUTH).build();
        Recorder sink = run(new Recorder(), HunterHitCues::stalkerPounce, HunterHitCues.POUNCE_TICKS, false, args);
        assertTrue(sink.at(1).size() >= 3, "three rakes");
        for (Surface surface : sink.surfaces) {
            assertEquals(SkillMaterial.HUNTER_BLOOD.packed() & 0xFFFFFF, surface.rgb());
            assertTrue(centre(surface.points()).z() > contact.z(), "the rakes lie on the side facing the hunter");
            assertTrue(Math.abs(centre(surface.points()).y() - contact.y()) < 0.3D);
        }
        assertTrue(sink.at(HunterHitCues.POUNCE_TICKS - 1).stream().allMatch((Surface s) -> s.alpha() < 0x80));
        assertEquals(List.of(Id.minecraft("entity.fox.bite")), sink.sounds);
    }

    private static Recorder corneredQuarry(boolean ownEyes) {
        Recorder sink = new Recorder();
        sink.ownEyes = ownEyes;
        return run(sink, HunterPairCuesD::corneredQuarry, 1, false, FxArgs.builder().vector("direction", SOUTH).build());
    }

    @Test
    void theDefenderSeesTheSparksOfAStoppedBlowBeyondTheNearCameraLimit() {
        Vec3 eye = ANCHOR.add(0.25D, 0.47D, -0.45D);
        Recorder own = corneredQuarry(true);
        assertEquals(5, own.of(Id.adapt("steel_spark")).size());
        for (Drawn spark : own.drawn) {
            assertTrue(spark.at().subtract(eye).length() > CueKit.NEAR_CAMERA, "" + spark.at());
        }
        for (Drawn spark : corneredQuarry(false).drawn) {
            assertTrue(spark.at().subtract(ANCHOR).length() < 0.6D, "onlookers see the sparks on the shield: " + spark.at());
        }
    }

    private static Recorder bracedFury(boolean ownEyes) {
        Recorder sink = new Recorder();
        sink.ownEyes = ownEyes;
        sink.camera = new CueKit.Camera(new UiCamera(ANCHOR.x(), ANCHOR.y() + 0.5D, ANCHOR.z() - 0.5D, 0.0F, 0.0F, 70.0D), 1920, 1080, ownEyes);
        return run(sink, HunterPairCuesD::bracedFury, HunterPairCuesD.RING_TICKS, false,
                FxArgs.builder().vector("direction", SOUTH).flag("frenzied", true).build());
    }

    private static void ringRound(Recorder sink, Vec3 centre, double radius, double width) {
        assertFalse(sink.at(3).isEmpty());
        eachPoint(sink, (Vec3 point) -> assertEquals(radius, point.distance(centre), width * 0.5D + 0.005D, "" + point));
    }

    @Test
    void theBlockerSeesTheBracedFuryRingSmallBesideTheRaisedShield() {
        Recorder own = bracedFury(true);
        Vec3 rim = BlockingCues.innerRim(new CueKit(own, 0, HunterPairCuesD.RING_TICKS, false, ANCHOR, FxArgs.EMPTY, 7, Id.adapt("hunter"), new Random(3)));
        ringRound(own, rim, 0.168D, 0.025D);
        assertTrue(own.drawn.isEmpty());
    }

    @Test
    void theBracedFuryRingStaysFullSizeOnTheShieldForEveryoneElse() {
        Recorder other = bracedFury(false);
        ringRound(other, ANCHOR.add(SOUTH.multiply(0.25D)), 0.42D, 0.04D);
        assertTrue(other.drawn.stream().anyMatch((Drawn dust) -> dust.tick() == 0));
        assertTrue(other.drawn.stream().anyMatch((Drawn dust) -> dust.tick() == 2));
    }

    @Test
    void theRunDownThreadStaysReadableWhileTheHunterStepsBack() {
        Recorder sink = run(new Recorder(), HunterPairCuesA::runDownCarry, 24, false,
                FxArgs.builder().vector("to", ANCHOR.add(4.0D, 0.0D, 0.0D)).build());
        assertEquals(230, sink.at(0).getFirst().alpha());
        assertEquals(230, sink.at(12).getFirst().alpha());
        assertTrue(sink.at(16).getFirst().alpha() < 200);
        assertTrue(sink.at(20).isEmpty());
        assertTrue(sink.at(12).getFirst().points().stream().anyMatch((Vec3 point) -> Math.abs(point.x() - ANCHOR.x() - 2.0D) < 0.1D
                && Math.abs(point.z() - ANCHOR.z()) + Math.abs(point.y() - ANCHOR.y() + 0.15D) > 0.03D));
    }
}
