package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** TragOul leading Rift, third ability: Rift Drained drains the mob you last blinked or pearled away from. */
class RiftDrainedTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private OverflowHealMob leftBehind;
  private double drain;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillRift.class));
    drain = OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3).getDrainDamage(3);
    leftBehind = OverflowHealBench.hunter(bench, 28.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobLeftBehindByABlinkIsDrainedTwentyBlocksOffAtTheSecondLevel() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 2);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    assertThat(bench.handler("tragoul", "rift", AbilitySlot.THIRD, RiftDrained.class)).isNotNull();
    blinkAwayFromLeftBehind();

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 2D);
    bench.advance(3);

    assertThat(leftBehind.health()).isCloseTo(20D - drain, within(1.0E-9D));
  }

  @Test
  void anEnderPearlMarksTooAndNoTaglockIsNeeded() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    teleport(TeleportCause.ENDER_PEARL);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 2D);
    bench.advance(3);

    assertThat(leftBehind.health()).isCloseTo(20D - drain, within(1.0E-9D));
  }

  @Test
  void theFirstLevelDoesNotReachThatFar() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 1);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    blinkAwayFromLeftBehind();

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 2D);
    bench.advance(3);

    assertThat(leftBehind.health()).isEqualTo(20D);
  }

  @Test
  void withoutARiftTeleportNothingFarIsDrained() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 2D);
    bench.advance(3);

    assertThat(leftBehind.health()).isEqualTo(20D);
  }

  @Test
  void anUntrackedPluginTeleportMarksNothing() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    teleport(TeleportCause.PLUGIN);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 2D);
    bench.advance(3);

    assertThat(leftBehind.health()).isEqualTo(20D);
  }

  @Test
  void theMarkExpires() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    RiftDrained rift = bench.handler("tragoul", "rift", AbilitySlot.THIRD, RiftDrained.class);
    assertThat(rift.getConfig().markMillis).isEqualTo(10_000L);
    rift.getConfig().markMillis = 0L;
    blinkAwayFromLeftBehind();

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 2D);
    bench.advance(3);

    assertThat(leftBehind.health()).isEqualTo(20D);
  }

  @Test
  void aMarkedMobThatHitsYouIsNotDrainedTwice() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    blinkAwayFromLeftBehind();

    OverflowHealBench.struck(bench, leftBehind, 2D);
    bench.advance(3);

    // 8 is Crimson Tide's own drain and thorns on the attacker; a second drain from the tie would take 2 more.
    assertThat(leftBehind.health()).isCloseTo(12D, within(1.0E-9D));
  }

  private void blinkAwayFromLeftBehind() {
    RiftTeleports.blinking(bench.player, new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));
    teleport(TeleportCause.PLUGIN);
  }

  private void teleport(TeleportCause cause) {
    Loc from = new Loc(bench.world, 26.5D, SignatureBench.Y, 0.5D);
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerTeleportEvent(bench.player, from, to, cause));
  }

  @Test
  void theRiftTieIsShownToTheOwnerAloneAndEndsAfterTwelveTicks() {
    bench.ability("tragoul", "rift", AbilitySlot.THIRD, 2);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    try (TragoulCueSpy spy = new TragoulCueSpy();
         MockedStatic<DisplayRig> rigs = mockStatic(DisplayRig.class, CALLS_REAL_METHODS)) {
      rigs.when(() -> DisplayRig.drawsCues(any(PlayerRef.class))).thenReturn(true);
      blinkAwayFromLeftBehind();

      assertThat(spy.named("rift_tie")).hasSize(1);
      TragoulCueSpy.Sent tie = spy.named("rift_tie").get(0);
      assertThat(tie.entity()).isSameAs(bench.player);
      assertThat(tie.args().entity("mob", null)).isEqualTo(leftBehind.uuid());
      assertThat(tie.attach().ended()).isFalse();
      bench.advance(13);
      assertThat(tie.attach().ended()).isTrue();
    }
  }
}
