package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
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
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockingCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);
    private static final Vec3 NORTH = new Vec3(0, 0, 1);
    private static final UUID OTHER = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();

    private record Heard(String sound, Vec3 at, int tick) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Heard> heard = new ArrayList<>();
        private final Map<UUID, Vec3> positions = new HashMap<>();
        private int particles;
        private int tick;
        private boolean firstPerson;
        private boolean self;
        private UUID selfEntity;
        private CueKit.Camera camera;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles++;
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            heard.add(new Heard(sound.toString(), at, tick));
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
            return positions.get(entity);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return firstPerson;
        }

        @Override
        public boolean self(int entityId) {
            return self;
        }

        @Override
        public boolean self(UUID entity) {
            return entity.equals(selfEntity);
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.show(key, frames.apply(0));
        }

        boolean heard(String sound) {
            return heard.stream().anyMatch(h -> h.sound().equals(sound));
        }

        boolean heard(String sound, int at) {
            return heard.stream().anyMatch(h -> h.sound().equals(sound) && h.tick() == at);
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static List<Vec3> vertices() {
        List<Vec3> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(v[at], v[at + 1], v[at + 2]));
            }
        }
        return points;
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, FxArgs args) {
        return new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("blocking"), new Random(5));
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, FxArgs args, int entityId) {
        return new CueKit(sink, age, lifetime, false, ANCHOR, args, entityId, Id.adapt("blocking"), new Random(5));
    }

    /** Runs {@code drawing} for every tick, clearing meshes between ticks, and hands each tick's vertices to {@code check}. */
    private static void play(Recorder sink, int lifetime, FxArgs args, CueSet.Drawing drawing, TickCheck check) {
        for (int age = 0; age < lifetime; age++) {
            WorldMeshes.clear();
            sink.tick = age;
            CueKit k = kit(sink, age, lifetime, args);
            drawing.draw(k);
            check.at(age, k, vertices());
        }
    }

    @FunctionalInterface
    private interface TickCheck {
        void at(int age, CueKit k, List<Vec3> points);
    }

    private static Vec3 shield(Vec3 facing) {
        return ANCHOR.add(0.0D, FxAnchors.SHIELD_HEIGHT, 0.0D).add(facing.multiply(FxAnchors.SHIELD_FORWARD))
                .add(CueKit.side(facing).multiply(-FxAnchors.SHIELD_SIDE));
    }

    private static Recorder firstPerson() {
        Recorder sink = new Recorder();
        sink.firstPerson = true;
        sink.camera = new CueKit.Camera(new UiCamera(ANCHOR.x(), ANCHOR.y() + 1.62D, ANCHOR.z(), 0.0F, 0.0F, 70.0D), 1920, 1080, true);
        return sink;
    }

    private static void noCentreAfterFourTicks(int age, CueKit k, List<Vec3> points) {
        if (age < 4) {
            return;
        }
        for (Vec3 point : points) {
            boolean nearEye = point.distance(k.camera().position()) < 2.0D;
            assertFalse(nearEye && k.inCentreThird(point), "age " + age + " point " + point);
        }
    }

    @Test
    void parryFlashesAWardOnTheShieldAtOffHandHeightNotAtTheEye() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().vector("dir", NORTH).integer("hitstop", 3).build();
        Vec3 shield = shield(NORTH);
        play(sink, 8, args, BlockingCues::parry, (age, k, points) -> {
            if (age == 1) {
                assertFalse(points.isEmpty());
                for (Vec3 point : points) {
                    assertTrue(point.distance(shield) < 0.6D, point.toString());
                }
            }
        });
        assertTrue(sink.heard("minecraft:item.shield.block", 0));
        assertTrue(sink.heard("minecraft:block.bell.use", 0));
    }

    @Test
    void parryHoldsOnTheShieldPastTheOldQuarterSecondAndStaysOffTheAttacker() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().vector("dir", NORTH).integer("hitstop", 3).build();
        Vec3 shield = shield(NORTH);
        Vec3 attacker = ANCHOR.add(NORTH.multiply(2.5D)).add(0.0D, 1.2D, 0.0D);
        play(sink, BlockingCues.PARRY_TICKS, args, BlockingCues::parry, (age, k, points) -> {
            if (age == 9) {
                assertFalse(points.isEmpty());
            }
            for (Vec3 point : points) {
                assertTrue(point.distance(attacker) > 1.2D, "age " + age + " point " + point);
            }
        });
        assertTrue(BlockingCues.wardFlare(8, 3) > 0.0D);
        assertTrue(BlockingCues.wardFlare(BlockingCues.WARD_GONE, 3) == 0.0D);
    }

    @Test
    void firstPersonCuesKeepTheCentreClear() {
        FxArgs args = FxArgs.builder().vector("dir", NORTH).integer("hitstop", 3).flag("melee", true).flag("set", true)
                .vector(CueKit.CONTACT, ANCHOR.add(0, 1.2, 2.5)).build();
        play(firstPerson(), 8, args, BlockingCues::parry, BlockingCuesTest::noCentreAfterFourTicks);
        play(firstPerson(), 8, args, BlockingCues::mirrorGuard, BlockingCuesTest::noCentreAfterFourTicks);
        play(firstPerson(), 10, args, BlockingHitCues::soften, BlockingCuesTest::noCentreAfterFourTicks);
        play(firstPerson(), 12, args, BlockingHitCues::marrowRim, BlockingCuesTest::noCentreAfterFourTicks);
    }

    @Test
    void theInterposePlateStaysOnTheRaisedShieldInFirstPerson() {
        FxArgs args = FxArgs.builder().vector("to", ANCHOR.add(0, 0, 4)).build();
        Recorder atEye = firstPerson();
        atEye.camera = new CueKit.Camera(new UiCamera(ANCHOR.x(), ANCHOR.y(), ANCHOR.z(), 0.0F, 0.0F, 70.0D), 1920, 1080, true);
        play(atEye, 6, args, BlockingCues::interpose, (age, k, points) -> {
            for (Vec3 point : points) {
                boolean near = point.distance(k.camera().position()) < 0.4D;
                assertFalse(near && k.inCentreThird(point), "age " + age + " point " + point);
            }
        });
    }

    @Test
    void whatTheRimPaysShowsBesideTheRaisedShieldInFirstPerson() {
        FxArgs args = FxArgs.builder().vector("direction", NORTH).vector("dir", NORTH).integer("stage", 2).number("fill", 1.0D).build();
        TickCheck beside = (age, k, points) -> {
            Vec3 shield = k.handView(false);
            double across = k.handView(true).subtract(shield).dot(k.camera().right());
            for (Vec3 point : points) {
                assertTrue(point.subtract(shield).dot(k.camera().right()) / across > 0.5D, "age " + age + " point " + point);
            }
        };
        play(firstPerson(), 4, args, BlockingPickaxeCues::rubbleGuard, beside);
        play(firstPerson(), 1, args, BlockingHitCues::marrowRim, beside);
        FxArgs stored = FxArgs.builder().integer("phase", 0).number("charge", 1.0D).vector("dir", NORTH).build();
        play(firstPerson(), 6, stored, BlockingKineticsCues::recoil, (int age, CueKit k, List<Vec3> points) -> {
            assertFalse(points.isEmpty(), "age " + age);
            beside.at(age, k, points);
        });
    }

    @Test
    void theRecoilRimLiesFullSizeOnTheShieldForEveryoneElse() {
        FxArgs stored = FxArgs.builder().integer("phase", 0).number("charge", 1.0D).vector("dir", NORTH).build();
        play(new Recorder(), 6, stored, BlockingKineticsCues::recoil, (int age, CueKit k, List<Vec3> points) -> {
            Vec3 face = shield(NORTH).add(NORTH.multiply(0.05D));
            assertFalse(points.isEmpty(), "age " + age);
            for (Vec3 point : points) {
                double out = point.distance(face);
                assertTrue(out > BlockingCues.RIM_INNER - 0.01D && out < BlockingCues.RIM_OUTER + 0.01D, "age " + age + " point " + point);
            }
        });
    }

    @Test
    void theBankedReleaseRingIsDrawnBesideTheRaisedShieldInFirstPerson() {
        FxArgs args = FxArgs.builder().flag("release", true).number("fill", 1.0D).build();
        play(firstPerson(), 4, args, ChronosBlockingPairCues::bankedBlows, (age, k, points) -> {
            assertTrue(points.size() >= 8, "a ring and a star at age " + age);
            Vec3 middle = Vec3.ZERO;
            for (Vec3 point : points) {
                middle = middle.add(point.multiply(1.0D / points.size()));
            }
            Vec3 shield = k.handView(false);
            double across = k.handView(true).subtract(shield).dot(k.camera().right());
            assertTrue(middle.subtract(shield).dot(k.camera().right()) / across > 0.5D, "age " + age + " middle " + middle);
        });
    }

    @Test
    void mirrorGuardMeleeLandsItsCritAtTheContactOnTickTwoAndBreaksGlassThere() {
        Recorder sink = new Recorder();
        Vec3 contact = ANCHOR.add(0, 1.2, 2.5);
        FxArgs args = FxArgs.builder().vector("dir", NORTH).flag("melee", true).vector(CueKit.CONTACT, contact).build();
        play(sink, 8, args, BlockingCues::mirrorGuard, (age, k, points) -> {
            if (age == 4) {
                assertTrue(points.stream().anyMatch(p -> p.distance(contact) < 1.2D));
            }
        });
        assertTrue(sink.heard.stream().anyMatch(h -> h.sound().equals("minecraft:entity.player.attack.crit") && h.tick() == 2
                && h.at().distance(contact) < 1.0E-6D));
    }

    @Test
    void softenFlexesAGlassFaceAtTheShield() {
        Recorder sink = new Recorder();
        Vec3 shield = shield(NORTH);
        play(sink, 10, FxArgs.builder().vector("direction", NORTH).build(), BlockingHitCues::soften, (age, k, points) -> {
            if (age == 0) {
                assertFalse(points.isEmpty());
                for (Vec3 point : points) {
                    assertTrue(point.distance(shield) < 0.5D, point.toString());
                }
            }
        });
        assertTrue(sink.heard("minecraft:item.shield.block", 0));
    }

    @Test
    void horseArmourSoundsMatchTheMetalCrafted() {
        Recorder iron = new Recorder();
        play(iron, 12, FxArgs.builder().flag("horse", true).id("result", Id.minecraft("iron_horse_armor")).build(),
                BlockingHitCues::harnessCraft, (age, k, points) -> assertTrue(points.isEmpty()));
        assertTrue(iron.heard("minecraft:block.anvil.use", 0));
        assertTrue(iron.heard("minecraft:block.anvil.use", 4));
        assertTrue(iron.heard("minecraft:item.armor.equip_iron", 8));

        Recorder leather = new Recorder();
        play(leather, 12, FxArgs.builder().flag("horse", true).id("result", Id.minecraft("leather_horse_armor")).build(),
                BlockingHitCues::harnessCraft, (age, k, points) -> {
                });
        assertTrue(leather.heard("minecraft:item.armor.equip_leather", 0));
        assertFalse(leather.heard("minecraft:block.anvil.use"));
    }

    @Test
    void netheriteShieldRingsTheAnvilThenNetheritePlate() {
        Recorder sink = new Recorder();
        play(sink, 12, FxArgs.builder().flag("netherite", true).build(), BlockingHitCues::shieldCraft, (age, k, points) -> {
        });
        assertTrue(sink.heard("minecraft:block.anvil.use", 0));
        assertTrue(sink.heard("minecraft:item.armor.equip_netherite", 8));

        Recorder basic = new Recorder();
        play(basic, 12, FxArgs.EMPTY, BlockingHitCues::shieldCraft, (age, k, points) -> {
        });
        assertTrue(basic.heard("minecraft:block.wood.place", 0));
        assertFalse(basic.heard("minecraft:block.anvil.use"));
    }

    @Test
    void marrowRimKnocksBoneOnTickThree() {
        Recorder sink = new Recorder();
        play(sink, 12, FxArgs.builder().vector("direction", NORTH).build(), BlockingHitCues::marrowRim, (age, k, points) -> {
            if (age == 1) {
                assertFalse(points.isEmpty());
            }
        });
        assertTrue(sink.heard("minecraft:block.bone_block.hit", 3));
    }

    @Test
    void ghostBoardIsDrawnOnlyForItsHolderAndItsFillRises() {
        Recorder stranger = new Recorder();
        BlockingHitCues.ghostFill(kit(stranger, 3, 1, FxArgs.builder().number("fill", 1.0D).build(), 4));
        assertTrue(vertices().isEmpty());

        Recorder holder = new Recorder();
        holder.self = true;
        BlockingHitCues.ghostFill(kit(holder, 0, 1, FxArgs.builder().number("fill", 0.0D).build(), 5));
        assertFalse(vertices().isEmpty());
        WorldMeshes.clear();
        BlockingHitCues.ghostFill(kit(holder, 1, 1, FxArgs.builder().number("fill", 1.0D).build(), 5));
        double eased = mean(vertices());
        for (int age = 2; age <= 20; age++) {
            WorldMeshes.clear();
            BlockingHitCues.ghostFill(kit(holder, age, 1, FxArgs.builder().number("fill", 1.0D).build(), 5));
        }
        double full = mean(vertices());
        assertTrue(full > eased + 0.03D, eased + " -> " + full);
    }

    private static double mean(List<Vec3> points) {
        return points.stream().mapToDouble(Vec3::y).average().orElse(Double.NaN);
    }

    @Test
    void ironCounterPunchesFromTheGolemToTheTargetInTheGolemsVoice() {
        Recorder sink = new Recorder();
        Vec3 golem = ANCHOR.add(2, 0, 0);
        Vec3 target = ANCHOR.add(2, 0, 4);
        sink.positions.put(OTHER, golem);
        sink.positions.put(SECOND, target);
        FxArgs args = FxArgs.builder().entity("golem", OTHER).entity("target", SECOND).integer("pips", 3)
                .id("body", Id.adapt("copper")).number("tall", 2.7D).build();
        play(sink, 12, args, BlockingPairCues::ironCounter, (age, k, points) -> {
            if (age == 3) {
                assertTrue(points.stream().anyMatch(p -> p.z() > golem.z() + 1.0D && p.z() < target.z() && Math.abs(p.x() - golem.x()) < 0.5D));
            }
        });
        assertTrue(sink.heard("minecraft:block.copper.place", 5));
        assertFalse(sink.heard("minecraft:entity.iron_golem.attack"));
    }

    @Test
    void anvilThrowSlamsOnTickFourAfterTheGolemsRuneLights() {
        Recorder sink = new Recorder();
        sink.positions.put(OTHER, ANCHOR.add(0, 0, -3));
        FxArgs args = FxArgs.builder().entity("golem", OTHER).flag("slam", true).vector("from", ANCHOR.add(0, 0, 4)).build();
        play(sink, 12, args, BlockingPairCues::anvilThrow, (age, k, points) -> {
            if (age == 2 || age == 5) {
                assertFalse(points.isEmpty(), "age " + age);
            }
        });
        assertTrue(sink.heard("minecraft:block.anvil.land", 4));
        assertTrue(sink.heard("minecraft:entity.iron_golem.attack", 4));
    }

    @Test
    void anvilThrowLaunchKicksUpDustAndSoundsOnceAtTheStart() {
        Recorder sink = new Recorder();
        sink.positions.put(OTHER, ANCHOR.add(0, 0, -3));
        FxArgs args = FxArgs.builder().entity("golem", OTHER).build();
        play(sink, 12, args, BlockingPairCues::anvilThrow, (age, k, points) -> {
            if (age == 2) {
                assertFalse(points.isEmpty(), "age " + age);
            }
        });
        assertTrue(sink.heard("minecraft:entity.iron_golem.attack", 0));
        assertFalse(sink.heard("minecraft:block.anvil.land"));
    }

    @Test
    void bulwarkGolemClanksFourTimesThenRepairs() {
        Recorder sink = new Recorder();
        play(sink, 16, FxArgs.builder().number("tall", 2.7D).build(), BlockingGolemancyCues::bulwarkGolem, (age, k, points) -> {
            if (age == 3 || age == 10) {
                assertFalse(points.isEmpty(), "age " + age);
            }
        });
        for (int tick : new int[]{0, 2, 4, 6}) {
            assertTrue(sink.heard("minecraft:block.anvil.place", tick), "clank " + tick);
        }
        assertTrue(sink.heard("minecraft:entity.iron_golem.repair", 9));
    }

    @Test
    void bulwarkFadeCrumblesWithASoftDeathSound() {
        Recorder sink = new Recorder();
        play(sink, 14, FxArgs.builder().number("tall", 2.7D).build(), BlockingGolemancyCues::bulwarkFade, (age, k, points) -> {
            if (age == 2) {
                assertFalse(points.isEmpty(), "age " + age);
            }
        });
        assertTrue(sink.heard("minecraft:entity.iron_golem.death", 0));
    }

    @Test
    void petInterposePlatesThePetsFlankAndShattersOnTickThree() {
        Recorder sink = new Recorder();
        Vec3 pet = ANCHOR.add(3, 0, 0);
        sink.positions.put(OTHER, pet);
        Vec3 from = pet.add(0, 1, 4);
        play(sink, 10, FxArgs.builder().entity("pet", OTHER).vector("from", from).build(), BlockingPairCues::petInterpose,
                (age, k, points) -> {
                    if (age == 1) {
                        assertTrue(points.stream().anyMatch(p -> p.distance(pet) < 1.2D && p.z() > pet.z()));
                    }
                });
        assertTrue(sink.heard("minecraft:block.glass.break", 3));
    }

    @Test
    void packCounterVoicesTheSpeciesAndLandsOnTickFour() {
        Recorder sink = new Recorder();
        sink.positions.put(OTHER, ANCHOR.add(0, 0, 3));
        play(sink, 10, FxArgs.builder().entity("target", OTHER).id("species", Id.minecraft("wolf")).build(),
                BlockingPairCues::packCounter, (age, k, points) -> {
                });
        assertTrue(sink.heard.stream().filter(h -> h.tick() == 0).count() >= 2);
        assertTrue(sink.heard("minecraft:entity.player.attack.strong", 4));
    }

    @Test
    void hiveGuardReachesTheTargetOnItsLastTickSilently() {
        Recorder sink = new Recorder();
        Vec3 target = ANCHOR.add(0, 0, 5);
        sink.positions.put(OTHER, target);
        FxArgs args = FxArgs.builder().entity("target", OTHER).integer("ticks", 8).vector("dir", NORTH).build();
        play(sink, 8, args, BlockingPairCues::hiveGuard, (age, k, points) -> {
            assertFalse(points.isEmpty());
            if (age == 7) {
                for (Vec3 point : points) {
                    assertTrue(point.distance(target.add(0, 1, 0)) < 0.3D, point.toString());
                }
            }
            if (age == 3) {
                assertTrue(points.stream().allMatch(p -> Math.abs(p.x() - ANCHOR.x()) > 0.3D));
            }
        });
        assertTrue(sink.heard.isEmpty());
    }

    @Test
    void brambleBashBurstsCanesOutOfTheGroundWithAPlaceSound() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().integer("size", 3).integer("ticks", 120).build();
        play(sink, 12, args, BlockingPairCuesB::brambleBash, (age, k, points) -> {
            if (age == 6) {
                assertFalse(points.isEmpty());
            }
        });
        assertTrue(sink.heard("minecraft:block.sweet_berry_bush.place", 0));
    }

    @Test
    void spidersParlourShootsStrandsThenLaysAWebAtTheTargetsFeet() {
        Recorder sink = new Recorder();
        Vec3 target = ANCHOR.add(0, 0, 8);
        sink.positions.put(OTHER, target);
        FxArgs args = FxArgs.builder().entity("target", OTHER).integer("ticks", 6).build();
        play(sink, 18, args, BlockingPairCuesB::spidersParlour, (age, k, points) -> {
            if (age == 2) {
                assertFalse(points.isEmpty());
            }
            if (age == 8) {
                assertTrue(points.stream().anyMatch(p -> p.distance(target) < 1.2D), points.toString());
            }
        });
        assertTrue(sink.heard("minecraft:block.cobweb.place", 6));
    }
}
