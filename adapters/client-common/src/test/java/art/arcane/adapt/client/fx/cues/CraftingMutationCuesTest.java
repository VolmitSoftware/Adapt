package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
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
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftingMutationCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.0D, 64.0D, 10.0D);
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final Id SPARK = Id.adapt("forge_spark");

    private record Drawn(int tick, Id type, Vec3 at) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();
        private final List<Integer> meshes = new ArrayList<>();
        private final List<WorldMeshes.Mesh> shapes = new ArrayList<>();
        private final List<Integer> played = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private int tick;
        private boolean ownEyes;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(tick);
            shapes.add(mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            played.add(tick);
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(new Drawn(tick, spec.type(), new Vec3(x, y, z)));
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
            return SOUTH;
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return ownEyes;
        }

        long sparks() {
            return drawn.stream().filter((Drawn one) -> one.type().equals(SPARK)).count();
        }

        boolean drewSurfaces() {
            return !meshes.isEmpty() || !played.isEmpty();
        }
    }

    @AfterEach
    void clearMeshes() {
        WorldMeshes.clear();
    }

    private static Recorder run(CueSet.Drawing drawing, int lifetime, boolean ownEyes, FxArgs args) {
        Recorder sink = new Recorder();
        sink.ownEyes = ownEyes;
        for (int age = 0; age < lifetime; age++) {
            sink.tick = age;
            drawing.draw(new CueKit(sink, age, lifetime, true, ANCHOR, args, 7, Id.adapt("crafting"), new Random(3)));
        }
        return sink;
    }

    @Test
    void onlyABoneNickDropsChipsAndEachMaterialKnocksInItsOwnVoice() {
        Recorder bone = run(CraftingMutationCues::trophyForged, 10, false,
                FxArgs.builder().id("material", Id.adapt("bone")).vector("direction", SOUTH).build());
        Recorder flesh = run(CraftingMutationCues::trophyForged, 10, false,
                FxArgs.builder().id("material", Id.adapt("flesh")).vector("direction", SOUTH).build());
        assertEquals(List.of(Id.minecraft("block.bone_block.hit")), bone.sounds);
        assertEquals(List.of(Id.minecraft("entity.player.attack.nodamage")), flesh.sounds);
        assertTrue(bone.meshes.size() > flesh.meshes.size());
        assertEquals(1L, bone.sparks());
    }

    @Test
    void theWielderSeesOnlyTwoSparksFromAMendedEdge() {
        Recorder own = run(CraftingMutationCues::mendedEdge, 8, true, FxArgs.EMPTY);
        Recorder onlooker = run(CraftingMutationCues::mendedEdge, 8, false, FxArgs.EMPTY);
        assertFalse(own.drewSurfaces());
        assertEquals(2L, own.sparks());
        assertTrue(own.drawn.stream().allMatch((Drawn one) -> one.tick() == 1));
        assertTrue(onlooker.drewSurfaces());
        assertEquals(List.of(Id.minecraft("block.grindstone.use")), own.sounds);
    }

    @Test
    void theShooterInFirstPersonSeesNoStringCard() {
        FxArgs args = FxArgs.builder().vector("origin", ANCHOR.add(0.0D, 1.5D, 0.0D)).vector("velocity", SOUTH.multiply(3.0D)).build();
        Recorder own = run(CraftingMutationCues::bowstringSnap, 6, true, args);
        Recorder onlooker = run(CraftingMutationCues::bowstringSnap, 6, false, args);
        assertFalse(own.drewSurfaces());
        assertTrue(onlooker.drewSurfaces());
        assertEquals(List.of(Id.minecraft("entity.arrow.shoot")), own.sounds);
    }

    @Test
    void aChestShrugDrawsNothingInFirstPersonButTheLegsStillShow() {
        Recorder chest = run(CraftingMutationCues::hellforgedShrug, 10, true, FxArgs.builder().number("height", 0.65D).build());
        Recorder legs = run(CraftingMutationCues::hellforgedShrug, 10, false, FxArgs.builder().number("height", 0.4D).build());
        assertFalse(chest.drewSurfaces());
        assertTrue(chest.drawn.isEmpty());
        assertEquals(List.of(Id.minecraft("block.fire.extinguish")), chest.sounds);
        assertTrue(legs.drewSurfaces());
    }

    @Test
    void aWitherShrugThrowsNoFlame() {
        Recorder wither = run(CraftingMutationCues::hellforgedShrug, 10, false,
                FxArgs.builder().number("height", 0.4D).flag("wither", true).build());
        assertEquals(List.of(Id.minecraft("block.soul_soil.hit")), wither.sounds);
        assertTrue(wither.drawn.stream().noneMatch((Drawn one) -> one.type().path().contains("flame")));
    }

    @Test
    void aLaterVolleyAxeLeavesLaterWithOneWhoosh() {
        Recorder third = run(CraftingMutationCues::axeVolley, 12, false,
                FxArgs.builder().vector("direction", SOUTH).integer("index", 2).id("item", Id.minecraft("iron_axe")).build());
        assertEquals(List.of(Id.minecraft("entity.player.attack.sweep")), third.sounds);
        assertTrue(third.meshes.stream().allMatch((Integer tick) -> tick >= 2));
        assertFalse(third.meshes.isEmpty());
    }

    @Test
    void theWoundSpringRingOpensToABroadBand() {
        Recorder sink = new Recorder();
        CraftingMutationCues.woundSpring(new CueKit(sink, 3, 6, true, ANCHOR, FxArgs.builder().vector("direction", SOUTH).build(),
                7, Id.adapt("crafting"), new Random(3)));
        Vec3 behind = ANCHOR.add(0.0D, 0.9D, -0.5D);
        double inner = Double.MAX_VALUE;
        double outer = 0.0D;
        WorldMeshes.show("ring", sink.shapes.getFirst());
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                double reach = new Vec3(v[at], v[at + 1], v[at + 2]).distance(behind);
                inner = Math.min(inner, reach);
                outer = Math.max(outer, reach);
            }
        }
        assertEquals(0.42D, inner, 0.005D);
        assertEquals(0.62D, outer, 0.005D);
    }

    @Test
    void theWoundSpringRingStaysWhereItWasWoundWhileTheBodyDashesOn() {
        Vec3 wound = ANCHOR.add(0.0D, 0.9D, -0.5D);
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).vector("contact", wound).build();
        for (int age = 0; age < 6; age++) {
            Recorder sink = new Recorder();
            CraftingMutationCues.woundSpring(new CueKit(sink, age, 6, true, ANCHOR.add(0.0D, 0.0D, 0.8D * age), args,
                    7, Id.adapt("crafting"), new Random(3)));
            WorldMeshes.clear();
            WorldMeshes.show("ring", sink.shapes.getFirst());
            int corners = 0;
            for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
                float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
                for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                    assertEquals(wound.z(), v[at + 2], 0.001D, "age " + age);
                    corners++;
                }
            }
            assertTrue(corners > 0, "age " + age);
        }
    }

    @Test
    void takingUpTheHaftScrapesButASwingOnlySweeps() {
        Recorder held = run(CraftingMutationCues::balancedHaft, 6, false,
                FxArgs.builder().flag("swing", false).id("item", Id.minecraft("iron_axe")).vector("direction", SOUTH).build());
        Recorder swing = run(CraftingMutationCues::balancedHaft, 6, false,
                FxArgs.builder().flag("swing", true).id("item", Id.minecraft("iron_axe")).vector("direction", SOUTH).build());
        assertEquals(List.of(Id.minecraft("item.axe.scrape")), held.sounds);
        assertTrue(swing.sounds.isEmpty());
        assertFalse(swing.meshes.isEmpty());
    }

    @Test
    void aTornPieceRipsAndOnlyADroppedOneClatters() {
        Recorder dropped = run(CraftingMutationCues::unmakingBlow, 8, false, FxArgs.builder().id("item", Id.minecraft("iron_chestplate"))
                .vector("direction", SOUTH).flag("torn", true).flag("dropped", true).build());
        Recorder worn = run(CraftingMutationCues::unmakingBlow, 8, false, FxArgs.builder().id("item", Id.minecraft("iron_chestplate"))
                .vector("direction", SOUTH).flag("torn", false).flag("dropped", false).build());
        assertEquals(List.of(Id.minecraft("item.shield.break"), Id.minecraft("item.armor.equip_iron")), dropped.sounds);
        assertEquals(List.of(Id.minecraft("item.shield.break")), worn.sounds);
        assertTrue(dropped.drawn.size() > worn.drawn.size());
    }

    @Test
    void theStitchedRingIsGoneByTheFourthTickWithOneStitchPerStep() {
        Recorder ring = run(CraftingMutationCues::stitchedCombo, 5, false,
                FxArgs.builder().integer("steps", 2).vector("direction", SOUTH).build());
        assertEquals(3L, ring.meshes.stream().filter((Integer tick) -> tick == 0).count());
        assertTrue(ring.meshes.stream().allMatch((Integer tick) -> tick <= 3));
        assertEquals(List.of(Id.minecraft("block.wool.hit")), ring.sounds);
    }

    @Test
    void eachPieceOfTackPlaysItsOwnEquipSound() {
        assertEquals(Id.minecraft("entity.horse.armor"), CraftingMutationCues.tackSound(Id.minecraft("golden_horse_armor"), Id.minecraft("horse")));
        assertEquals(Id.minecraft("item.armor.equip_wolf"), CraftingMutationCues.tackSound(Id.minecraft("wolf_armor"), Id.minecraft("wolf")));
        assertEquals(Id.minecraft("entity.pig.saddle"), CraftingMutationCues.tackSound(Id.minecraft("saddle"), Id.minecraft("pig")));
        assertEquals(Id.minecraft("entity.horse.saddle"), CraftingMutationCues.tackSound(null, Id.minecraft("mule")));
    }

    @Test
    void theSoundOnlyCuesDrawNothing() {
        for (CueSet.Drawing drawing : List.<CueSet.Drawing>of(CraftingMutationCues::hellforgedTake,
                CraftingMutationCues::bowstringForged)) {
            Recorder sink = run(drawing, 8, false, FxArgs.EMPTY);
            assertFalse(sink.drewSurfaces());
            assertTrue(sink.drawn.isEmpty());
            assertEquals(2, sink.sounds.size());
        }
    }

    @Test
    void aFarChalkPointDrawsALineFromTheHandAndTicksOnceNearTheHand() {
        Vec3 hand = new Vec3(0.0D, 1.3D, 0.0D);
        Recorder far = run(CraftingMutationCues::surveyorsReach, 10, false,
                FxArgs.builder().vector("at", new Vec3(0.0D, 1.0D, 60.0D)).vector("normal", Vec3.UP).vector("from", hand).build());
        assertTrue(far.drewSurfaces());
        assertTrue(far.meshes.stream().anyMatch((Integer tick) -> tick >= 5));
        assertEquals(List.of(Id.minecraft("block.stone.hit")), far.sounds);
    }

    @Test
    void billOfMaterialsCrumbsFlyBothWaysAndTheLidSoundsBracketThem() {
        for (boolean back : new boolean[]{false, true}) {
            Recorder flight = run(CraftingMutationCues::billOfMaterials, 10, false,
                    FxArgs.builder().vector("from", new Vec3(0.0D, 1.0D, 6.0D)).vector("to", new Vec3(0.0D, 1.0D, 0.0D))
                            .flag("back", back).id("block", Id.minecraft("stone")).build());
            assertTrue(flight.drewSurfaces());
            assertEquals(List.of(Id.minecraft("block.chest.open"), Id.minecraft("block.chest.close")), flight.sounds);
        }
    }
}
