package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the reworked Stealth cues draw: where their pieces go, how long they stay and what they never draw. */
class StealthRowCuesTest {
    private static final Id SKILL = Id.adapt("stealth");
    private static final Vec3 ANCHOR = new Vec3(10.5D, 65.0D, 10.5D);
    private static final int FLOOR_Y = 63;

    private record Surface(int tick, Id texture, List<Vec3> points, int alpha) {
        Vec3 centre() {
            double x = 0.0D;
            double y = 0.0D;
            double z = 0.0D;
            for (Vec3 point : points) {
                x += point.x();
                y += point.y();
                z += point.z();
            }
            int count = Math.max(1, points.size());
            return new Vec3(x / count, y / count, z / count);
        }
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Surface> surfaces = new ArrayList<>();
        private final List<Id> particles = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final Random random = new Random(7);
        private int tick;
        private CueKit.Camera camera;
        private boolean ownEyes;
        private Vec3 entity;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            surfaces.addAll(surfaces(tick, mesh));
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy,
                             double vz) {
            particles.add(spec.type());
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
        public Vec3 position(UUID id) {
            return entity;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return ownEyes;
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y == FLOOR_Y - 1 ? 1.0D : Double.NaN;
        }

        void play(CueSet.Drawing drawing, int lifetime, Vec3 anchor, FxArgs args) {
            for (int age = 0; age < lifetime; age++) {
                tick = age;
                drawing.draw(new CueKit(this, age, lifetime, true, anchor, args, 3, SKILL, random));
            }
        }

        List<Surface> at(int age) {
            return surfaces.stream().filter((Surface one) -> one.tick() == age).toList();
        }

        List<Surface> textured(Id texture) {
            return surfaces.stream().filter((Surface one) -> one.texture().equals(texture)).toList();
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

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
            for (int color : batch.colors()) {
                alpha = Math.max(alpha, color >>> 24);
            }
            found.add(new Surface(tick, batch.texture(), points, alpha));
        }
        WorldMeshes.clear();
        return found;
    }

    private static CueSet.Drawing drawing(String name) {
        SkillCues.registerAll();
        return ((CueSet.Coded) CueRuntime.coded().get(Id.adapt("stealth/" + name))).drawing();
    }

    private static CueKit.Camera camera(Vec3 at, float yaw, boolean firstPerson) {
        return new CueKit.Camera(new UiCamera(at.x(), at.y(), at.z(), yaw, 0.0F, 70.0F), 854, 480, firstPerson);
    }

    private static void exhale(Recorder out, Vec3 direction) {
        FxArgs args = direction == null ? FxArgs.EMPTY : FxArgs.builder().vector("direction", direction).build();
        out.play((CueKit k) -> StealthCues.exhale(k, k.vector("direction", Vec3.ZERO), 1.0D, StealthCues.Exhale.PULLED),
                StealthCues.WOUND_TICKS, ANCHOR, args);
    }

    @Test
    void theAssassinationExhaleLeavesAlongTheStrikeAndDrawsNoCrit() {
        Recorder out = new Recorder();
        exhale(out, new Vec3(1.0D, 0.0D, 0.0D));

        List<Surface> tongues = out.textured(MeshArt.BAND).stream().filter((Surface one) -> one.tick() == 4).toList();
        assertFalse(tongues.isEmpty());
        assertTrue(tongues.stream().allMatch((Surface one) -> one.centre().x() > ANCHOR.x()));
        assertFalse(out.particles.contains(Id.minecraft("crit")));
    }

    @Test
    void withoutADirectionTheExhaleRunsFromTheCameraThroughTheWound() {
        Recorder out = new Recorder();
        out.camera = camera(ANCHOR.add(0.0D, 0.0D, -5.0D), 0.0F, false);
        exhale(out, null);

        List<Surface> tongues = out.textured(MeshArt.BAND).stream().filter((Surface one) -> one.tick() == 4).toList();
        assertFalse(tongues.isEmpty());
        assertTrue(tongues.stream().allMatch((Surface one) -> one.centre().z() > ANCHOR.z()));
    }

    @Test
    void theWoolFromAWoundComesToRestOnTheGround() {
        Recorder out = new Recorder();
        exhale(out, new Vec3(1.0D, 0.0D, 0.0D));

        List<Surface> wool = out.textured(TradeArt.blockTexture(StealthArt.BLACK_WOOL));
        assertFalse(wool.isEmpty());
        Surface last = wool.get(wool.size() - 1);
        assertTrue(last.points().stream().allMatch((Vec3 point) -> point.y() >= FLOOR_Y - 0.01D));
        assertTrue(last.centre().y() < FLOOR_Y + 0.2D);
    }

    @Test
    void anExecutionIsDrivenDownThenRisesAndNeverHisses() {
        Recorder out = new Recorder();
        out.play((CueKit k) -> StealthCues.exhale(k, new Vec3(1.0D, 0.0D, 0.0D), 1.3D, StealthCues.Exhale.DRIVEN),
                StealthCues.WOUND_TICKS, ANCHOR, FxArgs.EMPTY);

        double early = lowest(out, 3);
        double late = lowest(out, 14);
        assertTrue(early < ANCHOR.y());
        assertTrue(late > early);
        assertFalse(out.sounds.contains(Id.minecraft("block.fire.extinguish")));
    }

    private static double lowest(Recorder out, int age) {
        return out.at(age).stream().filter((Surface one) -> one.texture().equals(MeshArt.BAND))
                .mapToDouble((Surface one) -> one.centre().y()).average().orElseThrow();
    }

    @Test
    void theSilentPackBiteKeepsTheTwoCritStars() {
        Recorder out = new Recorder();
        out.play(drawing("silent_pack_bite"), 1, ANCHOR, FxArgs.EMPTY);

        assertEquals(2, out.particles.stream().filter(Id.minecraft("crit")::equals).count());
        assertTrue(out.sounds.contains(Id.minecraft("entity.player.attack.crit")));
    }

    @Test
    void aShatteredSigilDrawsNothingAndALiveOneHangsOverTheHead() {
        Recorder out = new Recorder();
        out.entity = ANCHOR;
        FxArgs args = FxArgs.builder().entity("target", UUID.randomUUID()).number("height", 1.95D).build();

        out.play(drawing("death_mark_sigil"), 6, ANCHOR, args);
        assertFalse(out.surfaces.isEmpty());
        assertTrue(out.surfaces.get(0).centre().y() > ANCHOR.y() + 1.95D);

        Recorder shattered = new Recorder();
        shattered.entity = ANCHOR;
        shattered.play(drawing("death_mark_sigil"), 6, ANCHOR, FxArgs.builder(args).flag("shattered", true).build());
        assertTrue(shattered.surfaces.isEmpty());
    }

    @Test
    void theShatterFallsBackToTheHeadOnceTheBodyIsGone() {
        Recorder out = new Recorder();
        Vec3 head = ANCHOR.add(0.0D, 1.95D, 0.0D);

        out.play(drawing("death_mark_shatter"), 12, ANCHOR, FxArgs.builder().entity("target", UUID.randomUUID())
                .vector("head", head).build());

        List<Surface> halves = out.at(0);
        assertEquals(2, halves.size());
        assertTrue(halves.stream().allMatch((Surface one) -> one.centre().distance(head) < 0.5D));
        assertTrue(out.sounds.contains(Id.minecraft("block.glass.break")));
    }

    @Test
    void aReturnedShotLeavesASmokeThreadTowardItsShooterAndTheWardPaneGoesByTickFour() {
        Recorder out = new Recorder();
        Vec3 shooter = ANCHOR.add(12.0D, 0.0D, 0.0D);
        out.play(StealthBlockingCues::bulwarkDouble, 10, ANCHOR,
                FxArgs.builder().vector("to", shooter).flag("shot", true).build());

        List<Surface> ward = out.textured(TradeArt.blockTexture(StealthArt.WARD_GLASS));
        assertFalse(ward.isEmpty());
        assertTrue(ward.stream().allMatch((Surface one) -> one.tick() < 4));
        assertTrue(ward.stream().allMatch((Surface one) -> one.centre().x() > ANCHOR.x()));
        assertFalse(out.at(5).isEmpty());
        assertEquals(List.of(Id.minecraft("item.shield.block")), out.sounds);
    }

    @Test
    void aCounteredBlowDrawsNoThread() {
        Recorder out = new Recorder();
        out.play(StealthBlockingCues::bulwarkDouble, 10, ANCHOR,
                FxArgs.builder().vector("to", ANCHOR.add(2.0D, 0.0D, 0.0D)).flag("shot", false).build());

        assertTrue(out.at(5).isEmpty());
        assertFalse(out.at(0).isEmpty());
    }

    @Test
    void theBlindsideRingOpensAtKneeHeightToTheBlindRadius() {
        Recorder out = new Recorder();
        out.play(StealthBlockingCues::blindsideBash, 14, ANCHOR, FxArgs.builder().number("radius", 3.0D)
                .number("height", 1.9D).build());

        assertFalse(out.at(0).isEmpty());
        assertTrue(out.at(0).stream().allMatch((Surface one) -> Math.abs(one.centre().y() - (ANCHOR.y() + 0.45D)) < 0.2D));
        double early = out.at(0).stream().mapToDouble((Surface one) -> one.points().stream()
                .mapToDouble((Vec3 point) -> point.distance(ANCHOR)).max().orElse(0.0D)).max().orElse(0.0D);
        double grown = out.at(6).stream().mapToDouble((Surface one) -> one.points().stream()
                .mapToDouble((Vec3 point) -> point.distance(ANCHOR)).max().orElse(0.0D)).max().orElse(0.0D);
        assertTrue(grown > early);
        assertTrue(grown < 3.3D);
        assertEquals(List.of(Id.minecraft("item.shield.block")), out.sounds);
    }

    @Test
    void aChargedGuardShowsThreeRimsAndOneSound() {
        Recorder out = new Recorder();
        out.play(StealthBlockingCues::shadowGuard, 12, ANCHOR, FxArgs.builder().flag("charge", true).build());

        assertEquals(3, out.at(3).size());
        assertEquals(List.of(Id.minecraft("item.armor.equip_iron")), out.sounds);
    }

    @Test
    void theGuardPaneHoldsFourTicksThenBreaksAwayFromTheAttacker() {
        Recorder out = new Recorder();
        out.play(StealthBlockingCues::shadowGuard, 12, ANCHOR, FxArgs.builder().vector("dir", new Vec3(-1.0D, 0.0D, 0.0D)).build());

        List<Surface> panes = out.textured(TradeArt.blockTexture(StealthArt.WARD_GLASS)).stream()
                .filter((Surface one) -> one.points().size() == 4).toList();
        assertFalse(panes.isEmpty());
        assertTrue(panes.stream().allMatch((Surface one) -> one.tick() < 4));
        List<Surface> shards = out.textured(TradeArt.blockTexture(StealthArt.WARD_GLASS)).stream()
                .filter((Surface one) -> one.tick() == 8).toList();
        assertFalse(shards.isEmpty());
        assertTrue(shards.stream().allMatch((Surface one) -> one.centre().x() < ANCHOR.x()));
    }

    @Test
    void inFirstPersonTheHideyHoleDrawsOnlyItsEdgesAndDust() {
        FxArgs args = FxArgs.builder().vector("face", ANCHOR).vector("normal", new Vec3(0.0D, 0.0D, 1.0D))
                .id("wall", Id.minecraft("stone")).build();
        Recorder third = new Recorder();
        third.play(StealthPairCues::hideyHole, 40, ANCHOR, args);
        Recorder first = new Recorder();
        first.ownEyes = true;
        first.play(StealthPairCues::hideyHole, 40, ANCHOR, args);

        assertFalse(third.textured(TradeArt.blockTexture(StealthArt.GRAY_WOOL)).isEmpty());
        assertTrue(first.textured(TradeArt.blockTexture(StealthArt.GRAY_WOOL)).isEmpty());
        assertTrue(first.textured(StealthArt.VEIL).stream().allMatch((Surface one) -> width(one) < 0.2D));
        assertFalse(first.textured(StealthArt.VEIL).isEmpty());
    }

    @Test
    void inFirstPersonTheHideyHoleDustFallsClearOfTheEye() {
        Vec3 feet = new Vec3(10.5D, 64.0D, 10.5D);
        Vec3 normal = new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 face = feet.add(0.0D, 0.5D, 0.0D).add(normal.multiply(0.5D)).add(0.0D, 0.4D, 0.0D);
        Vec3 eye = feet.add(0.0D, 1.27D, 0.0D);
        Id stone = Id.minecraft("stone");
        FxArgs args = FxArgs.builder().vector("face", face).vector("normal", normal).id("wall", stone).build();
        Recorder first = new Recorder();
        first.ownEyes = true;
        first.camera = camera(eye, 0.0F, true);

        first.play(StealthPairCues::hideyHole, 40, face, args);

        List<Surface> chips = first.textured(TradeArt.blockTexture(stone));
        assertFalse(chips.isEmpty());
        assertTrue(chips.stream().allMatch((Surface one) -> one.points().stream()
                .allMatch((Vec3 point) -> point.distance(eye) > 0.5D)));
    }

    private static double width(Surface surface) {
        return surface.points().stream().mapToDouble(Vec3::x).max().orElseThrow()
                - surface.points().stream().mapToDouble(Vec3::x).min().orElseThrow();
    }

    @Test
    void aWolfsMouthSitsAboveAndAheadOfItsFeet() {
        Vec3 mouth = StealthPairCues.mouth(Vec3.ZERO, 0.85D, 0.6D, 0.0D);

        assertEquals(0.6375D, mouth.y(), 1.0E-9D);
        assertEquals(0.4D, mouth.z(), 1.0E-9D);
        assertEquals(0.0D, mouth.x(), 1.0E-9D);
    }

    @Test
    void aLandingSpreadsAGroundRingOnlyWhenItStruckTheGroundAndPlaysTheBlocksSound() {
        Id sand = Id.minecraft("block.sand.break");
        Recorder grounded = new Recorder();
        grounded.play(StealthCues::pelletLand, 8, new Vec3(10.5D, FLOOR_Y + 0.1D, 10.5D), FxArgs.builder()
                .number("radius", 3.0D).id("block", Id.minecraft("sand")).id("sound", sand).build());
        assertFalse(grounded.textured(TradeArt.blockTexture(Id.minecraft("sand"))).isEmpty());
        assertEquals(List.of(sand), grounded.sounds);

        Recorder midair = new Recorder();
        midair.play(StealthCues::pelletLand, 8, new Vec3(10.5D, FLOOR_Y + 3.0D, 10.5D),
                FxArgs.builder().number("radius", 3.0D).build());
        assertTrue(midair.surfaces.isEmpty());
        assertEquals(List.of(Id.minecraft("block.fire.extinguish")), midair.sounds);
    }

    private static double reach(List<Surface> surfaces) {
        return surfaces.stream().flatMap((Surface one) -> one.points().stream())
                .mapToDouble((Vec3 point) -> Math.hypot(point.x() - ANCHOR.x(), point.z() - ANCHOR.z())).max().orElse(0.0D);
    }

    @Test
    void theWoodsmansTurnOpensARingToTheRadiusItWasSent() {
        Recorder out = new Recorder();
        out.play(StealthAxesCues::woodsmansSwitch, StealthAxesCues.TURN_TICKS, ANCHOR,
                FxArgs.builder().number("radius", 4.0D).build());

        List<Surface> early = out.textured(MeshArt.BAND).stream().filter((Surface one) -> one.tick() == 0).toList();
        List<Surface> grown = out.textured(MeshArt.BAND).stream().filter((Surface one) -> one.tick() == 4).toList();
        assertFalse(early.isEmpty());
        assertTrue(reach(early) < reach(grown));
        assertTrue(reach(grown) > 3.0D && reach(grown) < 4.3D);
        assertTrue(out.sounds.contains(Id.minecraft("item.axe.strip")));
    }

    @Test
    void theAmbushArcWrapsTheCreatureAndSweeps() {
        Recorder out = new Recorder();
        out.play(StealthAxesCues::ambushCleave, StealthAxesCues.CLEAVE_TICKS, ANCHOR, FxArgs.EMPTY);

        assertFalse(out.at(1).isEmpty());
        assertTrue(reach(out.textured(MeshArt.BAND)) < 1.0D);
        assertEquals(List.of(Id.minecraft("entity.player.attack.sweep")), out.sounds);
    }

    @Test
    void theHeadsmansChopThrowsChipsAndPlaysTheWoodBreak() {
        Recorder out = new Recorder();
        out.play(StealthAxesCues::headsmansHew, StealthAxesCues.HEW_TICKS, ANCHOR,
                FxArgs.builder().vector("from", ANCHOR.add(-2.0D, 0.0D, 0.0D)).build());

        assertFalse(out.surfaces.isEmpty());
        assertTrue(out.sounds.contains(Id.minecraft("block.wood.break")));
        assertTrue(out.particles.contains(Id.minecraft("damage_indicator")));
    }
}
