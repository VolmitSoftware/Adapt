package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Seaborne, first ability: Tidebound Axe flies a thrown axe back to your hand. */
class TideboundAxeTest {
  private static final Id AXE = Id.minecraft("iron_axe");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theStormCatchesNearbyCreaturesButSparesThoseOutsideItsReach() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.FIRST, 3);
    axes.bench.world.weather(true, false).rainFalls(true);
    FakeLiving near = MutationKit.zombie(axes.bench.world, 1.5D, 62D, 8.5D);
    FakeLiving far = MutationKit.zombie(axes.bench.world, 4.5D, 62D, 8.5D);
    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 8));
    axes.bench.advance(2);
    assertThat(near.damageTaken()).isPositive();
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void theAxeFliesBackAfterItsFlightTime() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.FIRST, 1);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 8));
    axes.bench.advance(6);
    assertThat(axes.bench.player.inventory().mainHand().isEmpty()).isTrue();
    axes.bench.advance(1);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
  }

  @Test
  void beingWetAtTheTopLevelBringsItBackSoonerAndRainCallsLightning() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("seaborne", Maelstrom.class, 1);
    axes.bench.player.setInWater(true);
    axes.bench.world.weather(true, false).rainFalls(true);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 8));
    axes.bench.advance(4);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
    assertThat(axes.bench.world.lightningStrikes()).isNotEmpty();
  }

  @Test
  void withoutTheAbilityTheAxeStaysOut() {
    axes.bench.kit.mutate("axes", "seaborne");

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 8));
    axes.bench.advance(20);

    assertThat(axes.bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void aClientThatDrawsTheFoamStillSeesTheAxeInIt() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.FIRST, 1);
    CueClients clients = CueClients.install(axes.bench.adapt, axes.bench.player);
    FakePlayer plain = clients.plain(2.5D, 61D, 2.5D);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 8));
    axes.bench.advance(20);

    assertThat(clients.cues(axes.bench.player)).containsOnlyOnce(AxesDeclarations.CUE_TIDEBOUND_RETURN);
    assertThat(clients.shown(axes.bench.player)).containsOnlyOnce(AXE);
    assertThat(clients.shown(plain)).containsOnlyOnce(AXE);
  }
}
