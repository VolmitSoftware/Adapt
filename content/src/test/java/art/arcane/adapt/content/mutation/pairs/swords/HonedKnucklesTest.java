package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Unarmed, second ability: Honed Knuckles adds to Iron Fists after a bare-hand or sword ritual. */
class HonedKnucklesTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillUnarmed.class);
    swords.bench.player.setLevel(10);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSharpenedPlayersFistHitsHarder() {
    swords.ability("unarmed", AbilitySlot.SECOND, 1);
    swords.bench.handler("swords", "unarmed", AbilitySlot.SECOND, HonedKnuckles.class);
    swords.bench.upgrade("unarmed", TitanFists.class, 1);
    swords.ritual(1);
    double plain = punch();

    swords.grind();

    assertThat(punch()).isEqualTo(plain + 2D);
  }

  @Test
  void anUnsharpenedFistHitsAsUsual() {
    swords.ability("unarmed", AbilitySlot.SECOND, 3);
    swords.bench.upgrade("unarmed", TitanFists.class, 1);
    swords.ritual(1);

    double first = punch();

    assertThat(punch()).isEqualTo(first);
  }

  @Test
  void aBareHandRitualHonesTheKnucklesWithoutSharpeningASword() {
    HonedKnuckles knuckles = learn(1);
    SwordsWhetstoneRitual ritual = swords.ritual(1);
    double plain = punch();

    grindBare();

    assertThat(ritual.sharpened(swords.bench.player)).isFalse();
    assertThat(knuckles.honedUntil).containsKey(swords.bench.player.uuid());
    assertThat(punch()).isEqualTo(plain + 2D);
  }

  @Test
  void theBareHandRitualSpendsTwoLevelsAndStartsTheRitualTimer() {
    learn(1);
    SwordsWhetstoneRitual ritual = swords.ritual(1);

    grindBare();

    assertThat(swords.bench.player.level()).isEqualTo(8);
    assertThat(ritual.ritualCooldown.isReady(swords.bench.player.uuid(), 60_000L)).isFalse();
  }

  @Test
  void aBareHandClickInsideTheRitualTimerDoesNothing() {
    learn(1);
    SwordsWhetstoneRitual ritual = swords.ritual(1);
    ritual.ritualCooldown.mark(swords.bench.player.uuid(), 60_000L);
    double plain = punch();

    grindBare();

    assertThat(swords.bench.player.level()).isEqualTo(10);
    assertThat(punch()).isEqualTo(plain);
  }

  @Test
  void aBareHandClickWithFewerThanTwoLevelsDoesNothing() {
    learn(1);
    swords.ritual(1);
    swords.bench.player.setLevel(1);
    double plain = punch();

    grindBare();

    assertThat(swords.bench.player.level()).isEqualTo(1);
    assertThat(punch()).isEqualTo(plain);
  }

  @Test
  void aClickHoldingASwordIsLeftToWhetstoneRitual() {
    HonedKnuckles knuckles = learn(1);
    swords.ritual(1);

    swords.grind();

    assertThat(knuckles.honedUntil).doesNotContainKey(swords.bench.player.uuid());
    assertThat(swords.bench.player.level()).isEqualTo(8);
  }

  @Test
  void theHoningEndsWhenTheRitualTimeRunsOut() {
    HonedKnuckles knuckles = learn(1);
    swords.ritual(1);
    double plain = punch();
    grindBare();

    knuckles.honedUntil.put(swords.bench.player.uuid(), System.currentTimeMillis() - 1L);

    assertThat(punch()).isEqualTo(plain);
  }

  private HonedKnuckles learn(int level) {
    swords.ability("unarmed", AbilitySlot.SECOND, level);
    swords.bench.upgrade("unarmed", TitanFists.class, 1);
    return swords.bench.handler("swords", "unarmed", AbilitySlot.SECOND, HonedKnuckles.class);
  }

  private void grindBare() {
    swords.bench.player.holding(FakeItem.empty());
    swords.grind();
    swords.bench.player.setSneaking(false);
  }

  private double punch() {
    swords.bench.player.holding(FakeItem.empty());
    FakeLiving zombie = MutationKit.zombie(swords.bench.world, 1.5D, 61D, 0.5D);
    double damage = swords.bench.kit.hit(swords.bench.player, zombie, 2D, false).damage();
    swords.bench.player.holding(FakeItem.tool("iron_sword", 250));
    return damage;
  }
}
