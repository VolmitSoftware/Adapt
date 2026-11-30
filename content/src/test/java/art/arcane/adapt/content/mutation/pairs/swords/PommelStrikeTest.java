package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressure;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Unarmed, first ability: Pommel Strike adds a free punch every few flowing sword hits. */
class PommelStrikeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void everyThirdFlowingHitPunchesPressesAndStartsACombo() {
    bench.ability("swords", "unarmed", AbilitySlot.FIRST, 2);
    assertThat(bench.handler("swords", "unarmed", AbilitySlot.FIRST, PommelStrike.class)).isNotNull();
    UnbrokenCombo combo = flowing();
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);

    double[] dealt = new double[4];
    for (int i = 0; i < 4; i++) {
      dealt[i] = bench.kit.hit(bench.player, foe, 4D, false).damage();
    }
    bench.advance(2);

    assertThat(dealt[3] - dealt[2]).isCloseTo(1.5D, within(1.0E-6D));
    assertThat(foe.hasEffect(UnarmedPressure.SLOWNESS)).isTrue();
    assertThat(combo.combo.stacks(bench.player, combo.getComboWindowMillis(1), System.currentTimeMillis())).isEqualTo(1);
  }

  @Test
  void theFirstLevelWaitsForTheFourthFlowingHit() {
    bench.ability("swords", "unarmed", AbilitySlot.FIRST, 1);
    flowing();
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);

    for (int i = 0; i < 4; i++) {
      bench.kit.hit(bench.player, foe, 4D, false);
    }
    assertThat(foe.hasEffect(UnarmedPressure.SLOWNESS)).isFalse();

    bench.kit.hit(bench.player, foe, 4D, false);
    assertThat(foe.hasEffect(UnarmedPressure.SLOWNESS)).isTrue();
  }

  @Test
  void aFullOffHandThrowsNoPunch() {
    bench.ability("swords", "unarmed", AbilitySlot.FIRST, 3);
    flowing();
    bench.player.inventory().setOffHand(FakeItem.of("torch"));
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);

    for (int i = 0; i < 6; i++) {
      bench.kit.hit(bench.player, foe, 4D, false);
    }

    assertThat(foe.hasEffect(UnarmedPressure.SLOWNESS)).isFalse();
  }

  private UnbrokenCombo flowing() {
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.upgrade("swords", TempestFlow.class, 1);
    return bench.upgrade("unarmed", UnbrokenCombo.class, 1);
  }
}
