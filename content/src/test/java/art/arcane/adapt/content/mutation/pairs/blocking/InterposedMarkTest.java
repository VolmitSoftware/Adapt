package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Swords, second ability: Interposed Mark makes your sword hit harder on what Interpose covered. */
class InterposedMarkTest {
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
  void anInterposedHitMarksTheAttackerForAHarderSwordHit() {
    shield.ability(AbilitySlot.SECOND, 1, InterposedMark.class);
    FakePlayer ally = shield.woundedAlly();
    FakeLiving attacker = shield.zombie(2.5D, 2.5D);
    shield.guard();

    shield.hitAlly(ally, attacker, 6D);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 10D, false).damage()).isCloseTo(11.5D, within(0.001D));
  }

  @Test
  void theTopLevelMarksHarderAndOnlyTheSwordGainsIt() {
    shield.ability(AbilitySlot.SECOND, 3, InterposedMark.class);
    FakePlayer ally = shield.woundedAlly();
    FakeLiving attacker = shield.zombie(2.5D, 2.5D);
    shield.guard();
    shield.hitAlly(ally, attacker, 6D);

    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 10D, false).damage()).isCloseTo(10D, within(0.001D));
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));
    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 10D, false).damage()).isCloseTo(13.5D, within(0.001D));
  }

  @Test
  void aHealthyAllyIsNotCoveredSoNothingIsMarked() {
    shield.ability(AbilitySlot.SECOND, 3, InterposedMark.class);
    FakePlayer ally = shield.woundedAlly();
    ally.setHealth(ally.maxHealth());
    FakeLiving attacker = shield.zombie(2.5D, 2.5D);
    shield.guard();

    shield.hitAlly(ally, attacker, 6D);
    shield.bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 10D, false).damage()).isCloseTo(10D, within(0.001D));
  }
}
