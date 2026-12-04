package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Chronos, first ability: Stolen Second spends bottled time to wind the next swing up. */
class StolenSecondTest {
  private static final int BOTTLE_SLOT = 5;

  @TempDir
  Path data;

  private SignatureBench bench;
  private DuelMob foe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCriticalHitSpendsTwoBottledSecondsAndSurgesUntilTheNextHit() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("swords", "chronos", AbilitySlot.FIRST, StolenSecond.class)).isNotNull();
    ready(10D);
    double base = bench.player.attributeValue(Attributes.ATTACK_SPEED);

    bench.kit.hit(bench.player, foe, 4D, true);
    bench.advance(1);

    assertThat(stored()).isCloseTo(8D, within(1.0E-6D));
    assertThat(bench.player.attributeValue(Attributes.ATTACK_SPEED)).isGreaterThan(base);

    bench.kit.hit(bench.player, foe, 4D, false);
    bench.advance(1);
    assertThat(bench.player.attributeValue(Attributes.ATTACK_SPEED)).isEqualTo(base);
  }

  @Test
  void aBottleInTheOffHandIsSpentToo() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    ready(10D);
    bench.player.inventory().setItem(BOTTLE_SLOT, FakeItem.empty());
    bench.player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(10D));

    bench.kit.hit(bench.player, foe, 4D, true);

    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().offHand())).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void aSecondCritWithinTheCooldownSpendsNothing() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 3);
    ready(10D);

    bench.kit.hit(bench.player, foe, 4D, true);
    bench.kit.hit(bench.player, foe, 4D, true);

    assertThat(stored()).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void aPlainHitOrAnEmptyBottleDoesNothing() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 3);
    ready(1D);

    bench.kit.hit(bench.player, foe, 4D, true);
    bench.kit.hit(bench.player, foe, 4D, false);

    assertThat(stored()).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void withoutTimeLordACritSpendsNothing() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setItem(BOTTLE_SLOT, ChronoTimeBottle.withStoredSeconds(10D));
    foe = DuelMob.monster(bench.world, 2.5D, 0.5D);

    bench.kit.hit(bench.player, foe, 4D, true);

    assertThat(stored()).isCloseTo(10D, within(1.0E-6D));
  }

  private void ready(double seconds) {
    bench.upgrade("chronos", TimeLord.class, 1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setItem(BOTTLE_SLOT, ChronoTimeBottle.withStoredSeconds(seconds));
    foe = DuelMob.monster(bench.world, 2.5D, 0.5D);
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(BOTTLE_SLOT));
  }
}
