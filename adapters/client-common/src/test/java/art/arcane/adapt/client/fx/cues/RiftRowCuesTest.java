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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Rift effect rows: what each redrawn cue puts in the world and what it plays. */
class RiftRowCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);
    private static final Id TEAR = Shells.texture("rift_tear");
    private static final Id THREAD = Shells.texture("rift_thread");
    private static final Id CHISEL = Id.adapt("textures/fx/chisel.png");

    private record Surface(int tick, Id texture, List<Vec3> points, int alpha, int rgb) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Surface> surfaces = new ArrayList<>();
        private final List<Surface> played = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final List<Vec3> particles = new ArrayList<>();
        private int tick;
        private boolean ownEyes;
        private int actorChecks;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            surfaces.addAll(surfaces(tick, mesh));
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            played.addAll(surfaces(tick, frames.apply(0)));
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(new Vec3(x, y, z));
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
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            actorChecks++;
            return ownEyes;
        }

        @Override
        public boolean self(int entityId) {
            return false;
        }

        private List<Surface> all() {
            List<Surface> all = new ArrayList<>(surfaces);
            all.addAll(played);
            return all;
        }

        private List<Surface> textured(Id texture) {
            return all().stream().filter((Surface s) -> s.texture().equals(texture)).toList();
        }
    }

    @AfterEach
    void clearMeshes() {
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

    private static Recorder run(Recorder sink, CueSet.Drawing drawing, int lifetime, FxArgs args) {
        for (int age = 0; age < lifetime; age++) {
            sink.tick = age;
            drawing.draw(new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("rift"), new Random(3)));
        }
        return sink;
    }

    private static Recorder run(CueSet.Drawing drawing, int lifetime, FxArgs args) {
        return run(new Recorder(), drawing, lifetime, args);
    }

    private static Vec3 centre(Surface surface) {
        return surface.points().stream().reduce(Vec3.ZERO, Vec3::add).multiply(1.0D / surface.points().size());
    }

    private static double flatDistance(Vec3 point, Vec3 from) {
        double dx = point.x() - from.x();
        double dz = point.z() - from.z();
        return Math.sqrt(dx * dx + dz * dz);
    }

    @Test
    void voidFadeCurlsTwoLowSmokeRibbonsAndIsSilent() {
        Recorder sink = run(RiftLinkCues::voidFade, 10, FxArgs.EMPTY);
        assertTrue(sink.sounds.isEmpty());
        assertFalse(sink.surfaces.isEmpty());
        for (Surface surface : sink.surfaces) {
            assertEquals(MeshArt.BAND, surface.texture());
            assertTrue(surface.rgb() == SkillMaterial.STEALTH_SMOKE.packed() || surface.rgb() == SkillMaterial.STEALTH_WOOL.packed());
            for (Vec3 point : surface.points()) {
                assertTrue(point.y() <= ANCHOR.y() + 0.36D, "too high: " + point);
                assertTrue(flatDistance(point, ANCHOR) <= 0.7D, "too far: " + point);
            }
        }
    }

    @Test
    void voidFadeRevealClosesOneFloorFoldWithACrit() {
        Recorder sink = run(RiftLinkCues::voidFadeReveal, 6, FxArgs.EMPTY);
        assertEquals(List.of(Id.minecraft("entity.player.attack.crit")), sink.sounds);
        assertFalse(sink.textured(TEAR).isEmpty());
        for (Surface lens : sink.textured(TEAR)) {
            for (Vec3 point : lens.points()) {
                assertEquals(ANCHOR.y() + 0.03D, point.y(), 1.0E-4D);
            }
        }
    }

    @Test
    void petrifiedEscapeClosesStoneBandsRoundTheBodyBelowTheEye() {
        Recorder sink = run(RiftGroundCues::petrifiedEscape, 30, FxArgs.EMPTY);
        assertEquals(List.of(Id.minecraft("block.stone.place")), sink.sounds);
        List<Surface> bands = sink.textured(TradeArt.blockTexture(Id.minecraft("stone")));
        assertFalse(bands.isEmpty());
        for (Surface band : bands) {
            for (Vec3 point : band.points()) {
                assertTrue(point.y() <= ANCHOR.y() + 1.6D, "over the eye: " + point);
                assertTrue(flatDistance(point, ANCHOR) >= 0.5D, "inside the body: " + point);
            }
        }
    }

    @Test
    void earthboundPearlThrowsChipsOfTheGroundAndPlaysItsFall() {
        FxArgs args = FxArgs.builder().id("block", Id.minecraft("sand")).id("fall", Id.minecraft("block.sand.fall")).build();
        Recorder sink = run(RiftGroundCues::earthboundPearl, 12, args);
        assertEquals(List.of(Id.minecraft("block.sand.fall")), sink.sounds);
        List<Surface> chips = sink.textured(TradeArt.blockTexture(Id.minecraft("sand")));
        assertFalse(chips.isEmpty());
        for (Surface chip : chips) {
            for (Vec3 point : chip.points()) {
                assertTrue(point.y() <= ANCHOR.y() + 0.5D, "above the knees: " + point);
            }
        }
        assertFalse(sink.textured(TEAR).isEmpty());
        assertEquals(6, sink.particles.size());
    }

    @Test
    void corneredVoidTintsTheFoldRiftAndTheRingHunter() {
        Recorder sink = run(RiftArrivalCues::corneredVoid, 12, FxArgs.EMPTY);
        assertEquals(List.of(Id.minecraft("entity.fox.aggro")), sink.sounds);
        assertTrue(sink.played.stream().allMatch((Surface s) -> s.rgb() == SkillMaterial.RIFT_VIOLET.packed()));
        assertFalse(sink.played.isEmpty());
        List<Surface> ring = sink.textured(MeshArt.RIPPLE);
        assertFalse(ring.isEmpty());
        for (Surface surface : ring) {
            assertEquals(SkillMaterial.HUNTER_BLOOD.packed(), surface.rgb());
            for (Vec3 point : surface.points()) {
                assertEquals(ANCHOR.y() + 0.03D, point.y(), 1.0E-4D);
            }
        }
        assertTrue(sink.textured(CHISEL).isEmpty());
    }

    @Test
    void blinkBulwarkPutsAShellRoundTheActorForOnlookersOnly() {
        Recorder onlooker = run(RiftArrivalCues::blinkBulwark, 1, FxArgs.EMPTY);
        assertEquals(2, onlooker.played.size());
        Surface shell = onlooker.played.getLast();
        assertEquals(RiftArt.VOID.packed(), shell.rgb());
        for (Vec3 point : shell.points()) {
            assertEquals(1.05D, point.distance(ANCHOR), 1.0E-3D);
        }
        Recorder own = new Recorder();
        own.ownEyes = true;
        run(own, RiftArrivalCues::blinkBulwark, 1, FxArgs.EMPTY);
        assertEquals(1, own.played.size());
        assertEquals(onlooker.sounds, own.sounds);
    }

    private static FxArgs risen(double up) {
        return FxArgs.builder().number("dx", 0.0D).number("dy", up).number("dz", 0.0D).number("length", up).build();
    }

    @Test
    void surfaceShiftRisesBesideThePathAndStaysUnderTheSurface() {
        Recorder sink = run(RiftLinkCues::surfaceShift, 16, risen(3.0D));
        assertEquals(0, sink.actorChecks);
        assertTrue(sink.textured(THREAD).isEmpty());
        assertFalse(sink.textured(TEAR).isEmpty());
        for (Surface surface : sink.all()) {
            for (Vec3 point : surface.points()) {
                assertTrue(point.y() <= ANCHOR.y() + 3.0D - RiftLinkCues.SHIFT_BELOW_SURFACE + 0.12D, "above the cap: " + point);
            }
        }
        List<Surface> bubbles = sink.textured(MeshArt.BAND);
        assertFalse(bubbles.isEmpty());
        for (Surface bubble : bubbles) {
            Vec3 centre = centre(bubble);
            assertTrue(flatDistance(centre, ANCHOR) >= RiftLinkCues.SHIFT_SIDE - 0.06D, "in the player's column: " + centre);
        }
        assertEquals(List.of(Id.minecraft("block.bubble_column.upwards_inside")), sink.sounds);
    }

    @Test
    void surfaceShiftBreachSpreadsFoamAndKeepsItsDropsLowAndOut() {
        Recorder sink = new Recorder();
        sink.ownEyes = true;
        run(sink, RiftLinkCues::surfaceShiftBreach, 12, FxArgs.EMPTY);
        assertEquals(List.of(Id.minecraft("entity.enderman.teleport"), Id.minecraft("entity.player.splash")), sink.sounds);
        List<Surface> drops = sink.surfaces.stream()
                .filter((Surface s) -> s.texture().equals(MeshArt.BAND) && s.rgb() == SkillMaterial.SEABORNE_WATER.packed()).toList();
        assertFalse(drops.isEmpty());
        for (Surface drop : drops) {
            Vec3 centre = centre(drop);
            assertTrue(centre.y() <= ANCHOR.y() + 0.4D, "above the waist: " + centre);
            assertTrue(flatDistance(centre, ANCHOR) >= RiftLinkCues.BREACH_DROP_RADIUS - 0.01D, "too close: " + centre);
        }
        assertFalse(sink.textured(MeshArt.RIPPLE).isEmpty());
        assertFalse(sink.textured(TEAR).isEmpty());
    }

    @Test
    void theGateHemIsNotDrawnThroughTheCastersOwnEyes() {
        Recorder own = new Recorder();
        own.ownEyes = true;
        run(own, RiftChargeCues::gateCharge, 20, FxArgs.EMPTY);
        assertTrue(own.all().isEmpty());
        Recorder onlooker = run(RiftChargeCues::gateCharge, 20, FxArgs.EMPTY);
        assertEquals(2, onlooker.surfaces.stream().filter((Surface s) -> s.tick() == 10).count());
    }

    @Test
    void theGateFloorStaysAtTheStartFeetAndWidens() {
        Vec3 start = new Vec3(3.5D, 70.0D, -2.5D);
        FxArgs args = FxArgs.builder().integer("ticks", 40).vector("start", start).number("yaw", 90.0D).build();
        Recorder sink = run(RiftGroundCues::gateFloor, 40, args);
        List<Surface> lenses = sink.textured(TEAR);
        assertFalse(lenses.isEmpty());
        for (Surface lens : lenses) {
            for (Vec3 point : lens.points()) {
                assertEquals(start.y() + 0.03D, point.y(), 1.0E-4D);
                assertTrue(flatDistance(point, start) <= 1.0D, "away from the start: " + point);
            }
        }
        double early = spread(lenses, 5);
        double late = spread(lenses, 30);
        assertTrue(late > early, early + " then " + late);
    }

    private static double spread(List<Surface> lenses, int tick) {
        double widest = 0.0D;
        for (Surface lens : lenses) {
            if (lens.tick() != tick) {
                continue;
            }
            for (Vec3 a : lens.points()) {
                for (Vec3 b : lens.points()) {
                    widest = Math.max(widest, a.distance(b));
                }
            }
        }
        return widest;
    }

    @Test
    void blinkstriderOpensSlitsAtBothEndsAndShattersThePearl() {
        Recorder sink = run(RiftArrivalCues::blinkstrider, 12, risenSideways(6.0D));
        Vec3 end = ANCHOR.add(6.0D, 0.0D, 0.0D);
        assertEquals(List.of(Id.minecraft("entity.enderman.teleport"), Id.minecraft("entity.ender_eye.death")), sink.sounds);
        assertTrue(sink.played.stream().anyMatch((Surface s) -> s.points().stream().anyMatch((Vec3 p) -> flatDistance(p, ANCHOR) < 0.8D)));
        assertTrue(sink.played.stream().anyMatch((Surface s) -> s.points().stream().anyMatch((Vec3 p) -> flatDistance(p, end) < 1.0D)));
        List<Surface> shards = sink.surfaces.stream().filter((Surface s) -> s.texture().equals(CHISEL)).toList();
        assertEquals(RiftArrivalCues.PEARL_SHARDS, shards.stream().filter((Surface s) -> s.tick() == 0).count());
        assertTrue(shards.stream().noneMatch((Surface s) -> s.tick() >= 10));
    }

    private static FxArgs risenSideways(double across) {
        return FxArgs.builder().number("dx", across).number("dy", 0.0D).number("dz", 0.0D).number("length", across).build();
    }

    @Test
    void oreTaglockStrikeLiesInTheStruckFace() {
        FxArgs ceiling = FxArgs.builder().vector("normal", new Vec3(0.0D, -1.0D, 0.0D)).id("block", Id.minecraft("deepslate_iron_ore"))
                .id("hit", Id.minecraft("block.deepslate.hit")).build();
        Recorder up = run(RiftGroundCues::oreTaglockStrike, 8, ceiling);
        assertEquals(List.of(Id.minecraft("block.deepslate.hit"), Id.minecraft("entity.enderman.teleport")), up.sounds);
        for (Surface lens : up.textured(TEAR)) {
            for (Vec3 point : lens.points()) {
                assertEquals(ANCHOR.y() - 0.02D, point.y(), 1.0E-4D);
            }
        }
        assertFalse(up.textured(TEAR).isEmpty());
        assertFalse(up.textured(TradeArt.blockTexture(Id.minecraft("deepslate_iron_ore"))).isEmpty());

        FxArgs wall = FxArgs.builder().vector("normal", new Vec3(0.0D, 0.0D, 1.0D)).id("block", Id.minecraft("iron_ore"))
                .id("hit", Id.minecraft("block.stone.hit")).build();
        Recorder side = run(RiftGroundCues::oreTaglockStrike, 8, wall);
        assertEquals(Id.minecraft("block.stone.hit"), side.sounds.getFirst());
        for (Surface lens : side.textured(TEAR)) {
            for (Vec3 point : lens.points()) {
                assertEquals(ANCHOR.z() + 0.02D, point.z(), 0.06D);
            }
        }
    }

    @Test
    void theOreTaglockFoldAndTheSalvageFoldAreSilent() {
        assertTrue(run(RiftGroundCues::oreTaglock, 1, FxArgs.EMPTY).sounds.isEmpty());
        Recorder salvage = run(RiftLinkCues::salvagePortkey, 1, FxArgs.EMPTY);
        assertTrue(salvage.sounds.isEmpty());
        assertFalse(salvage.played.isEmpty());
    }
}
