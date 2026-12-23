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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RangedCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);

    private record Surface(int tick, Id texture, List<Vec3> points, int alpha, int rgb) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Surface> surfaces = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final List<Float> pitches = new ArrayList<>();
        private int particles;
        private int tick;
        private Vec3 motion;
        private CueKit.Camera camera;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.clear();
            WorldMeshes.show("probe", mesh);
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
                surfaces.add(new Surface(tick, batch.texture(), points, alpha, rgb));
            }
            WorldMeshes.clear();
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles++;
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
            pitches.add(pitch);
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
            return SOUTH;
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
        public CueKit.Camera camera() {
            return camera;
        }

        private List<Surface> at(int age) {
            return surfaces.stream().filter((Surface one) -> one.tick() == age).toList();
        }

        private List<Surface> textured(Id texture) {
            return surfaces.stream().filter((Surface one) -> one.texture().equals(texture)).toList();
        }
    }

    @AfterEach
    void clearMeshes() {
        WorldMeshes.clear();
    }

    private static Recorder run(Recorder sink, CueSet.Drawing drawing, int lifetime, FxArgs args) {
        for (int age = 0; age < lifetime; age++) {
            sink.tick = age;
            drawing.draw(new CueKit(sink, age, lifetime, false, ANCHOR, args, 7, Id.adapt("ranged"), new Random(3)));
        }
        return sink;
    }

    private static Recorder run(CueSet.Drawing drawing, int lifetime, FxArgs args) {
        return run(new Recorder(), drawing, lifetime, args);
    }

    private static CueKit.Camera cameraAt(Vec3 at) {
        return new CueKit.Camera(new UiCamera(at.x(), at.y(), at.z(), 0.0F, 0.0F, 70.0D), 854, 480, true);
    }

    @Test
    void stormshotTrailsAPaleWakeBehindTheArrowWithNoThunder() {
        Recorder sink = new Recorder();
        sink.motion = SOUTH;
        run(sink, RangedCues::stormshot, 3, FxArgs.builder().integer("level", 2).build());
        assertEquals(List.of(Id.minecraft("entity.arrow.shoot")), sink.sounds);
        assertFalse(sink.surfaces.isEmpty());
        for (Surface surface : sink.surfaces) {
            for (Vec3 point : surface.points()) {
                assertTrue(point.z() <= ANCHOR.z() + 0.2D, "ahead of the arrow: " + point);
                assertTrue(point.z() >= ANCHOR.z() - RangedCues.wakeLength(2) - 0.2D, "longer than the wake: " + point);
            }
        }
        assertEquals(2.0D, RangedCues.wakeLength(2), 1.0E-9D);
        assertEquals(RangedCues.WAKE_MAX, RangedCues.wakeLength(9), 1.0E-9D);
    }

    @Test
    void stormshotDrawsNothingWithinTwoBlocksOfTheCamera() {
        Recorder sink = new Recorder();
        sink.motion = SOUTH;
        sink.camera = cameraAt(ANCHOR.add(0.0D, 0.0D, -0.5D));
        run(sink, RangedCues::stormshot, 3, FxArgs.EMPTY);
        assertTrue(sink.surfaces.isEmpty());
    }

    @Test
    void stormshotHitPunchesAWideningRingOutTheFarSide() {
        Vec3 exit = ANCHOR.add(0.0D, 1.0D, 0.4D);
        FxArgs args = FxArgs.builder().integer("hits", 3).vector("direction", SOUTH).vector("exit", exit).build();
        Recorder sink = run(RangedCues::stormshotHit, 10, args);
        assertEquals(List.of(Id.minecraft("item.trident.hit")), sink.sounds);
        assertEquals(1.3F, sink.pitches.getFirst(), 1.0E-5F);
        assertEquals(0, sink.particles);
        for (int age = 0; age < 6; age++) {
            assertFalse(sink.at(age).isEmpty(), "tick " + age);
        }
        assertTrue(sink.at(8).isEmpty());
    }

    @Test
    void floatersKicksARingOutUnderTheBody() {
        Recorder sink = run(RangedCues::floaters, 24, FxArgs.builder().integer("amp", 1).build());
        assertEquals(List.of(Id.minecraft("entity.phantom.flap")), sink.sounds);
        for (int age = 0; age < 19; age++) {
            assertFalse(sink.at(age).isEmpty(), "tick " + age);
        }
        assertTrue(sink.at(22).isEmpty());
        sink.surfaces.forEach((Surface s) -> s.points().forEach((Vec3 p) -> assertTrue(p.y() <= ANCHOR.y() + 0.06D)));
        assertTrue(sink.surfaces.stream().anyMatch((Surface s) -> s.rgb() == SkillMaterial.RANGED_LIGHT.packed()));
    }

    @Test
    void airDrawPressesAirFlatUnderTheFeetWithNoChimes() {
        Recorder sink = run(RangedCues::airDraw, 10, FxArgs.EMPTY);
        assertEquals(List.of(Id.minecraft("block.wool.step")), sink.sounds);
        assertEquals(0, sink.particles);
        assertFalse(sink.textured(RangedArt.GUST).isEmpty());
        sink.surfaces.forEach((Surface s) -> s.points().forEach((Vec3 p) -> assertEquals(ANCHOR.y() + 0.05D, p.y(), 1.0E-4D)));
    }

    @Test
    void airDrawRefillShowsALeatherEdgedRing() {
        Recorder sink = run(RangedCues::airDrawRefill, 12, FxArgs.EMPTY);
        assertEquals(List.of(Id.minecraft("item.armor.equip_leather")), sink.sounds);
        assertTrue(sink.surfaces.stream().anyMatch((Surface s) -> s.rgb() == SkillMaterial.AGILITY_LEATHER.packed()));
        sink.surfaces.forEach((Surface s) -> s.points().forEach((Vec3 p) -> assertTrue(p.y() < ANCHOR.y() + 0.4D)));
    }

    @Test
    void airDrawHoverTrailsStreamersBelowTheFeet() {
        Recorder sink = new Recorder();
        sink.motion = new Vec3(0.2D, -0.05D, 0.0D);
        for (int age = 0; age < 6; age++) {
            sink.tick = age;
            RangedCues.airDrawHover(new CueKit(sink, age, 1, true, ANCHOR, FxArgs.EMPTY, 7, Id.adapt("ranged"), new Random(3)));
        }
        assertFalse(sink.surfaces.isEmpty());
        assertTrue(sink.at(0).stream().allMatch((Surface s) -> s.alpha() <= sink.at(5).getFirst().alpha()));
        sink.surfaces.forEach((Surface s) -> s.points().forEach((Vec3 p) -> {
            assertTrue(p.y() <= ANCHOR.y() + 0.03D, "above the feet: " + p);
            assertTrue(p.x() <= ANCHOR.x() + 0.05D, "trails behind, not ahead: " + p);
        }));
    }

    @Test
    void battleTonicRaisesAFaintBandOfThePotionsOwnColour() {
        Rgb poison = new Rgb(135, 163, 99);
        FxArgs args = FxArgs.builder().color("color", poison).integer("count", 2).number("height", 1.8D).build();
        Recorder sink = run(RangedPairCuesC::battleTonic, 14, args);
        assertEquals(List.of(Id.minecraft("item.bottle.fill")), sink.sounds);
        assertFalse(sink.surfaces.isEmpty());
        assertTrue(sink.surfaces.stream().allMatch((Surface s) -> s.rgb() == poison.packed() && s.alpha() <= 0.31D * 255.0D));
    }

    @Test
    void contagionBurstsACrownAndRingsInTheEffectsColour() {
        Rgb poison = new Rgb(135, 163, 99);
        FxArgs args = FxArgs.builder().color("color", poison).number("radius", 5.0D).integer("chain", 3).integer("reached", 4).build();
        Recorder sink = run(RangedPairCuesC::contagion, 18, args);
        assertEquals(List.of(Id.minecraft("entity.splash_potion.break")), sink.sounds);
        assertFalse(sink.surfaces.isEmpty());
        assertTrue(sink.surfaces.stream().allMatch((Surface s) -> s.rgb() == poison.packed()));
    }

    @Test
    void tripShotSpreadsSmokeAlongTheTrapWithNoSpark() {
        Recorder sink = run(RangedCues::tripShot, 10, FxArgs.EMPTY);
        assertEquals(List.of(Id.minecraft("block.tripwire.click_on")), sink.sounds);
        assertEquals(0, sink.particles);
        assertEquals(2, sink.at(0).size());
        sink.surfaces.forEach((Surface s) -> s.points().forEach((Vec3 p) -> {
            assertTrue(p.y() >= ANCHOR.y() - 0.05D && p.y() <= ANCHOR.y() + 0.1D, "off the trap: " + p);
            assertTrue(Math.hypot(p.x() - ANCHOR.x(), p.z() - ANCHOR.z()) <= 0.45D);
        }));
    }

    @Test
    void fetchTwitchesAShortStringAndPlaysNoCustomSound() {
        FxArgs args = FxArgs.builder().vector("to", ANCHOR.add(0.0D, 1.5D, 6.0D)).build();
        Recorder sink = run(RangedCues::fetch, 6, args);
        assertEquals(List.of(Id.minecraft("entity.fishing_bobber.retrieve")), sink.sounds);
        assertEquals(0, sink.particles);
        assertFalse(sink.at(0).isEmpty());
        sink.surfaces.forEach((Surface s) -> s.points().forEach((Vec3 p) ->
                assertTrue(p.distanceSquared(ANCHOR) <= Math.pow(RangedCues.FETCH_STRING_REACH + 0.1D, 2.0D), "past the string: " + p)));
    }

    @Test
    void aRicochetSpitsChipsOfTheStruckBlockAndScuffsItsFace() {
        Id block = Id.minecraft("oak_planks");
        FxArgs args = FxArgs.builder().id("block", block).vector("face", new Vec3(-1.0D, 0.0D, 0.0D))
                .vector("direction", new Vec3(-0.7D, 0.2D, 0.7D)).integer("count", 2).id("sound", Id.minecraft("block.wood.hit")).build();
        Recorder sink = run(RangedCues::ricochetBounce, 12, args);
        assertEquals(List.of(Id.minecraft("block.wood.hit"), Id.minecraft("entity.arrow.hit")), sink.sounds);
        assertEquals(1.4F, sink.pitches.get(1), 1.0E-5F);
        assertTrue(sink.textured(TradeArt.blockTexture(block)).size() >= 3);
        assertEquals(0, sink.particles);
    }

    @Test
    void brushShotBrushesGravelWithGravelSoundsAndOneCyanGlint() {
        Recorder sink = run(RangedCues::brushShot, 14, FxArgs.builder().id("block", Id.minecraft("suspicious_gravel")).build());
        assertEquals(List.of(Id.minecraft("item.brush.brushing.gravel"), Id.minecraft("item.brush.brushing.gravel"),
                Id.minecraft("item.brush.brushing.gravel"), Id.minecraft("block.suspicious_gravel.break")), sink.sounds);
        assertTrue(sink.surfaces.stream().anyMatch((Surface s) -> s.rgb() == SkillMaterial.DISCOVERY_GLINT.packed()));
        assertTrue(sink.surfaces.stream().noneMatch((Surface s) -> s.rgb() == 0xFFE8A0));
    }

    @Test
    void rerollShotTurnsAnInkRingOnTheTableTop() {
        Recorder sink = run(RangedCues::rerollShot, 12, FxArgs.EMPTY);
        assertEquals(List.of(Id.minecraft("block.enchantment_table.use"), Id.minecraft("item.book.page_turn")), sink.sounds);
        List<Surface> ring = sink.textured(RangedArt.GLYPH_RING);
        assertFalse(ring.isEmpty());
        assertTrue(ring.stream().allMatch((Surface s) -> s.rgb() == SkillMaterial.ENCHANTING_INK.packed()));
        ring.forEach((Surface s) -> s.points().forEach((Vec3 p) -> assertEquals(ANCHOR.y() + 0.02D, p.y(), 1.0E-4D)));
        assertEquals(0, sink.particles);
    }

    @Test
    void aPiercedBodyShowsSmallMarksWhereTheArrowWentInAndOutAndAShaftFromTheBodyBefore() {
        Vec3 exit = ANCHOR.add(0.0D, 0.0D, 0.7D);
        Vec3 from = ANCHOR.add(0.0D, 0.0D, -3.0D);
        Recorder sink = run(RangedCues::piercing, 14, FxArgs.builder().vector("exit", exit).vector("from", from).integer("hits", 2).build());

        assertFalse(sink.at(0).isEmpty());
        assertTrue(sink.at(13).isEmpty() || sink.at(13).stream().allMatch((Surface s) -> s.alpha() < 128));
        List<Vec3> points = sink.surfaces.stream().flatMap((Surface s) -> s.points().stream()).toList();
        assertTrue(points.stream().anyMatch((Vec3 p) -> p.z() < ANCHOR.z() - 2.5D), "no shaft back to the body before");
        assertTrue(points.stream().anyMatch((Vec3 p) -> p.z() > exit.z() - 0.05D), "no mark where the arrow came out");
        assertTrue(points.stream().allMatch((Vec3 p) -> Math.abs(p.x() - ANCHOR.x()) <= 0.16D && Math.abs(p.y() - ANCHOR.y()) <= 0.16D),
                "a mark wider than a small puncture");
        assertTrue(points.stream().allMatch((Vec3 p) -> p.z() <= exit.z() + 0.6D), "drawn far past the exit");
        assertTrue(sink.particles <= 3);
        assertEquals(List.of(Id.minecraft("entity.arrow.hit")), sink.sounds);
    }

    @Test
    void theFirstPiercedBodyHasNoShaftBehindIt() {
        Vec3 exit = ANCHOR.add(0.0D, 0.0D, 0.7D);
        Recorder sink = run(RangedCues::piercing, 14, FxArgs.builder().vector("exit", exit).integer("hits", 1).build());

        assertFalse(sink.surfaces.isEmpty());
        sink.surfaces.forEach((Surface s) -> s.points().forEach((Vec3 p) -> assertTrue(p.z() >= ANCHOR.z() - 0.2D, "behind the entry: " + p)));
    }

    @Test
    void brambleArrowLeavesFlutterOutAndSettleNoLowerThanTheGround() {
        Recorder sink = run(RangedCues::brambleArrow, 12, FxArgs.builder().flag("bush", true).build());
        assertEquals(List.of(Id.minecraft("block.sweet_berry_bush.place"), Id.minecraft("block.grass.place")), sink.sounds);
        assertEquals(4, sink.at(0).size());
        assertTrue(sink.surfaces.stream().allMatch((Surface s) -> s.rgb() == SkillMaterial.HERBALISM_LEAF.packed()));
        sink.surfaces.forEach((Surface s) -> s.points().forEach((Vec3 p) -> assertTrue(p.y() >= ANCHOR.y() - 0.1D)));
        assertEquals(0, sink.particles);
    }
}
