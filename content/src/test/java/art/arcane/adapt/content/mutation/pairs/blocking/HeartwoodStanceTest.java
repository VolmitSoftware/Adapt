package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.VanillaAbsorption;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Axes, third ability: Heartwood Stance banks stance hits as absorption. */
class HeartwoodStanceTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "axes", SkillAxes.class);
    VanillaAbsorption.zeroCeiling(shield.bench.player);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void threeHitsInTheStanceGiveTwoHeartsOnSteppingOut() {
    shield.ability(AbilitySlot.THIRD, 1, HeartwoodStance.class);
    FakeLiving attacker = stance();
    for (int hit = 0; hit < 3; hit++) {
      shield.blocked(attacker, 3D);
    }
    assertThat(VanillaAbsorption.kept(shield.bench.player)).isZero();

    stepOut();

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isCloseTo(4D, within(0.001D));
  }

  @Test
  void theTopLevelBanksUpToFourStacks() {
    shield.ability(AbilitySlot.THIRD, 3, HeartwoodStance.class);
    FakeLiving attacker = stance();
    for (int hit = 0; hit < 12; hit++) {
      shield.blocked(attacker, 3D);
    }

    stepOut();

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isCloseTo(16D, within(0.001D));
  }

  @Test
  void hitsOutsideTheStanceOrWithoutAnAxeBankNothing() {
    shield.ability(AbilitySlot.THIRD, 3, HeartwoodStance.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int hit = 0; hit < 4; hit++) {
      shield.blocked(attacker, 3D);
    }
    shield.bench.player.holding(FakeItem.empty());
    shield.bench.player.setSneaking(true);
    for (int hit = 0; hit < 4; hit++) {
      shield.blocked(attacker, 3D);
    }

    stepOut();

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isZero();
  }

  private FakeLiving stance() {
    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
    shield.bench.player.setSneaking(true);
    return shield.zombie(0.5D, 2.5D);
  }

  private void stepOut() {
    shield.bench.player.setSneaking(false);
    shield.bench.adapt.post(new PlayerToggleSneakEvent(shield.bench.player, false));
  }
}
