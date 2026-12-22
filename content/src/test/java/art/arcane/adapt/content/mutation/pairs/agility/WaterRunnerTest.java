package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

class WaterRunnerTest {
  @TempDir Path data;
  private SignatureBench bench;
  private final List<Change> changes = new ArrayList<>();
  private boolean acceptsChanges = true;

  @BeforeEach
  void start() {
    ViewerHost idle = TestPlatform.noop(ViewerHost.class);
    ViewerHost viewers = (ViewerHost) Proxy.newProxyInstance(ViewerHost.class.getClassLoader(),
        new Class<?>[]{ViewerHost.class}, (proxy, method, args) -> {
          if ("sendBlockState".equals(method.getName())) {
            if (!acceptsChanges) {
              return false;
            }
            changes.add(new Change((PlayerRef) args[0], ((Loc) args[1]).blockZ(), ((BlockStateRef) args[2]).type()));
            return true;
          }
          return method.invoke(idle, args);
        });
    bench = new SignatureBench(TestPlatform.builder(data).viewers(viewers).build(),
        List.of(SkillAgility.class, SkillSeaborne.class));
    bench.signature("agility", "seaborne", 2);
    bench.upgrade("agility", Slipstream.class, 2);
    for (int z = 1; z <= 12; z++) {
      bench.world.set(0, Y - 1, z, "water");
    }
  }

  @AfterEach
  void close() {
    bench.close();
  }

  @Test
  void fastRunShowsTheRunnerAloneAPrivateSurfaceAndCountsAsWet() {
    bench.platform.player("Witness", 2.5D, Y, 1.5D);
    run();
    assertThat(changes).contains(new Change(bench.player, 1, Id.minecraft("barrier")),
        new Change(bench.player, 3, Id.minecraft("barrier")));
    assertThat(changes).allMatch(change -> change.viewer == bench.player);
    assertThat(bench.world.blockAt(0, Y - 1, 1).type()).isEqualTo(Id.minecraft("water"));
    assertThat(bench.player.flightRequestsGranted()).isTrue();
    assertThat(SeaborneWet.isWet(bench.player)).isTrue();
    assertThat(bench.player.isFlying()).isFalse();
  }

  @Test
  void walkingOrJustStartingToSprintDoesNotBuildAPath() {
    step(1);
    bench.player.setSprinting(true);
    step(2);
    assertThat(changes).isEmpty();
    assertThat(bench.player.flightRequestsGranted()).isFalse();
  }

  @Test
  void submergedWaterAndASolidShoreAreNotSurfaces() {
    AgilityParents.topSpeed(bench);
    bench.world.set(0, Y, 1, "water").set(0, Y - 1, 2, "sand");
    step(1);
    step(2);
    assertThat(changes).isEmpty();
    assertThat(bench.player.flightRequestsGranted()).isFalse();
  }

  @Test
  void oldCellsRevertToTheCurrentBlockAndStoppingReleasesEveryRemainingCell() {
    run();
    bench.world.set(0, Y - 1, 1, "stone");
    changes.clear();
    step(4);
    assertThat(changes).contains(new Change(bench.player, 1, Id.minecraft("stone")));
    assertThat(bench.player.flightRequestsGranted()).isTrue();
    changes.clear();
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, false));
    assertThat(changes).isNotEmpty().allMatch(change -> change.type.equals(Id.minecraft("water")));
    assertThat(bench.player.flightRequestsGranted()).isFalse();
  }

  @Test
  void aFlightPermissionFromAnotherSourceSurvivesTheRun() {
    bench.player.setAllowFlight(true);
    run();
    assertThat(changes).isNotEmpty();
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, false));
    assertThat(bench.player.mayFly()).isTrue();
  }

  @Test
  void mountingAHorseRestoresTheWater() {
    run();
    changes.clear();
    bench.adapt.post(new EntityMountEvent(bench.player, AgilityMob.at(bench, "horse", 1D, 1D)));
    assertThat(changes).contains(new Change(bench.player, 1, Id.minecraft("water")));
    assertThat(bench.player.flightRequestsGranted()).isFalse();
  }

  @Test
  void quittingDoesNotLeakTheGrant() {
    run();
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    assertThat(bench.player.flightRequestsGranted()).isFalse();
  }

  @Test
  void losingTheSkillInMidRunReleasesTheGrantAndRestoresTheWater() {
    run();
    changes.clear();
    bench.kit.learn("agility", "seaborne", AbilitySlot.FIRST, 0);
    step(2);
    assertThat(bench.player.flightRequestsGranted()).isFalse();
    assertThat(changes).contains(new Change(bench.player, 1, Id.minecraft("water")));
  }

  @Test
  void aClientThatCannotReceiveTheSurfaceGetsNoFlightPermission() {
    acceptsChanges = false;
    AgilityParents.topSpeed(bench);
    step(1);
    assertThat(bench.player.flightRequestsGranted()).isFalse();
    assertThat(SeaborneWet.isWet(bench.player)).isFalse();
  }

  @Test
  void losingSlipstreamWithoutMovingDisarmsTheRun() {
    run();
    bench.upgrade("agility", Slipstream.class, 0);
    bench.advance(11);
    assertThat(bench.player.flightRequestsGranted()).isFalse();
    assertThat(changes).contains(new Change(bench.player, 1, Id.minecraft("water")));
  }

  @Test
  void aCancelledMoveOntoWaterCannotStartARun() {
    AgilityParents.topSpeed(bench);
    Loc from = bench.player.location();
    PlayerMoveEvent event = new PlayerMoveEvent(bench.player, from, from.add(0, 0, 1));
    event.setCancelled(true);
    bench.adapt.post(event);
    assertThat(changes).isEmpty();
    assertThat(bench.player.flightRequestsGranted()).isFalse();
  }

  @Test
  void aStaleSprintFlagCannotLeaveAStationaryPlayerOnTheSurface() {
    run();
    bench.advance(6);
    AgilityParents.move(bench);
    bench.advance(5);
    assertThat(bench.player.flightRequestsGranted()).isFalse();
    changes.clear();
    AgilityParents.move(bench);
    assertThat(changes).isEmpty();
  }

  @Test
  void movementRenewsTheRunAcrossSuccessiveChecks() {
    run();
    for (int z = 2; z <= 11; z++) {
      bench.advance(3);
      step(z);
      assertThat(bench.player.flightRequestsGranted()).isTrue();
    }
    step(13);
    assertThat(bench.player.flightRequestsGranted()).isFalse();
  }

  @Test
  void theFirstRankGrantsARealRunAndHigherRanksKeepWetnessLonger() {
    bench.kit.learn("agility", "seaborne", AbilitySlot.FIRST, 1);
    run();
    WaterRunner handler = bench.handler("agility", "seaborne", WaterRunner.class);
    assertThat(handler.getConfig().wetMillisByLevel).containsExactly(1_500L, 2_500L, 3_500L);
    assertThat(SeaborneWet.isWet(bench.player)).isTrue();
  }

  private void run() {
    AgilityParents.topSpeed(bench);
    step(1);
    assertThat(changes).isNotEmpty();
  }

  private void step(int z) {
    Loc from = bench.player.location();
    Loc to = new Loc(bench.world, 0.5D, Y, z + 0.5D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private record Change(PlayerRef viewer, int z, Id type) {
  }
}
