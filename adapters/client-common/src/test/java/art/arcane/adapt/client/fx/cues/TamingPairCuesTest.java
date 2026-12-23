package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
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

class TamingPairCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);
    private static final Vec3 EAST = new Vec3(1.0D, 0.0D, 0.0D);
    private static final Id PAWS = Shells.texture("paws");
    private static final Id STREAK = Shells.texture("streak");
    private static final Id CHISEL = Id.adapt("textures/fx/chisel.png");
    private static final UUID OWNER = UUID.randomUUID();

    private record Surface(int tick, Id texture, List<Vec3> points, int alpha) {
        Vec3 centre() {
            Vec3 sum = Vec3.ZERO;
            for (Vec3 point : points) {
                sum = sum.add(point);
            }
            return sum.multiply(1.0D / points.size());
        }

        double reach(Vec3 from) {
            double far = 0.0D;
            for (Vec3 point : points) {
                far = Math.max(far, CueKit.flat(point.subtract(from)).length());
            }
            return far;
        }
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Surface> surfaces = new ArrayList<>();
        private final List<ParticleSpec> particles = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final Map<UUID, Vec3> positions = new HashMap<>();
        private double lowest = Double.MAX_VALUE;
        private int played;
        private int tick;
        private Id vehicle;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            surfaces.addAll(surfaces(tick, mesh));
        }

        @Override
        public void play(Object key, int ticks, java.util.function.IntFunction<WorldMeshes.Mesh> frames) {
            played++;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec);
            lowest = Math.min(lowest, y);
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
            return positions.get(entity);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return false;
        }

        @Override
        public Id vehicleType(int entityId) {
            return vehicle;
        }

        private List<Surface> textured(Id texture) {
            return surfaces.stream().filter((Surface one) -> one.texture().equals(texture)).toList();
        }

        private List<Surface> at(int tick, Id texture) {
            return textured(texture).stream().filter((Surface one) -> one.tick() == tick).toList();
        }

        private boolean heard(String sound) {
            return sounds.contains(Id.parse(sound));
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
            for (int color : batch.colors()) {
                alpha = Math.max(alpha, color >>> 24);
            }
            found.add(new Surface(tick, batch.texture(), points, alpha));
        }
        WorldMeshes.clear();
        return found;
    }

    private static Recorder run(CueSet.Drawing drawing, int lifetime, boolean attached, FxArgs args) {
        return run(new Recorder(), drawing, lifetime, attached, args);
    }

    private static Recorder run(Recorder sink, CueSet.Drawing drawing, int lifetime, boolean attached, FxArgs args) {
        for (int age = 0; age < lifetime; age++) {
            sink.tick = age;
            drawing.draw(new CueKit(sink, age, lifetime, attached, ANCHOR, args, 7, Id.adapt("taming"), new Random(3)));
        }
        return sink;
    }

    @Test
    void everyPawStrokeOfADigThrowsClodsFromAboveTheGround() {
        SkillCues.registerAll();
        CueSet.Drawing dig = ((CueSet.Coded) CueRuntime.coded().get(Id.adapt("taming/dig"))).drawing();

        Recorder strokes = run(dig, 13, false, FxArgs.EMPTY);
        Recorder whole = run(dig, 16, false, FxArgs.EMPTY);

        assertEquals(12, strokes.particles.size());
        assertEquals(18, whole.particles.size());
        assertTrue(whole.lowest > ANCHOR.y());
    }

    @Test
    void theBorrowLaysOneGoldPawAndOnlyTheFirstPetSounds() {
        Recorder quiet = run(TamingPairCues::debtBorrow, 10, false, FxArgs.EMPTY);
        Recorder loud = run(TamingPairCues::debtBorrow, 10, false, FxArgs.builder().flag("sound", true).build());

        assertEquals(1, quiet.at(0, PAWS).size());
        assertTrue(quiet.sounds.isEmpty());
        assertTrue(loud.heard("minecraft:block.sand.fall"));
        assertTrue(loud.heard("minecraft:block.lever.click"));
    }

    @Test
    void theDebtDialSweepsWithTheShare() {
        Recorder quarter = run(TamingPairCues::debtDial, 6, true, FxArgs.builder().number("share", 0.25D).build());
        Recorder full = run(TamingPairCues::debtDial, 6, true, FxArgs.builder().number("share", 1.0D).build());
        Recorder none = run(TamingPairCues::debtDial, 6, true, FxArgs.builder().number("share", 0.0D).build());

        int quarterPoints = quarter.at(5, TamingPairCues.SAND).getFirst().points().size();
        int fullPoints = full.at(5, TamingPairCues.SAND).getFirst().points().size();
        assertTrue(fullPoints > quarterPoints);
        assertTrue(none.surfaces.isEmpty());
    }

    @Test
    void theQuickstepLeavesTwoPawsBehindTheTakeOffAndTwoAirStreaks() {
        Recorder sink = run(TamingAgilityCues::quickstep, 10, false,
                FxArgs.builder().vector("direction", EAST).id("species", Id.minecraft("wolf")).build());

        List<Surface> paws = sink.at(0, PAWS);
        assertEquals(2, paws.size());
        for (Surface paw : paws) {
            assertTrue(paw.centre().x() < ANCHOR.x());
        }
        assertEquals(2, sink.at(0, STREAK).size());
        assertTrue(sink.particles.stream().noneMatch((ParticleSpec spec) -> spec.type().path().equals("afterimage")));
        assertTrue(sink.heard("minecraft:entity.wolf.step"));
    }

    @Test
    void aSaveStreaksFromThePetTowardItsOwnerAndLeavesNoPaws() {
        Recorder sink = run(TamingAgilityCues::quickstep, 10, false, FxArgs.builder().flag("save", true)
                .vector("direction", EAST).vector("target", ANCHOR.add(8.0D, 1.0D, 0.0D)).build());

        assertTrue(sink.textured(PAWS).isEmpty());
        assertFalse(sink.textured(STREAK).isEmpty());
        for (Surface streak : sink.textured(STREAK)) {
            assertTrue(streak.centre().x() > ANCHOR.x());
            assertTrue(streak.reach(ANCHOR) < 5.0D);
        }
    }

    @Test
    void theTripKicksDirtAtTheFeetAndOnlyTheFirstTripSounds() {
        FxArgs first = FxArgs.builder().text("kind", "trip").id("block", Id.minecraft("dirt")).flag("sound", true).build();
        FxArgs later = FxArgs.builder().text("kind", "trip").id("block", Id.minecraft("dirt")).build();
        Recorder loud = run(TamingAgilityCues::ankleBiters, 10, false, first);
        Recorder quiet = run(TamingAgilityCues::ankleBiters, 10, false, later);

        assertFalse(loud.surfaces.isEmpty());
        assertTrue(loud.heard("minecraft:entity.player.attack.knockback"));
        assertFalse(quiet.heard("minecraft:entity.player.attack.knockback"));
    }

    @Test
    void thePounceLaysTwoPawsAndGrowls() {
        Recorder sink = run(TamingAgilityCues::ankleBiters, 10, false, FxArgs.builder().text("kind", "pounce")
                .vector("direction", EAST).id("species", Id.minecraft("wolf")).build());

        assertEquals(2, sink.at(0, PAWS).size());
        assertTrue(sink.heard("minecraft:entity.wolf.angry") || sink.heard("minecraft:entity.wolf.growl"));
    }

    @Test
    void aLaunchDrawsOneArcTowardTheLandingAndOnlyTheFirstPetSounds() {
        FxArgs loud = FxArgs.builder().text("kind", "launch").vector("direction", EAST)
                .vector("target", ANCHOR.add(10.0D, 0.0D, 0.0D)).flag("sound", true).build();
        FxArgs quiet = FxArgs.builder().text("kind", "launch").vector("direction", EAST)
                .vector("target", ANCHOR.add(10.0D, 0.0D, 0.0D)).build();
        Recorder first = run(TamingAgilityCues::packLine, 14, false, loud);
        Recorder second = run(TamingAgilityCues::packLine, 14, false, quiet);

        List<Surface> arc = first.at(0, STREAK);
        assertEquals(1, arc.size());
        assertTrue(arc.getFirst().centre().x() > ANCHOR.x());
        assertTrue(first.heard("minecraft:entity.player.attack.nodamage"));
        assertFalse(second.heard("minecraft:entity.player.attack.nodamage"));
    }

    @Test
    void theCollarLineRunsFromThePetToThePlayerAndTiesWithTheLeadSound() {
        Recorder sink = run(TamingAgilityCues::packLine, 14, false, FxArgs.builder().text("kind", "anchor")
                .vector("target", ANCHOR.add(-6.0D, 1.0D, 0.0D)).number("height", 0.85D).build());

        List<Surface> line = sink.at(0, STREAK);
        assertEquals(1, line.size());
        assertTrue(line.getFirst().centre().x() < ANCHOR.x());
        assertTrue(sink.heard("minecraft:item.lead.tied"));
    }

    @Test
    void outriderCutsBothFlanksAcrossTheMountAndGallopsOnlyAtSpeed() {
        Recorder walk = run(TamingAxesCues::outrider, 10, false, FxArgs.builder().vector("direction", EAST)
                .number("reach", 4.0D).integer("left", 2).integer("right", 1).flag("gallop", false).build());
        Recorder gallop = run(TamingAxesCues::outrider, 10, false, FxArgs.builder().vector("direction", EAST)
                .number("reach", 4.0D).integer("left", 2).integer("right", 1).flag("gallop", true).build());

        List<Surface> cuts = walk.at(4, STREAK);
        assertTrue(cuts.stream().anyMatch((Surface cut) -> cut.centre().z() > ANCHOR.z() + 1.0D));
        assertTrue(cuts.stream().anyMatch((Surface cut) -> cut.centre().z() < ANCHOR.z() - 1.0D));
        assertTrue(cuts.stream().allMatch((Surface cut) -> Math.abs(cut.centre().x() - ANCHOR.x()) < 1.0D));
        assertTrue(walk.heard("minecraft:entity.player.attack.sweep"));
        assertFalse(walk.heard("minecraft:entity.horse.gallop"));
        assertTrue(gallop.heard("minecraft:entity.horse.gallop"));
    }

    @Test
    void bloodiedAxeDrawsFromTheTargetIntoThePetAndOnlyTheFirstPetSounds() {
        Vec3 target = ANCHOR.add(3.0D, 0.5D, 0.0D);
        Recorder quiet = run(TamingAxesCues::bloodiedAxe, 10, false, FxArgs.builder().vector("from", target)
                .number("height", 0.85D).build());
        Recorder loud = run(TamingAxesCues::bloodiedAxe, 10, false, FxArgs.builder().vector("from", target)
                .number("height", 0.85D).flag("sound", true).build());

        Surface early = quiet.at(0, STREAK).getFirst();
        Surface late = quiet.at(4, STREAK).getFirst();
        assertTrue(early.reach(ANCHOR) > late.reach(ANCHOR));
        assertFalse(quiet.particles.isEmpty());
        assertTrue(quiet.sounds.isEmpty());
        assertTrue(loud.heard("minecraft:item.axe.scrape"));
        assertTrue(loud.heard("minecraft:entity.wolf.pant"));
    }

    @Test
    void hurledHoundArcsTowardTheMarkAndLandsWithACrackAndAGrowl() {
        Recorder launch = run(TamingAxesCues::hurledHound, 14, false, FxArgs.builder().text("kind", "launch")
                .vector("target", ANCHOR.add(12.0D, 0.0D, 0.0D)).build());
        Recorder land = run(TamingAxesCues::hurledHound, 14, false, FxArgs.builder().text("kind", "land")
                .number("radius", 4.0D).id("species", Id.minecraft("wolf")).id("block", Id.minecraft("grass_block")).build());

        Surface arc = launch.at(0, STREAK).getFirst();
        assertTrue(arc.centre().x() > ANCHOR.x() + 1.0D);
        assertFalse(land.surfaces.isEmpty());
        assertFalse(land.particles.isEmpty());
        assertTrue(land.heard("minecraft:entity.generic.explode"));
        assertTrue(land.heard("minecraft:entity.wolf.growl"));
    }

    @Test
    void theDoseRunsIntoTheMouthFromTheOwnersSide() {
        Recorder sink = new Recorder();
        sink.positions.put(OWNER, ANCHOR.add(-3.0D, 0.0D, 0.0D));
        run(sink, TamingPairCues::dosedBite, 6, false, FxArgs.builder().flag("harmful", true)
                .color("color", new Rgb(80, 140, 40)).entity("from", OWNER).build());

        Surface pour = sink.at(0, MeshArt.BAND).getFirst();
        assertTrue(pour.centre().x() < ANCHOR.x());
        assertTrue(sink.heard("minecraft:item.bottle.empty"));
        for (Surface surface : sink.surfaces) {
            for (Vec3 point : surface.points()) {
                assertTrue(point.distance(ANCHOR) < 0.9D);
            }
        }
    }

    @Test
    void theDripFallsEveryFourteenTicks() {
        Recorder sink = run(TamingPairCues::dosedDrip, 30, true, FxArgs.builder().color("color", new Rgb(80, 140, 40)).build());

        assertFalse(sink.at(1, MeshArt.BAND).isEmpty());
        assertFalse(sink.at(15, MeshArt.BAND).isEmpty());
    }

    @Test
    void theSecondPourMarksWithoutASoundAndBurstsOutToItsRadiusWithOne() {
        Rgb red = new Rgb(255, 0, 0);
        Recorder mark = run(TamingPairCues::secondPour, 12, false, FxArgs.builder().color("color", red).flag("mark", true).build());
        Recorder burst = run(TamingPairCues::secondPour, 12, false,
                FxArgs.builder().color("color", red).number("radius", 6.0D).flag("mark", false).build());

        assertTrue(mark.at(4, MeshArt.BAND).size() >= 2);
        assertTrue(mark.sounds.isEmpty());
        assertTrue(burst.heard("minecraft:entity.splash_potion.break"));
        double reach = 0.0D;
        for (Surface ring : burst.at(8, MeshArt.BAND)) {
            reach = Math.max(reach, ring.reach(ANCHOR));
        }
        assertTrue(reach > 5.5D, "ring reach " + reach);
        assertTrue(burst.at(1, MeshArt.BAND).stream().allMatch((Surface ring) -> ring.reach(ANCHOR) < 4.0D));
    }

    @Test
    void theCarryWindsTwoWispsEveryTick() {
        Recorder sink = run(TamingPairCues::secondPourCarry, 20, true, FxArgs.builder().color("color", new Rgb(255, 0, 0)).build());

        for (int tick = 0; tick < 20; tick += 5) {
            assertEquals(2, sink.at(tick, MeshArt.BAND).size(), "wisps at " + tick);
        }
    }

    @Test
    void theFangThreadReachesItsTargetAndSoundsOnlyWhenAsked() {
        Vec3 target = ANCHOR.add(3.0D, 0.0D, 0.0D);
        Recorder quiet = run(TamingPairCues::carrierFangs, 10, false, FxArgs.builder().vector("to", target).build());
        Recorder loud = run(TamingPairCues::carrierFangs, 10, false, FxArgs.builder().vector("to", target).flag("sound", true).build());

        assertTrue(quiet.at(1, MeshArt.BAND).getFirst().reach(ANCHOR) < quiet.at(6, MeshArt.BAND).getFirst().reach(ANCHOR));
        assertTrue(quiet.at(6, MeshArt.BAND).getFirst().reach(ANCHOR) > 2.8D);
        assertTrue(quiet.sounds.isEmpty());
        assertTrue(loud.heard("minecraft:entity.witch.drink"));
    }

    @Test
    void theStoppedClockHoldsForTheWholeRootAndTheSandHangsStill() {
        int ticks = 30;
        Recorder sink = run(TamingPairCues::frozenQuarry, ticks, false, FxArgs.builder().integer("ticks", ticks).build());
        Id dial = Shells.texture("time_dial");

        for (int tick = 6; tick < ticks; tick++) {
            assertEquals(1, sink.at(tick, dial).size(), "dial at " + tick);
        }
        Vec3 first = sink.at(3, TamingPairCues.SUSPENDED).getFirst().centre();
        Vec3 later = sink.at(20, TamingPairCues.SUSPENDED).getFirst().centre();
        assertTrue(first.distance(later) < 1.0E-6D);
        assertTrue(sink.at(ticks - 3, TamingPairCues.SUSPENDED).isEmpty());
        assertFalse(sink.heard("minecraft:entity.player.hurt_freeze"));
        assertTrue(sink.heard("minecraft:block.lever.click"));
    }

    @Test
    void theLingeringHandPointsAtTheShare() {
        Id hand = Shells.texture("chrono_hand");
        Vec3 quarter = tip(run(TamingPairCues::lingerHand, 5, true, FxArgs.builder().number("share", 0.25D).build()).at(4, hand));
        Vec3 half = tip(run(TamingPairCues::lingerHand, 5, true, FxArgs.builder().number("share", 0.5D).build()).at(4, hand));

        assertTrue(quarter.distance(half) > 0.2D);
    }

    private static Vec3 tip(List<Surface> hand) {
        Surface card = hand.getFirst();
        Vec3 far = card.points().getFirst();
        for (Vec3 point : card.points()) {
            if (CueKit.flat(point.subtract(ANCHOR)).length() > CueKit.flat(far.subtract(ANCHOR)).length()) {
                far = point;
            }
        }
        return far;
    }

    @Test
    void theCarriedOrbGrowsWithItsPointsUpToACap() {
        assertTrue(TamingPairCues.orbRadius(16) > TamingPairCues.orbRadius(1));
        assertEquals(TamingPairCues.orbRadius(64), TamingPairCues.orbRadius(4096), 1.0E-9D);
    }

    @Test
    void thePulseNeedsItsOwnerInSight() {
        Recorder unseen = run(TamingPairCues::redPulse, 12, false, FxArgs.builder().entity("to", OWNER).build());
        Recorder seen = new Recorder();
        seen.positions.put(OWNER, ANCHOR.add(2.0D, 0.0D, 0.0D));
        run(seen, TamingPairCues::redPulse, 12, false, FxArgs.builder().entity("to", OWNER).build());

        assertTrue(unseen.surfaces.isEmpty());
        assertTrue(unseen.sounds.isEmpty());
        assertFalse(seen.textured(Shells.texture("leash")).isEmpty());
        assertTrue(seen.heard("minecraft:entity.warden.heartbeat"));
    }

    @Test
    void theStoneHealLaysPawsAndChipsAndTheResistARing() {
        Recorder heal = run(TamingPairCues::stoneBack, 10, false, FxArgs.builder().id("block", Id.minecraft("stone")).build());
        Recorder resist = run(TamingPairCues::stoneBack, 10, false, FxArgs.builder().flag("resist", true).build());

        assertEquals(2, heal.at(0, PAWS).size());
        assertFalse(heal.textured(TradeArt.blockTexture(Id.minecraft("stone"))).isEmpty());
        assertTrue(resist.textured(PAWS).isEmpty());
        assertFalse(resist.surfaces.isEmpty());
        assertTrue(resist.heard("minecraft:block.deepslate.step"));
    }

    @Test
    void theFoamLeashOnlyRunsBetweenTwoWetEnds() {
        FxArgs span = FxArgs.builder().number("dx", 3.0D).number("dy", -0.2D).number("dz", 0.0D).build();
        Recorder both = run(TamingPairCues::bubbleTrail, 14, false,
                FxArgs.builder(span).flag("pet_wet", true).flag("owner_wet", true).build());
        Recorder petOnly = run(TamingPairCues::bubbleTrail, 14, false, FxArgs.builder(span).flag("pet_wet", true).build());

        assertTrue(both.at(4, MeshArt.BAND).stream().anyMatch((Surface one) -> one.reach(ANCHOR) > 0.5D));
        for (Surface foam : petOnly.textured(TamingPairCues.FOAM)) {
            assertTrue(foam.reach(ANCHOR) < 0.5D);
        }
    }

    @Test
    void theCoverShakesFourTuftsAndNoHaze() {
        Recorder sink = run(TamingPairCues::smokeCover, 10, false,
                FxArgs.builder().id("species", Id.minecraft("wolf")).number("height", 0.85D).build());

        assertEquals(4, sink.at(0, TamingPairCues.FUR).size());
        assertTrue(sink.particles.isEmpty());
        assertTrue(sink.heard("minecraft:entity.wolf.shake"));
        assertFalse(sink.heard("minecraft:block.fire.extinguish"));
    }

    @Test
    void theAvengingPunchRingIsGoneInFourTicks() {
        Recorder sink = run(TamingPairCues::avengeStrike, 4, false, FxArgs.builder().vector("direction", EAST).build());
        Id impact = Shells.texture("impact");

        assertFalse(sink.at(0, impact).isEmpty());
        assertTrue(sink.textured(Shells.texture("tether")).isEmpty());
        assertFalse(sink.heard("minecraft:entity.wolf.growl"));
    }

    @Test
    void anArrowSnapsInTheJawAndATridentDropsWhole() {
        Recorder arrow = run(TamingPairCues::guardCatch, 14, false,
                FxArgs.builder().id("item", Id.minecraft("arrow")).vector("direction", EAST).build());
        Recorder trident = run(TamingPairCues::guardCatch, 14, false,
                FxArgs.builder().id("item", Id.minecraft("trident")).vector("direction", EAST).build());

        assertEquals(2, arrow.at(8, CHISEL).size());
        assertEquals(1, trident.at(8, CHISEL).size());
        assertTrue(arrow.heard("minecraft:block.bamboo.break"));
        assertTrue(trident.heard("minecraft:item.trident.hit_ground"));
        assertFalse(trident.heard("minecraft:block.bamboo.break"));
    }

    @Test
    void theCollarFitsTheAnimalAndItsSoundIsItsOwn() {
        Recorder parrot = run(TamingPairCues::stableBias, 14, false,
                FxArgs.builder().id("species", Id.minecraft("parrot")).number("height", 0.9D).number("width", 0.5D).build());
        Recorder horse = run(TamingPairCues::stableBias, 14, false,
                FxArgs.builder().id("species", Id.minecraft("horse")).number("height", 1.6D).number("width", 1.4D).build());
        Recorder wolf = run(TamingPairCues::stableBias, 14, false,
                FxArgs.builder().id("species", Id.minecraft("wolf")).number("height", 0.85D).number("width", 0.6D).build());
        Id collar = Shells.texture("collar");

        Surface small = parrot.at(6, collar).getFirst();
        Surface big = horse.at(6, collar).getFirst();
        assertTrue(small.reach(small.centre()) < 0.25D);
        assertTrue(big.reach(big.centre()) > 0.55D);
        assertTrue(wolf.heard("minecraft:entity.wolf.ambient"));
        assertFalse(wolf.heard("minecraft:entity.horse.breathe"));
        assertTrue(horse.heard("minecraft:entity.horse.breathe"));
    }

    @Test
    void aReturnedShotStreaksTowardTheShooterAndSoundsShieldThenBow() {
        Recorder sink = run(TamingBlockingCues::livingShields, 10, false, FxArgs.builder().text("kind", "return")
                .vector("direction", EAST).flag("repair", true).build());

        assertFalse(sink.at(0, STREAK).isEmpty());
        assertTrue(sink.at(4, STREAK).getFirst().reach(ANCHOR) > 0.5D);
        assertTrue(sink.heard("minecraft:item.shield.block"));
        assertTrue(sink.heard("minecraft:entity.arrow.shoot"));
    }

    @Test
    void aPinCracksTheShooterAndHasNoArrowSound() {
        Recorder sink = run(TamingBlockingCues::livingShields, 10, false, FxArgs.builder().text("kind", "pin").build());

        assertTrue(sink.heard("minecraft:item.shield.block"));
        assertFalse(sink.heard("minecraft:entity.arrow.shoot"));
    }

    @Test
    void aLinkReachesFromTheOwnerToThePetAndIsSilent() {
        Vec3 pet = ANCHOR.add(4.0D, 0.0D, 0.0D);
        Recorder sink = run(TamingBlockingCues::phalanx, 12, false, FxArgs.builder().text("kind", "link").vector("to", pet).build());

        assertFalse(sink.at(0, STREAK).isEmpty());
        assertTrue(sink.sounds.isEmpty());
    }

    @Test
    void aCoveredHitFlashesAndSoundsTheShield() {
        Recorder sink = run(TamingBlockingCues::phalanx, 12, false, FxArgs.builder().text("kind", "block").build());

        assertTrue(sink.heard("minecraft:item.shield.block"));
    }

    @Test
    void theRingAtTheShieldSoundsShieldThenGrowlAndEachLeapStreaksSilently() {
        Recorder ring = run(TamingBlockingCues::answeringPack, 14, false, FxArgs.builder().text("kind", "ring")
                .vector("direction", EAST).build());
        Recorder leap = run(TamingBlockingCues::answeringPack, 14, false, FxArgs.builder().text("kind", "leap")
                .vector("direction", EAST).build());

        assertTrue(ring.heard("minecraft:item.shield.block"));
        assertTrue(ring.heard("minecraft:entity.wolf.growl"));
        assertFalse(leap.at(0, STREAK).isEmpty());
        assertTrue(leap.sounds.isEmpty());
    }
}
