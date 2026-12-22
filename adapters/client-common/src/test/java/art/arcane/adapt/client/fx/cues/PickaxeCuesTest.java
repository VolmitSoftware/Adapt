package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PickaxeCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);

    private record Drawn(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();
        private final List<WorldMeshes.Mesh> meshes = new ArrayList<>();
        private final List<Id> heard = new ArrayList<>();
        private final Map<UUID, Vec3> positions = new HashMap<>();
        private Vec3 look = NORTH;
        private boolean firstPerson;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(new Drawn(spec, new Vec3(x, y, z), new Vec3(vx, vy, vz)));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            heard.add(sound);
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.Mesh first = frames.apply(0);
            if (first != null) {
                meshes.add(first);
            }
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
    }

    private static Recorder run(Consumer<CueKit> cue, int age, int lifetime, FxArgs args, Consumer<Recorder> setup) {
        Recorder recorder = new Recorder();
        setup.accept(recorder);
        cue.accept(new CueKit(recorder, age, lifetime, true, ANCHOR, args, 7, Id.adapt("pickaxe"), new Random(age)));
        return recorder;
    }

    private static Recorder run(Consumer<CueKit> cue, int age, int lifetime, FxArgs args) {
        return run(cue, age, lifetime, args, (Recorder r) -> {
        });
    }

    /** Runs every tick of the cue and reports whether any tick drew a mesh. */
    private static boolean drawsAMesh(Consumer<CueKit> cue, int lifetime, FxArgs args) {
        for (int age = 0; age < lifetime; age++) {
            if (!run(cue, age, lifetime, args).meshes.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean heard(Recorder recorder, String sound) {
        return recorder.heard.contains(Id.parse(sound));
    }

    @Test
    void everyPickaxeRowCueDrawsGeometry() {
        assertTrue(drawsAMesh(PickaxeToolCues::rewind, 20, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeToolCues::tearSwap, 8, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeToolCues::sharedPact, 12, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeToolCues::pactSnap, 12, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeToolCues::pactBand, 6, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeToolCues::bloodThread, 12, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeToolCues::stoneDustArms, 10, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeToolCues::orbGather, 10, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeBlockingCues::bulwarkBlock, 8, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeBlockingCues::quarriedWall, 14, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeBlockingCues::orePlate, 8, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::cragbite, 10, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::cragbite, 10, FxArgs.builder().flag("vault", true).build()));
        assertTrue(drawsAMesh(PickaxeFaceCues::tunnelSprint, 8, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::seamHook, 12, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::shaftCrumb, 10, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::shaftFall, 80, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::shaftLand, 12, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeKineticsCues::rockhammer, 16, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeKineticsCues::titanBore, 12, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::enderStow, 10, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::endStoneRush, 10, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::fracture, 12, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::polishGlint, 14, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::pitSnap, 10, FxArgs.EMPTY));
        assertTrue(drawsAMesh(PickaxeFaceCues::orbStreak, 6, FxArgs.EMPTY));
    }

    @Test
    void rockhammerGathersOnTheMaceThenHeavesTheMoundAndTheTitanFanOutsizesThePocketFan() {
        FxArgs charge = FxArgs.builder().integer("phase", 0).build();
        assertTrue(drawsAMesh(PickaxeKineticsCues::rockhammer, 16, charge));
        assertTrue(heard(run(PickaxeKineticsCues::rockhammer, 0, 16, charge), "minecraft:block.respawn_anchor.charge"));
        assertTrue(heard(run(PickaxeKineticsCues::rockhammer, 0, 16, FxArgs.EMPTY), "minecraft:item.mace.smash_ground_heavy"));
        FxArgs titan = FxArgs.builder().flag("titan", true).integer("width", 5).integer("height", 5).build();
        FxArgs pocket = FxArgs.builder().integer("width", 1).integer("height", 1).build();
        int wide = run(PickaxeKineticsCues::titanBore, 0, 12, titan).drawn.size();
        int narrow = run(PickaxeKineticsCues::titanBore, 0, 12, pocket).drawn.size();
        assertTrue(wide > narrow);
    }

    @Test
    void theRewindHandTurnsOneFullTurnBackwardsAndGrainsScaleWithTheWear() {
        assertEquals(-360.0D, PickaxeToolCues.rewindHandDegrees(14), 1.0E-9D);
        assertEquals(0.0D, PickaxeToolCues.rewindHandDegrees(0), 1.0E-9D);
        assertEquals(3, PickaxeToolCues.rewindGrains(1));
        assertTrue(PickaxeToolCues.rewindGrains(40) > PickaxeToolCues.rewindGrains(4));
        Recorder rewind = run(PickaxeToolCues::rewind, 0, 20, FxArgs.EMPTY);
        assertTrue(heard(rewind, "minecraft:block.lever.click"));
        assertFalse(heard(rewind, "minecraft:block.note_block.hat"));
    }

    @Test
    void theStowTearIsOpenMidFlightAndShutOnTheLastTick() {
        assertTrue(PickaxeFaceCues.stowOpen(5, 10) > 0.9D);
        assertEquals(0.0D, PickaxeFaceCues.stowOpen(9, 10), 1.0E-9D);
        Recorder close = run(PickaxeFaceCues::enderStow, 7, 10, FxArgs.builder().integer("ticks", 10).build());
        assertTrue(heard(close, "minecraft:block.ender_chest.close"));
    }

    @Test
    void theBulwarkImpactLiesOutFromTheAnchorTowardTheAttacker() {
        Vec3 impact = PickaxeBlockingCues.impact(ANCHOR, NORTH);
        assertEquals(ANCHOR.y(), impact.y(), 1.0E-9D);
        assertTrue(impact.subtract(ANCHOR).dot(NORTH) > 0.5D);
    }

    @Test
    void theQuarriedWallGrindsTheRockInThenReturnsTheShield() {
        FxArgs closing = FxArgs.builder().id("block", Id.minecraft("deepslate")).vector("center", ANCHOR.add(0.0D, 0.0D, -2.0D))
            .vector("direction", NORTH).integer("width", 3).integer("height", 3).build();
        assertTrue(heard(run(PickaxeBlockingCues::quarriedWall, 0, 14, closing), "minecraft:block.deepslate.place"));
        Recorder home = run(PickaxeBlockingCues::quarriedWall, PickaxeBlockingCues.EQUIP_TICK, 14, closing);
        assertTrue(heard(home, "minecraft:item.armor.equip_generic"));
        assertFalse(heard(home, "minecraft:block.deepslate.place"));
    }

    @Test
    void theOrePlateRingsLowOnTheFirstTickOnly() {
        FxArgs hit = FxArgs.builder().id("block", Id.minecraft("diamond_ore")).vector("direction", NORTH).build();
        assertTrue(heard(run(PickaxeBlockingCues::orePlate, 0, 8, hit), "minecraft:block.anvil.land"));
        assertFalse(heard(run(PickaxeBlockingCues::orePlate, 3, 8, hit), "minecraft:block.anvil.land"));
    }

    @Test
    void theCragbiteGripTapsStoneAndTheVaultPuffsWithoutAHit() {
        Recorder grip = run(PickaxeFaceCues::cragbite, 0, 10, FxArgs.builder().id("block", Id.minecraft("deepslate")).build());
        assertTrue(heard(grip, "minecraft:block.stone.hit"));
        Recorder vault = run(PickaxeFaceCues::cragbite, 0, 10, FxArgs.builder().flag("vault", true).build());
        assertTrue(heard(vault, "minecraft:entity.player.attack.nodamage"));
        assertFalse(heard(vault, "minecraft:block.stone.hit"));
    }

    @Test
    void theGripSitsAtHandHeightOnTheFaceBehindTheClimber() {
        Vec3 normal = new Vec3(0.0D, 0.0D, -1.0D);
        Vec3 grip = PickaxeFaceCues.gripPoint(ANCHOR, normal);
        assertEquals(ANCHOR.y() + 1.2D, grip.y(), 1.0E-9D);
        assertTrue(grip.z() > ANCHOR.z());
    }

    @Test
    void theTunnelSprintCrumbleRisesWithTheBlocksBroken() {
        Recorder one = run(PickaxeFaceCues::tunnelSprint, 0, 8, FxArgs.builder().integer("count", 1).build());
        assertTrue(heard(one, "minecraft:block.stone.break"));
    }

    @Test
    void theSeamHookBreaksAtTheFarEndAfterTheLineReachesIt() {
        FxArgs args = FxArgs.builder().vector("to", ANCHOR.add(0.0D, 1.0D, 10.0D)).flag("ore", true).build();
        assertFalse(heard(run(PickaxeFaceCues::seamHook, 0, 12, args), "minecraft:block.stone.break"));
        assertTrue(heard(run(PickaxeFaceCues::seamHook, 3, 12, args), "minecraft:block.stone.break"));
    }

    @Test
    void obsidianRushNoLongerDrainsARespawnAnchor() {
        Recorder surge = run(PickaxeFaceCues::fracture, 0, 12, FxArgs.builder().flag("surge", true).build());
        Recorder chip = run(PickaxeFaceCues::fracture, 0, 12, FxArgs.EMPTY);
        assertTrue(heard(surge, "minecraft:block.glass.hit"));
        assertTrue(heard(chip, "minecraft:block.glass.break"));
        assertFalse(heard(surge, "minecraft:block.respawn_anchor.deplete"));
        assertFalse(heard(chip, "minecraft:block.respawn_anchor.deplete"));
        assertEquals(4, surge.meshes.size());
        assertEquals(6, chip.meshes.size());
    }

    @Test
    void warmGripFlecksStartOnTheStruckFace() {
        Recorder bite = run(PickaxeFaceCues::warmGripBite, 0, 6, FxArgs.builder().vector("direction", NORTH).build());
        Vec3 face = ANCHOR.subtract(NORTH.multiply(0.5D));
        assertEquals(2, bite.drawn.size());
        for (Drawn fleck : bite.drawn) {
            assertTrue(fleck.at().distance(face) <= 0.26D);
            assertTrue(fleck.velocity().y() < 0.0D);
        }
    }

    @Test
    void thePitSnapPlaysTheFloorsBreakAndBloodFallsIntoTheHole() {
        Recorder snap = run(PickaxeFaceCues::pitSnap, 0, 10, FxArgs.builder().id("sound", Id.minecraft("block.deepslate.break")).build());
        assertTrue(heard(snap, "minecraft:block.deepslate.break"));
        assertFalse(heard(snap, "minecraft:block.gravel.break"));
        assertNull(PickaxeFaceCues.pitDrop(ANCHOR, 0, 1));
        Vec3 late = PickaxeFaceCues.pitDrop(ANCHOR, 0, 9);
        assertTrue(late.y() < ANCHOR.y());
        assertTrue(late.y() >= ANCHOR.y() - 0.95D);
    }

    @Test
    void theHealThreadWithoutAPetDoesNotThrow() {
        for (int age = 0; age < 16; age++) {
            run(PickaxeToolCues::healThread, age, 16, FxArgs.EMPTY);
        }
        UUID pet = UUID.randomUUID();
        Recorder arrived = run(PickaxeToolCues::healThread, 6, 16, FxArgs.builder().entity("target", pet).build(),
            (Recorder r) -> r.positions.put(pet, ANCHOR.add(2.0D, 0.0D, 2.0D)));
        assertTrue(heard(arrived, "minecraft:block.tripwire.attach"));
    }

    @Test
    void theStoneDustArmsPlayTheWrappedFistNotIronArmour() {
        Recorder arms = run(PickaxeToolCues::stoneDustArms, 0, 10, FxArgs.EMPTY);
        assertTrue(heard(arms, "minecraft:block.wool.hit"));
        assertFalse(heard(arms, "minecraft:item.armor.equip_iron"));
    }
}
