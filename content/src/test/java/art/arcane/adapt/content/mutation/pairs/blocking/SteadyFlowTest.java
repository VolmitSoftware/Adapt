package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Swords, third ability: Steady Flow builds Blade Flow from blocked hits. */
class SteadyFlowTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "swords", SkillSwords.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockedHitStrengthensTheNextSwordCut() {
    shield.ability(AbilitySlot.THIRD, 3, SteadyFlow.class);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    SwordsRiposteWindow riposte = shield.learn("swords", SwordsRiposteWindow.class, 1);
    shield.blocked(attacker, 4D);
    double multiplier = 1D + riposte.getDamageBonus(riposte.getActiveLevel(shield.bench.player));
    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 10D, false).damage())
        .isCloseTo(11D * multiplier, within(0.001D));
  }

  @Test
  void threeBlockedHitsBuildOneFlowStackAtTheFirstLevel() {
    shield.ability(AbilitySlot.THIRD, 1, SteadyFlow.class);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.blocked(attacker, 3D);
    assertThat(speed()).isEqualTo(1D);
    shield.blocked(attacker, 3D);

    assertThat(speed()).isCloseTo(1.1D, within(0.001D));
  }

  @Test
  void theTopLevelBuildsOnEveryBlockAndAnUnblockedHitBreaksTheFlow() {
    shield.ability(AbilitySlot.THIRD, 3, SteadyFlow.class);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 3D);
    shield.blocked(attacker, 3D);
    assertThat(speed()).isCloseTo(1.2D, within(0.001D));

    shield.bench.player.setBlocking(false);
    shield.struck(attacker, 3D);

    assertThat(speed()).isEqualTo(1D);
  }

  @Test
  void blockingWithoutASwordBuildsNothing() {
    shield.ability(AbilitySlot.THIRD, 3, SteadyFlow.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);

    assertThat(speed()).isEqualTo(1D);
  }

  private double speed() {
    return shield.bench.player.attributeValue(Attributes.ATTACK_SPEED);
  }
}
