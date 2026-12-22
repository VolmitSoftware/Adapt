package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.TestStubs;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProgressDisplaysTest {
  private static final List<String> SKILLS = List.of("agility", "architect", "axes", "blocking", "brewing", "chronos", "crafting",
        "discovery", "enchanting", "excavation", "golemancy", "herbalism", "hunter", "kinetics", "nether",
        "pickaxe", "ranged", "rift", "seaborne", "stealth", "swords", "taming", "tragoul", "unarmed");

  @Test
  void ranksBendTheStrokeWithoutMovingItsJoinsOrLengtheningTheCelebration() {
    var gestures = new HashSet<List<List<Vec3>>>();
    for (String skill : SKILLS) {
      Id id = Id.adapt(skill);
      var first = ProgressMagic.LEVEL_UP.flights(id, 1);
      // Ignore scale and sub-pixel differences. At each rank a turn must actually move.
      var silhouettes = new HashSet<List<Vec3>>();
      for (int rank = 1; rank <= 1000; rank++) {
        var flights = ProgressMagic.LEVEL_UP.flights(id, rank);
        assertThat(gestures.add(flights.stream().map(ProgressMagic.Flight::path).toList())).as(skill + " " + rank).isTrue();
        double reach = 1 + .38 * (rank - 1D) / (rank + 24D);
        var shape = flights.stream().flatMap(f -> f.path().stream())
            .map(p -> p.multiply(16 / reach))
            .map(p -> new Vec3(Math.round(p.x()), Math.round(p.y()), Math.round(p.z()))).toList();
        assertThat(silhouettes.add(shape)).as("scaled match at " + skill + " rank " + rank).isTrue();
        for (int part = 0; part < flights.size(); part++) {
          var stroke = flights.get(part);
          var original = first.get(part);
          assertThat(stroke.end()).isEqualTo(original.end());
          assertThat(stroke.path().getFirst()).isEqualTo(original.path().getFirst().multiply(reach));
          assertThat(stroke.path().getLast()).isEqualTo(original.path().getLast().multiply(reach));
          assertThat(stroke.path()).allMatch(Vec3::isFinite);
        }
        if (rank == 4) {
          assertThat(flights.getFirst().path()).isNotEqualTo(first.getFirst().path().stream().map(p -> p.multiply(reach)).toList());
        }
        if (skill.equals("chronos")) {
          assertThat(flights.getLast().path()).isEqualTo(flights.getFirst().path().reversed());
        }
      }
    }
    assertThat(gestures).hasSize(24000);
  }

  @Test
  void masteryGesturesAreDistinctAndFinishWithinTheRankWindow() {
    var paths = new HashSet<List<Vec3>>();
    assertThat(MasteryFlourishes.PATHS).hasSize(70);
    MasteryFlourishes.PATHS.forEach((name, gesture) -> {
      Id skill = Id.adapt(name.split("/")[0].replace("pickaxes", "pickaxe"));
      assertThat(ProgressMagic.mastery(skill, Id.adapt(name))).containsExactly(gesture);
      assertThat(ProgressMagic.mastery(skill, Id.of("addon", name))).isEqualTo(ProgressMagic.LEVEL_UP.flights(skill, 1));
      assertThat(paths.add(gesture.path())).as(name).isTrue();
      assertThat(gesture.end() + 10).isLessThanOrEqualTo(ProgressMagic.LEVEL_UP.ticks());
      for (int tick = 0; tick < ProgressMagic.LEVEL_UP.ticks(); tick++) {
        assertThat(gesture.point(tick).isFinite()).as(name).isTrue();
      }
    });
  }

  @Test
  void allOrderedPairsHaveDifferentPathsWithinTheSameDisplayBudget() {
    var drawings = new HashSet<List<List<Vec3>>>();
    var event = ProgressMagic.LEVEL_UP;
    for (String lead : SKILLS) {
      for (String partner : SKILLS) {
        if (lead.equals(partner)) {
          continue;
        }
        var paths = event.flights(Id.adapt(lead), 15, Id.adapt(partner));
        assertThat(paths).hasSize(2);
        assertThat(paths.get(1).end() + 10).isLessThanOrEqualTo(event.ticks());
        assertThat(drawings.add(paths.stream().map(ProgressMagic.Flight::path).toList()))
            .as(lead + " and " + partner).isTrue();
      }
    }
    assertThat(drawings).hasSize(552);
  }

  @Test
  void theRankSealLiesFlatRoundTheFeetAndClearsBeforeTheStrokesEnd() {
    for (int i = 0; i < ProgressDisplays.SEAL_TILES; i++) {
      for (boolean pack : new boolean[] {true, false}) {
        assertThat(ProgressDisplays.sealTile(i, 0, pack).scale().length()).isLessThan(0.01);
        assertThat(ProgressDisplays.sealTile(i, ProgressMagic.SEAL_TICKS, pack).scale().length()).isLessThan(0.01);
      }
      Transform open = ProgressDisplays.sealTile(i, ProgressMagic.SEAL_OPEN + 2, true);
      Vec3 at = open.translation();
      assertThat(Math.hypot(at.x(), at.z())).isBetween(1.0, 1.1);
      assertThat(at.y()).isLessThan(0.1);
      assertThat(open.scale().x()).isGreaterThan(0.5);
      assertThat(open.scale().y()).isLessThan(0.1);
    }
    assertThat(ProgressDisplays.sealRing(ProgressMagic.SEAL_OPEN + 2).scale().x()).isBetween(2.0, 2.2);
    assertThat(ProgressDisplays.sealRing(ProgressMagic.SEAL_TICKS).scale().x()).isLessThan(0.01);
    assertThat(ProgressMagic.SEAL_TICKS).isLessThanOrEqualTo(ProgressMagic.LEVEL_UP.ticks());
  }

  @Test
  void ranksDrawWiderStrokesThanTheirScores() {
    for (String skill : SKILLS) {
      for (var flight : ProgressMagic.LEVEL_UP.flights(Id.adapt(skill), 15)) {
        assertThat(flight.width()).as(skill).isGreaterThanOrEqualTo(0.05 * SkillFlourishes.RANK_WIDTH - 1E-9);
      }
    }
  }

  @Test
  void thePlayersOwnMasterworkPlaysAheadOfThemAlongTheirLook() {
    Loc south = ProgressDisplays.ahead(new Loc(TestStubs.stub(WorldRef.class, Map.of()), 10, 64, 10, 0F, 30F));
    assertThat(south.x()).isCloseTo(10, org.assertj.core.data.Offset.offset(1E-9));
    assertThat(south.z()).isCloseTo(10 + ProgressDisplays.MASTERWORK_AHEAD, org.assertj.core.data.Offset.offset(1E-9));
    assertThat(south.y()).isEqualTo(64);
    Loc west = ProgressDisplays.ahead(new Loc(TestStubs.stub(WorldRef.class, Map.of()), 0, 0, 0, 90F, 0F));
    assertThat(west.x()).isCloseTo(-ProgressDisplays.MASTERWORK_AHEAD, org.assertj.core.data.Offset.offset(1E-9));
  }

  @Test
  void theSkillColourPicksTheClosestStainedGlass() {
    assertThat(ProgressDisplays.glass(new Rgb(0x55, 0xFF, 0x55))).isEqualTo(Id.minecraft("lime_stained_glass"));
    assertThat(ProgressDisplays.glass(new Rgb(0xFF, 0x55, 0x55))).isEqualTo(Id.minecraft("red_stained_glass"));
    assertThat(ProgressDisplays.glass(null)).isEqualTo(Id.minecraft("white_stained_glass"));
  }

  @Test
  void everyStrokeFollowsTheSamePathOnPlainAndPackClientsAndFadesOnTime() {
    for (ProgressMagic magic : ProgressMagic.values()) {
      for (var flight : magic.flights()) {
        for (int tick = 0; tick <= magic.ticks(); tick++) {
          for (int i = 0; i < ProgressMagic.TRAIL_TICKS; i++) {
            Transform pack = ProgressDisplays.stroke(flight, i, tick, true);
            Transform plain = ProgressDisplays.stroke(flight, i, tick, false);
            Vec3 centre = plain.translation().add(DisplayRig.rotate(plain.leftRotation(), plain.scale().multiply(0.5)));
            assertThat(centre.distance(pack.translation())).isLessThan(1E-6);
            Vec3 step = flight.point(tick - i).subtract(flight.point(tick - i - 1));
            if (step.length() > 1E-6) {
              assertThat(DisplayRig.rotate(pack.leftRotation(), Vec3.UP).dot(step.normalize())).isGreaterThan(0.9999);
            }
            if (tick == 0 || tick == magic.ticks()) {
              assertThat(pack.scale().length()).isLessThan(0.01);
              assertThat(plain.scale().length()).isLessThan(0.01);
            }
          }
          for (int i = 0; i < ProgressMagic.SPARKS; i++) {
            var spark = flight.spark(i, tick);
            assertThat(spark.at().isFinite()).isTrue();
            if (tick == 0 || tick == magic.ticks()) {
              assertThat(spark.size()).isLessThan(0.001);
            }
          }
        }
      }
    }
  }

  @Test
  void eachSkillHasTwoDistinctGesturesWithFiniteMatchingDisplayPaths() {
    var drawings = new HashSet<List<List<Vec3>>>();
    for (String skill : SKILLS) {
      Id id = Id.adapt(skill);
      for (var event : List.of(ProgressMagic.LEVEL_UP, ProgressMagic.MASTERWORK)) {
        var flights = event.flights(id, 1);
        boolean master = event == ProgressMagic.MASTERWORK;
        assertThat(flights).hasSize(master ? 4 : 2).isNotEqualTo(event.flights());
        assertThat(drawings.add(flights.stream().map(ProgressMagic.Flight::path).toList())).as(skill).isTrue();
        assertThat(event.flights(Id.of("addon", skill), 1)).isEqualTo(event.flights());
        if (!master) {
          assertThat(event.flights(id, 2)).isNotEqualTo(flights).isNotEqualTo(event.flights(id, 30));
        }
        for (var flight : flights) {
          int stop = flight.end() + 10;
          assertThat(stop).isLessThanOrEqualTo(master ? 56 : 28);
          for (int t = flight.start(); t <= stop; t++) {
            var pack = ProgressDisplays.stroke(flight, 0, t, true);
            var plain = ProgressDisplays.stroke(flight, 0, t, false);
            var center = plain.translation().add(DisplayRig.rotate(plain.leftRotation(), plain.scale().multiply(0.5)));
            assertThat(center.distance(pack.translation())).isLessThan(1E-6);
            for (int i = 0; i < ProgressMagic.SPARKS; i++) {
              var spark = flight.spark(i, t);
              assertThat(spark.at().isFinite()).isTrue();
              assertThat(spark.size()).isBetween(0D, t == stop ? 0D : 1D);
            }
          }
        }
      }
    }
    assertThat(drawings).hasSize(48);
  }

  @Test
  void masterworkStarsConvergeAtTheRevealAndSeparateOverhead() {
    var first = ProgressMagic.MASTERWORK.flights().get(0);
    var second = ProgressMagic.MASTERWORK.flights().get(1);
    assertThat(first.point(20)).isEqualTo(new Vec3(0, 2.28, 0)).isEqualTo(second.point(20));
    assertThat(first.point(30).distance(second.point(30))).isGreaterThan(3);
    assertThat(first.thickness(30, 6)).isLessThan(first.thickness(30, 1));
  }
  @Test
  void aRankStrokeIsDrawnInTheSkillsMaterialWithALitCore() {
    ProgressDisplays.Shade shade = ProgressDisplays.shade(Id.adapt("herbalism"), Rgb.of(0x123456), ProgressMagic.LEVEL_UP, null);
    assertThat(shade.stroke()).isEqualTo(SkillMaterial.HERBALISM_LEAF);
    assertThat(shade.core()).isEqualTo(Rgb.of(ProgressMagic.lit(SkillMaterial.HERBALISM_LEAF.packed())));
    assertThat(ProgressDisplays.shade(Id.adapt("axes"), null, ProgressMagic.MASTERWORK, null).stroke())
        .isEqualTo(SkillMaterial.AXES_BARK);
  }

  @Test
  void witherboundDrawsInNetherCrustWithASoulCore() {
    ProgressDisplays.Shade shade = ProgressDisplays.shade(Id.adapt("nether"), null, ProgressMagic.LEVEL_UP,
        Id.adapt("nether/witherbound"));
    assertThat(shade.stroke()).isEqualTo(SkillMaterial.NETHER_CRUST);
    assertThat(shade.core()).isEqualTo(SkillMaterial.NETHER_SOUL);
  }

  @Test
  void learnAndDiscoverKeepThePaletteColourAndTheIvoryCore() {
    ProgressDisplays.Shade shade = ProgressDisplays.shade(Id.adapt("herbalism"), Rgb.of(0x123456), ProgressMagic.LEARN, null);
    assertThat(shade.stroke()).isEqualTo(Rgb.of(0x123456));
    assertThat(shade.core()).isEqualTo(Rgb.of(ProgressMagic.IVORY));
    assertThat(ProgressDisplays.shade(Id.of("addon", "x"), null, ProgressMagic.LEVEL_UP, null).stroke())
        .isEqualTo(Rgb.of(ProgressMagic.GOLD));
  }

  @Test
  void aStormStrokeThrowsTwoSparksWhereItEnds() {
    ProgressMagic.Flight storm = ProgressMagic.mastery(Id.adapt("seaborne"), Id.adapt("seaborne/stormlord")).getFirst();
    List<Vec3> sparks = ProgressDisplays.stormSparks(storm);
    assertThat(sparks).hasSize(2);
    assertThat(sparks).allMatch(spark -> spark.distance(storm.point(storm.end())) < 0.2);
    assertThat(ProgressDisplays.stormSparks(ProgressMagic.LEARN.flights().getFirst())).isEmpty();
  }
}
