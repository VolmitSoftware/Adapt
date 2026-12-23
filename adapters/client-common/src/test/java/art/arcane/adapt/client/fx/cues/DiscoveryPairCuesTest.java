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
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscoveryPairCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64D, 10.5D);
    private static final Pattern SLOT = Pattern.compile("slot=(-?\\d+)");

    private static final class Recorder implements CueKit.Sink {
        private final Map<Integer, Set<Object>> keys = new HashMap<>();
        private final List<Id> sounds = new ArrayList<>();
        private final List<ParticleSpec> particles = new ArrayList<>();
        private final Map<Object, WorldMeshes.Mesh> meshes = new HashMap<>();
        private int plays;
        private int age;
        private UUID self;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            Matcher slot = SLOT.matcher(String.valueOf(key));
            Object shown = slot.find() ? (Object) Integer.parseInt(slot.group(1)) : key;
            keys.computeIfAbsent(age, (Integer ignored) -> new HashSet<>()).add(shown);
            meshes.put(shown, mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            plays++;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec);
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
            return false;
        }

        @Override
        public boolean self(UUID entity) {
            return entity.equals(self);
        }

        Set<Object> at(int tick) {
            return keys.getOrDefault(tick, Set.of());
        }
    }

    private static Recorder play(CueSet.Drawing drawing, int lifetime, FxArgs args) {
        return play(new Recorder(), drawing, lifetime, args);
    }

    private static Recorder play(Recorder sink, CueSet.Drawing drawing, int lifetime, FxArgs args) {
        for (int age = 0; age < lifetime; age++) {
            sink.age = age;
            drawing.draw(new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("discovery"), new Random(5)));
        }
        return sink;
    }

    @Test
    void mendGlintRunsASecondGlintAndChimesOnlyWhenTheItemIsWhole() {
        Recorder whole = play(DiscoveryCues::mendGlint, 8, FxArgs.builder().integer("from", 40).integer("to", 0).build());
        Recorder partial = play(DiscoveryCues::mendGlint, 8, FxArgs.builder().integer("from", 40).integer("to", 20).build());
        assertTrue(whole.at(5).contains(1));
        assertFalse(partial.at(5).contains(1));
        assertTrue(whole.sounds.contains(Id.minecraft("block.amethyst_block.chime")));
        assertFalse(partial.sounds.contains(Id.minecraft("block.amethyst_block.chime")));
    }

    @Test
    void unityIsSilentAndItsSparksTakeTheFedSkillsColour() {
        Recorder sink = play(DiscoveryFindCues::unity, 10, FxArgs.builder().id("skill", Id.adapt("axes")).build());
        assertTrue(sink.sounds.isEmpty());
        assertEquals(3, sink.particles.size());
        assertEquals(SkillMaterial.DISCOVERY_GLINT, DiscoveryFindCues.sparkTint(null));
        assertEquals(1, sink.at(0).size());
    }

    @Test
    void groundRippleIsOneSilentDisc() {
        Recorder sink = play(DiscoveryCues::groundRipple, 12, FxArgs.builder().number("radius", 8D).build());
        assertEquals(1, sink.at(0).size());
        assertTrue(sink.sounds.isEmpty());
    }

    @Test
    void studyStrikeIsGoneAfterItsThirdTick() {
        Recorder sink = play(DiscoveryCues::studyStrike, 5, FxArgs.builder().vector("direction", new Vec3(1D, 0D, 0D)).build());
        assertEquals(2, sink.plays);
        assertTrue(sink.at(3).isEmpty());
        assertTrue(sink.at(4).isEmpty());
        assertTrue(sink.particles.isEmpty());
    }

    @Test
    void worldArmorPlaysTheBlocksOwnSound() {
        Recorder sink = play(DiscoveryFindCues::worldArmor, 14, FxArgs.builder().id("block", Id.minecraft("oak_planks"))
                .vector("from", new Vec3(1.5D, 1D, 0D)).flag("falling", false).number("armor", 20D)
                .id("sound", Id.minecraft("block.wood.place")).build());
        assertEquals(List.of(Id.minecraft("block.wood.place")), sink.sounds);
        assertEquals(5, sink.at(9).size());
        for (int seat = 0; seat < 5; seat++) {
            assertEquals(seat < 2 ? 0.3D : 0.54D, reach(sink.meshes.get(seat)), 1.0E-3D, "seat " + seat);
        }
    }

    /** How far from the upright line through the anchor the nearest point of {@code mesh} lies. */
    private static double reach(WorldMeshes.Mesh mesh) {
        WorldMeshes.clear();
        WorldMeshes.show("probe", mesh);
        double nearest = Double.MAX_VALUE;
        for (WorldMeshes.Batch batch : WorldMeshes.frame(ANCHOR.x(), ANCHOR.y(), ANCHOR.z(), 1.0F)) {
            float[] vertices = BatchPoints.fromCamera(batch, ANCHOR.x(), ANCHOR.y(), ANCHOR.z());
            for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
                nearest = Math.min(nearest, Math.hypot(vertices[at], vertices[at + 2]));
            }
        }
        WorldMeshes.clear();
        return nearest;
    }

    @Test
    void borrowedPlansTracesThreeEdgesForItsOwnerAlone() {
        UUID owner = new UUID(7L, 9L);
        FxArgs args = FxArgs.builder().entity("viewer", owner).vector("x", ANCHOR.add(6D, 0D, 0D))
                .vector("y", ANCHOR.add(0D, 5D, 0D)).vector("z", ANCHOR.add(0D, 0D, 4D)).flag("lead", true).build();
        Recorder mine = new Recorder();
        mine.self = owner;
        play(mine, DiscoveryPairCues::borrowedPlans, 40, args);
        Recorder theirs = play(DiscoveryPairCues::borrowedPlans, 40, args);
        assertTrue(mine.at(0).contains(0));
        assertFalse(mine.at(0).contains(2));
        assertTrue(mine.at(14).containsAll(Set.of(0, 1, 2)));
        assertEquals(List.of(Id.minecraft("ui.cartography_table.take_result")), mine.sounds);
        assertTrue(theirs.keys.isEmpty());
        assertTrue(theirs.sounds.isEmpty());
    }

    @Test
    void panicRoomRaisesFourCornersAndCracksIntoShards() {
        Recorder close = play(DiscoveryPairCues::panicRoom, 60, FxArgs.builder().integer("ticks", 60).build());
        Recorder crack = play(DiscoveryPairCues::panicRoom, 10, FxArgs.builder().flag("crack", true).integer("ticks", 10).build());
        assertTrue(close.at(0).containsAll(Set.of(0, 1, 2, 3, 4)));
        assertFalse(close.at(20).contains(0));
        assertTrue(close.at(20).containsAll(Set.of(1, 2, 3, 4)));
        assertEquals(List.of(Id.minecraft("block.glass.place")), close.sounds);
        assertEquals(8, crack.at(0).size());
        assertEquals(List.of(Id.minecraft("block.glass.break")), crack.sounds);
    }

    @Test
    void falseDoorSinksOneRingATickAndSlidesBackOnClosing() {
        FxArgs open = FxArgs.builder().vector("direction", new Vec3(1D, 0D, 0D)).integer("width", 2).integer("height", 3)
                .integer("depth", 4).id("block", Id.minecraft("stone_bricks")).integer("ticks", 60).build();
        Recorder opening = play(DiscoveryPairCues::falseDoor, 60, open);
        Recorder closing = play(DiscoveryPairCues::falseDoor, 8, FxArgs.builder().vector("direction", new Vec3(1D, 0D, 0D))
                .integer("width", 2).integer("height", 3).integer("depth", 4).id("block", Id.minecraft("stone_bricks"))
                .flag("closing", true).integer("ticks", 8).build());
        assertTrue(opening.at(0).contains(0));
        assertFalse(opening.at(0).contains(3));
        assertTrue(opening.at(3).contains(3));
        assertTrue(opening.at(30).containsAll(Set.of(8, 9, 10)));
        assertEquals(List.of(Id.minecraft("block.stone.break")), opening.sounds);
        assertTrue(closing.at(0).containsAll(Set.of(0, 1, 2, 3)));
        assertEquals(List.of(Id.minecraft("block.stone.place")), closing.sounds);
        assertFalse(opening.particles.isEmpty());
    }

    @Test
    void falseDoorDrawsItsFrameAndSlabsAroundTheOpeningInEveryFacing() {
        for (Vec3 facing : List.of(new Vec3(1D, 0D, 0D), new Vec3(-1D, 0D, 0D), new Vec3(0D, 0D, 1D), new Vec3(0D, 0D, -1D))) {
            for (int width = 1; width <= 2; width++) {
                Recorder open = play(DiscoveryPairCues::falseDoor, 31, FxArgs.builder().vector("direction", facing)
                        .integer("width", width).integer("height", 3).integer("depth", 4)
                        .id("block", Id.minecraft("stone_bricks")).integer("ticks", 60).build());
                Vec3 side = CueKit.side(facing);
                double[] frame = {Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE};
                for (int edge = 0; edge < 3; edge++) {
                    span(open.meshes.get(DiscoveryPairCues.DOOR_MAX_DEPTH + edge), side, frame);
                }
                double[] slab = {Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE};
                span(open.meshes.get(0), side, slab);
                String door = "width " + width + " facing " + facing;
                assertEquals(-width / 2.0D, frame[0], 0.05D, door);
                assertEquals(width / 2.0D, frame[1], 0.05D, door);
                assertEquals(0.0D, frame[2], 0.05D, door);
                assertEquals(3.0D, frame[3], 0.05D, door);
                assertEquals(-width / 2.0D, slab[0], 0.05D, door);
                assertEquals(width / 2.0D, slab[1], 0.05D, door);
            }
        }
    }

    /** Widens {@code bounds} (least and most along {@code side}, least and most height) by {@code mesh}, from the anchor. */
    private static void span(WorldMeshes.Mesh mesh, Vec3 side, double[] bounds) {
        WorldMeshes.clear();
        WorldMeshes.show("span", mesh);
        for (WorldMeshes.Batch batch : WorldMeshes.frame(ANCHOR.x(), ANCHOR.y(), ANCHOR.z(), 1.0F)) {
            float[] vertices = BatchPoints.fromCamera(batch, ANCHOR.x(), ANCHOR.y(), ANCHOR.z());
            for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
                double across = vertices[at] * side.x() + vertices[at + 2] * side.z();
                bounds[0] = Math.min(bounds[0], across);
                bounds[1] = Math.max(bounds[1], across);
                bounds[2] = Math.min(bounds[2], vertices[at + 1]);
                bounds[3] = Math.max(bounds[3], vertices[at + 1]);
            }
        }
        WorldMeshes.clear();
    }

    @Test
    void potionPawnTipsABottleAndPoolsAtTheFeet() {
        Recorder sink = play(DiscoveryPairCues::potionPawn, 16, FxArgs.builder().color("tint", Rgb.of(0xF82423)).build());
        assertTrue(sink.at(0).contains(0));
        boolean pooled = false;
        for (int tick = 0; tick < 16; tick++) {
            pooled |= sink.at(tick).contains(5);
        }
        assertTrue(pooled);
    }

    @Test
    void potionPawnSpreadsAGroundRingOnlyWhenTheHealingIsShared() {
        FxArgs shared = FxArgs.builder().color("tint", Rgb.of(0xF82423)).flag("splash", true).number("radius", 4.0D).build();
        FxArgs alone = FxArgs.builder().color("tint", Rgb.of(0xF82423)).flag("splash", false).number("radius", 4.0D).build();
        assertTrue(play(DiscoveryPairCues::potionPawn, 16, shared).at(10).contains(6));
        assertFalse(play(DiscoveryPairCues::potionPawn, 16, alone).at(10).contains(6));
    }

    @Test
    void readyRemedyRunsBeadsFromTheHipToTheMouthAndLongerStringsAnswerHarderHazards() {
        Recorder lava = play(DiscoveryPairCues::readyRemedy, 14, FxArgs.builder().color("tint", Rgb.of(0xE49A3A)).integer("hazard", 0).build());
        Recorder threat = play(DiscoveryPairCues::readyRemedy, 14, FxArgs.builder().color("tint", Rgb.of(0xCD5CAB)).integer("hazard", 3).build());
        assertTrue(lava.at(2).contains(0));
        assertTrue(lava.at(2).contains(DiscoveryPairCues.MAX_BEADS));
        assertTrue(lava.at(8).contains(DiscoveryPairCues.MAX_BEADS + 1));
        assertFalse(lava.at(9).contains(5));
        assertTrue(threat.at(9).contains(5));
    }

    @Test
    void tailoredBrewRingsTheImpactAndMotesRiseOnlyOnStudiedCreatures() {
        Recorder impact = play(DiscoveryPairCues::tailoredBrew, 16, FxArgs.builder().color("tint", Rgb.of(0x6B3F8C)).number("radius", 2.5D).build());
        Recorder creature = play(DiscoveryPairCues::tailoredBrew, 16, FxArgs.builder().color("tint", Rgb.of(0x40264F)).number("radius", 0.0D).build());
        assertTrue(impact.at(2).contains(0));
        assertTrue(impact.at(2).contains(1));
        assertFalse(impact.at(3).contains(2));
        assertTrue(creature.at(3).contains(2));
        assertFalse(creature.at(3).contains(0));
    }

    @Test
    void bloodLedgerDrawsDropsOnlyForBloodAndShardsOnlyForBones() {
        Recorder blood = play(DiscoveryPairCues::bloodLedger, 12, FxArgs.builder().number("blood", 6D).integer("bones", 0).build());
        Recorder bones = play(DiscoveryPairCues::bloodLedger, 12, FxArgs.builder().number("blood", 0D).integer("bones", 2).build());
        assertTrue(blood.at(1).contains(0));
        assertFalse(blood.at(1).contains(6));
        assertTrue(bones.at(1).contains(6));
        assertFalse(bones.at(1).contains(0));
        assertTrue(DiscoveryPairCues.landing(1.0D) > DiscoveryPairCues.landing(0.5D));
    }

    @Test
    void tidalBrushDrawsOnTheBrushedFace() {
        Recorder tide = play(DiscoveryPairCues::tidalBrush, 12, FxArgs.builder().vector("face", new Vec3(0D, 1D, 0D))
                .vector("toward", new Vec3(0D, 0D, 1D)).build());
        assertTrue(tide.at(1).contains(1));
        assertTrue(tide.sounds.contains(Id.minecraft("entity.generic.splash")));
    }

    @Test
    void sharedFieldNotesDrawsAGlintAndThreeCracksAndKnocksOnce() {
        Recorder sink = play(DiscoveryGolemancyCues::sharedFieldNotes, 9, FxArgs.builder().number("bonus", 8D)
                .vector("from", new Vec3(10.5D, 64D, 12.5D)).build());
        assertEquals(4, sink.at(3).size());
        assertEquals(List.of(Id.minecraft("block.anvil.land")), sink.sounds);
    }

    @Test
    void breachTeamStampsAndSoundsOnlyForTheFirstGolem() {
        Recorder first = play(DiscoveryGolemancyCues::breachTeam, 20, FxArgs.builder().number("height", 2.7D).flag("sound", true)
                .integer("ticks", 20).build());
        Recorder later = play(DiscoveryGolemancyCues::breachTeam, 20, FxArgs.builder().number("height", 2.7D).integer("ticks", 20).build());
        assertTrue(first.plays + first.keys.size() > 0);
        assertEquals(1, first.sounds.size());
        assertTrue(later.sounds.isEmpty());
    }

    @Test
    void pointedGazeFlashesTwoEyesOnAGolemAndOneLineOnTheTarget() {
        Recorder eyes = play(DiscoveryGolemancyCues::pointedGaze, 10, FxArgs.builder().flag("eyes", true).build());
        Recorder line = play(DiscoveryGolemancyCues::pointedGaze, 10, FxArgs.builder().vector("from", new Vec3(10.5D, 65D, 14.5D)).build());
        assertTrue(eyes.at(1).contains(0));
        assertTrue(eyes.at(1).contains(1));
        assertTrue(eyes.sounds.isEmpty());
        assertTrue(line.at(1).contains(0));
        assertEquals(List.of(Id.minecraft("entity.iron_golem.attack")), line.sounds);
    }

    @Test
    void seekerHangBreaksOnItsLastTick() {
        Recorder sink = play(DiscoveryPairCues::seekerHang, 20, FxArgs.builder().integer("ticks", 20).id("item", Id.minecraft("ender_eye")).build());
        assertEquals(List.of(Id.minecraft("entity.ender_eye.death")), sink.sounds);
        assertTrue(sink.at(19).isEmpty());
        assertTrue(sink.at(18).contains(0));
    }
}
