package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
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
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetherLaneCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);
    private static final Id CRIMSON = Id.minecraft("crimson_fungus");
    private static final LongSupplier GAME_CLOCK = NetherFootCues.clock;

    private record Drawn(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private record Heard(Id sound, float volume) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();
        private final List<WorldMeshes.Mesh> meshes = new ArrayList<>();
        private final List<Heard> heard = new ArrayList<>();
        private final Map<UUID, Vec3> positions = new HashMap<>();
        private final List<Id> items = new ArrayList<>();
        private Vec3 motion = Vec3.ZERO;
        private Vec3 look = new Vec3(0.0D, 0.0D, 1.0D);
        private boolean firstPerson;
        private boolean lava;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(new Drawn(spec, new Vec3(x, y, z), new Vec3(vx, vy, vz)));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            heard.add(new Heard(sound, volume));
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(mesh);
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
            return positions.get(entity);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return firstPerson;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y == 63 ? 64.0D : Double.NaN;
        }

        @Override
        public CueKit.Fluid fluid(int x, int y, int z) {
            return lava && y == 63 ? new CueKit.Fluid(Id.minecraft("lava"), 1.0D) : null;
        }

        @Override
        public ParticleSpec item(Id type) {
            items.add(type);
            return ParticleSpec.of(Id.minecraft("item"));
        }
    }

    private static Recorder run(Consumer<CueKit> cue, int age, int lifetime, FxArgs args, Consumer<Recorder> setup) {
        Recorder recorder = new Recorder();
        setup.accept(recorder);
        cue.accept(new CueKit(recorder, age, lifetime, true, ANCHOR, args, 7, Id.adapt("nether"), new Random(age)));
        return recorder;
    }

    private static Recorder run(Consumer<CueKit> cue, int age, int lifetime, FxArgs args) {
        return run(cue, age, lifetime, args, (Recorder r) -> {
        });
    }

    private static boolean heard(Recorder recorder, String sound) {
        return recorder.heard.stream().anyMatch((Heard h) -> h.sound().equals(Id.parse(sound)));
    }

    @AfterEach
    void forget() {
        NetherFootCues.forgetPets();
        NetherFootCues.clock = GAME_CLOCK;
    }

    @Test
    void lavaStepHeartDrawsInToNothingByThreeFifthsOfTheCrust() {
        assertTrue(NetherFootCues.heart(NetherFootCues.STEP_SIZE, 20, 0) > 0.0D);
        assertTrue(NetherFootCues.heart(NetherFootCues.STEP_SIZE, 20, 6) < NetherFootCues.heart(NetherFootCues.STEP_SIZE, 20, 0));
        assertEquals(0.0D, NetherFootCues.heart(NetherFootCues.STEP_SIZE, 20, 12));
    }

    @Test
    void lavaStepLaysCrustAndHeartThenSinksAway() {
        FxArgs args = FxArgs.builder().number("yaw", 30.0D).integer("crustTicks", 20).build();
        Recorder fresh = run(NetherFootCues::lavaStep, 0, 26, args);
        assertEquals(2, fresh.meshes.size());
        assertEquals(1, fresh.drawn.size());
        assertTrue(heard(fresh, "minecraft:block.basalt.step"));
        assertEquals(1, run(NetherFootCues::lavaStep, 15, 26, args).meshes.size());
        assertEquals(0, run(NetherFootCues::lavaStep, 26, 26, args).meshes.size());
    }

    @Test
    void lavaFootingFadesOutAsTheWalkerMoves() {
        assertEquals(1.0D, NetherFootCues.footingAlpha(0.0D));
        assertEquals(0.0D, NetherFootCues.footingAlpha(NetherFootCues.FOOTING_SPEED));
        assertEquals(2, run(NetherFootCues::footing, 3, 20, FxArgs.EMPTY).meshes.size());
        assertEquals(0, run(NetherFootCues::footing, 3, 20, FxArgs.EMPTY, (Recorder r) -> r.motion = new Vec3(0.2D, 0.0D, 0.0D)).meshes.size());
    }

    @Test
    void hellwalkerSoulStepDrawsTwoPrintsAndASoulSandStep() {
        Recorder recorder = run(NetherFootCues::soulStep, 0, 12, FxArgs.builder().number("yaw", 90.0D).build());
        assertEquals(2, recorder.meshes.size());
        assertEquals(2, recorder.drawn.size());
        assertTrue(heard(recorder, "minecraft:block.soul_sand.step"));
    }

    @Test
    void lavaLeashLaysCrustOnlyWhereThePetWalksOnLava() {
        UUID pet = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        long[] now = {100L};
        NetherFootCues.clock = () -> now[0];
        FxArgs args = FxArgs.builder().entity("pet", pet).entity("owner", owner).integer("ticks", 40).build();
        Recorder dry = run(NetherFootCues::leash, 0, 40, args, (Recorder r) -> {
            r.positions.put(pet, ANCHOR);
            r.positions.put(owner, ANCHOR.add(-3.0D, 0.0D, 0.0D));
        });
        Recorder wet = run(NetherFootCues::leash, 0, 40, args, (Recorder r) -> {
            r.lava = true;
            r.positions.put(pet, ANCHOR);
            r.positions.put(owner, ANCHOR.add(-3.0D, 0.0D, 0.0D));
        });
        assertTrue(wet.meshes.size() > dry.meshes.size());
        assertTrue(heard(wet, "minecraft:block.basalt.step"));
        assertFalse(heard(dry, "minecraft:block.basalt.step"));
    }

    @Test
    void leechEmbersPeelFromTheSourceTowardTheChest() {
        UUID source = UUID.randomUUID();
        Vec3 burning = ANCHOR.add(3.0D, 0.0D, 0.0D);
        Recorder recorder = run(NetherStrikeCues::leech, 0, 12, FxArgs.builder().flag("defensive", false).entity("source", source).build(),
                (Recorder r) -> r.positions.put(source, burning));
        assertFalse(recorder.drawn.isEmpty());
        Drawn ember = recorder.drawn.get(0);
        assertTrue(Math.abs(ember.at().x() - burning.x()) < 1.0D);
        assertTrue(ember.velocity().x() < 0.0D);
        assertTrue(recorder.meshes.isEmpty());
    }

    @Test
    void defensiveLeechLiftsAnEmberBandFromTheFeet() {
        Recorder recorder = run(NetherStrikeCues::leech, 0, 12, FxArgs.builder().flag("defensive", true).build());
        assertEquals(1, recorder.meshes.size());
        assertTrue(recorder.drawn.stream().allMatch((Drawn d) -> d.at().y() < ANCHOR.y() + 0.2D));
    }

    @Test
    void fungusBiteDropsCrumbsOfTheEatenItemFromTheMouth() {
        Id warped = Id.minecraft("warped_fungus");
        Recorder recorder = run(NetherStrikeCues::fungusBite, 0, 8, FxArgs.builder().id("item", warped)
                .vector("direction", new Vec3(0.0D, 0.0D, 1.0D)).build());
        assertEquals(List.of(warped), recorder.items);
        Drawn crumb = recorder.drawn.get(0);
        assertEquals(ANCHOR.y() + NetherStrikeCues.MOUTH, crumb.at().y(), 1.0E-9D);
        assertTrue(crumb.at().z() > ANCHOR.z());
    }

    @Test
    void fungusBiteInFirstPersonFallsFromTheHandNotTheEye() {
        Recorder recorder = run(NetherStrikeCues::fungusBite, 0, 8, FxArgs.builder().id("item", CRIMSON).build(),
                (Recorder r) -> r.firstPerson = true);
        Drawn crumb = recorder.drawn.get(0);
        assertTrue(crumb.at().y() < ANCHOR.y() + 1.3D);
    }

    @Test
    void fireWardEmbersStartAtShoulderHeightWithNoMesh() {
        Recorder recorder = run(NetherStrikeCues::fireWard, 0, 10, FxArgs.EMPTY);
        assertTrue(recorder.meshes.isEmpty());
        assertEquals(ANCHOR.y() + NetherStrikeCues.SHOULDER, recorder.drawn.get(0).at().y(), 1.0E-9D);
    }

    @Test
    void striderChargeRingGrowsWithSpeed() {
        assertTrue(NetherStrikeCues.ringReach(1.0D) > NetherStrikeCues.ringReach(0.0D));
        assertEquals(0.6D, NetherStrikeCues.ringReach(0.0D), 1.0E-9D);
        Recorder recorder = run(NetherStrikeCues::striderCharge, 0, 8, FxArgs.builder().number("speed", 1.0D)
                .vector("direction", new Vec3(1.0D, 0.0D, 0.0D)).build());
        assertFalse(recorder.drawn.isEmpty());
        assertTrue(recorder.drawn.stream().mapToDouble((Drawn d) -> d.velocity().x()).sum() > 0.0D);
        assertFalse(heard(recorder, "minecraft:entity.strider.happy"));
    }

    @Test
    void hellfireVolleyTailLengthensWithSpeed() {
        assertTrue(NetherStrikeCues.tailLength(1.5D) > NetherStrikeCues.tailLength(1.0D));
    }

    @Test
    void hellfireBurstMarksTheGroundOrBurstsInTheAir() {
        Recorder grounded = run(NetherStrikeCues::hellfireBurst, 0, 12, FxArgs.builder().number("radius", 3.0D).flag("grounded", true).build());
        Recorder airborne = run(NetherStrikeCues::hellfireBurst, 0, 12, FxArgs.builder().number("radius", 3.0D).flag("grounded", false).build());
        assertTrue(grounded.drawn.isEmpty());
        assertFalse(grounded.meshes.isEmpty());
        assertFalse(airborne.drawn.isEmpty());
        assertEquals(1, airborne.meshes.size());
    }

    @Test
    void brokerBonusAddsAGroundRingAndACheerOnlyWhenRare() {
        Recorder plain = run(NetherFindCues::brokerBonus, 0, 10, FxArgs.builder().flag("rare", false).build());
        Recorder rare = run(NetherFindCues::brokerBonus, 0, 10, FxArgs.builder().flag("rare", true).build());
        assertEquals(plain.meshes.size() + 1, rare.meshes.size());
        assertTrue(heard(rare, "minecraft:entity.piglin.celebrate"));
        assertFalse(heard(plain, "minecraft:entity.piglin.celebrate"));
        assertTrue(plain.drawn.isEmpty());
    }

    @Test
    void dropGlowWaitsForTheDropAndNeverDrawsAtTheBlock() {
        UUID drop = UUID.randomUUID();
        FxArgs args = FxArgs.builder().entity("drop", drop).build();
        Recorder unresolved = run(NetherFindCues::brickMasonDrop, 0, 14, args);
        assertTrue(unresolved.meshes.isEmpty());
        Recorder resolved = run(NetherFindCues::brickMasonDrop, 0, 14, args, (Recorder r) -> r.positions.put(drop, ANCHOR.add(1.0D, 0.0D, 0.0D)));
        assertEquals(1, resolved.meshes.size());
        FxArgs ore = FxArgs.builder().entity("drop", drop).id("block", Id.minecraft("nether_gold_ore")).build();
        int chipsOnly = run(NetherFindCues::forgeHandsDrop, 0, 14, ore).meshes.size();
        int withGlow = run(NetherFindCues::forgeHandsDrop, 0, 14, ore, (Recorder r) -> r.positions.put(drop, ANCHOR.add(1.0D, 0.0D, 0.0D))).meshes.size();
        assertEquals(chipsOnly + 1, withGlow);
    }
}
