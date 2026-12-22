package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Chronos, first ability: Stolen Second opens a window of free charged critical swings. */
class StolenSecondTest {
  private static final int BOTTLE_SLOT = 5;
  private static final int SPACING = 10;
  /** The bottle slowly fills while ticks pass, so a count after waiting is only close. */
  private static final double DRIFT = 0.5D;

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
  void aCriticalHitOpensTheWindowAndEachSwingSpendsOneBottledSecond() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("swords", "chronos", AbilitySlot.FIRST, StolenSecond.class)).isNotNull();
    ready(10D);
    double base = bench.player.attributeValue(Attributes.ATTACK_SPEED);

    bench.kit.hit(bench.player, foe, 4D, true);

    assertThat(stored()).isCloseTo(10D, within(1.0E-6D));
    swing();
    assertThat(stored()).isCloseTo(9D, within(1.0E-6D));
    assertThat(bench.player.attributeValue(Attributes.ATTACK_SPEED)).isGreaterThan(base);
    bench.advance(SPACING);
    swing();
    assertThat(stored()).isCloseTo(8D, within(DRIFT));
  }

  @Test
  void swingsCloserThanTenTicksApartAreNotFree() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    ready(10D);
    bench.kit.hit(bench.player, foe, 4D, true);

    swing();
    bench.advance(SPACING - 1);
    swing();

    assertThat(stored()).isCloseTo(9D, within(DRIFT));
  }

  @Test
  void everyHitInsideTheWindowLandsAsACriticalAtOneAndAHalf() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    ready(10D);
    assertThat(bench.kit.hit(bench.player, foe, 4D, false).damage()).isCloseTo(4D, within(1.0E-9D));
    bench.kit.hit(bench.player, foe, 4D, true);

    EntityDamageByEntityEvent hit = bench.kit.hit(bench.player, foe, 4D, false);

    assertThat(hit.damage()).isCloseTo(6D, within(1.0E-9D));
    assertThat(CritMarks.isCritical(hit)).isTrue();
  }

  @Test
  void aPlayerTakesTheFreeCriticalAtOneAndAQuarter() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    ready(10D);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D)));
    bench.kit.hit(bench.player, foe, 4D, true);

    assertThat(bench.kit.hit(bench.player, rival, 4D, false).damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aHitThatIsAlreadyCriticalIsNotMultipliedAgain() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    ready(10D);
    bench.kit.hit(bench.player, foe, 4D, true);

    assertThat(bench.kit.hit(bench.player, foe, 4D, true).damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theWindowClosesAfterThreeSeconds() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    ready(10D);
    bench.kit.hit(bench.player, foe, 4D, true);

    bench.advance(61);
    swing();

    assertThat(stored()).isGreaterThanOrEqualTo(10D - 1.0E-6D);
    assertThat(bench.kit.hit(bench.player, foe, 4D, false).damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void anEmptyBottleStopsTheFreeSwingsAndTheWindow() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    ready(1D);
    bench.kit.hit(bench.player, foe, 4D, true);

    swing();
    bench.advance(SPACING);
    swing();

    assertThat(stored()).isLessThan(1D);
    assertThat(bench.kit.hit(bench.player, foe, 4D, false).damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aCriticalWithAnEmptyBottleOpensNothing() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    ready(0.5D);

    bench.kit.hit(bench.player, foe, 4D, true);

    assertThat(bench.kit.hit(bench.player, foe, 4D, false).damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theCooldownRunsFromTheEndOfTheWindowAndShortensPerLevel() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    StolenSecond ability = bench.handler("swords", "chronos", AbilitySlot.FIRST, StolenSecond.class);
    ready(10D);

    bench.kit.hit(bench.player, foe, 4D, true);

    assertThat(ability.cooldownMillis(1)).isEqualTo(11_000L);
    assertThat(ability.cooldownMillis(2)).isEqualTo(10_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(9_000L);
    assertThat(bench.ready(ability)).isFalse();
  }

  @Test
  void withoutTimeLordACritOpensNothing() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setItem(BOTTLE_SLOT, ChronoTimeBottle.withStoredSeconds(10D));
    foe = DuelMob.monster(bench.world, 2.5D, 0.5D);

    bench.kit.hit(bench.player, foe, 4D, true);
    swing();

    assertThat(stored()).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void aBottleInTheOffHandIsSpentToo() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    ready(10D);
    bench.player.inventory().setItem(BOTTLE_SLOT, FakeItem.empty());
    bench.player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(10D));

    bench.kit.hit(bench.player, foe, 4D, true);
    swing();

    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().offHand())).isCloseTo(9D, within(1.0E-6D));
  }

  @Test
  void eachFreeSwingSendsTheStolenSecondCueFromThePlayerWithABrassFallback() {
    bench.ability("swords", "chronos", AbilitySlot.FIRST, 1);
    ready(10D);
    bench.kit.hit(bench.player, foe, 4D, true);
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      swing();

      List<SwordsCueSpy.Sent> sent = spy.named("stolen_second");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).entity()).isEqualTo(bench.player);
      assertThat(sent.get(0).fallbackParticles())
          .doesNotContain(Id.minecraft("reverse_portal"), Id.minecraft("wax_on"))
          .contains(Id.minecraft("falling_dust"), Id.minecraft("dust"));
    }
  }

  private void ready(double seconds) {
    bench.upgrade("chronos", TimeLord.class, 1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setItem(BOTTLE_SLOT, ChronoTimeBottle.withStoredSeconds(seconds));
    foe = DuelMob.monster(bench.world, 2.5D, 0.5D);
  }

  private void swing() {
    bench.adapt.post(new PlayerAnimationEvent(bench.player, PlayerAnimationEvent.Animation.ARM_SWING));
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(BOTTLE_SLOT));
  }
}
