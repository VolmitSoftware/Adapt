package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.VanillaAbsorption;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Stealth, third ability: Ghost Board refills an absorption buffer behind the shield. */
class GhostBoardTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "stealth", SkillStealth.class);
    VanillaAbsorption.zeroCeiling(shield.bench.player);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void blockingRefillsHalfAPointEachSecond() {
    GhostBoard board = shield.ability(AbilitySlot.THIRD, 1, GhostBoard.class);
    shield.shield();
    shield.bench.player.setBlocking(true);

    board.onTick();
    board.onTick();

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isCloseTo(1D, within(0.001D));
  }

  @Test
  void blockedHitsNeverPauseTheTopLevelRefill() {
    GhostBoard board = shield.ability(AbilitySlot.THIRD, 3, GhostBoard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 4D);

    board.onTick();

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isCloseTo(1D, within(0.001D));
  }

  @Test
  void anUnblockedHitOrALoweredShieldStopsTheRefill() {
    GhostBoard board = shield.ability(AbilitySlot.THIRD, 3, GhostBoard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.shield();
    board.onTick();
    assertThat(VanillaAbsorption.kept(shield.bench.player)).isZero();

    shield.struck(attacker, 4D);
    shield.bench.player.setBlocking(true);
    board.onTick();

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isZero();
  }
}
