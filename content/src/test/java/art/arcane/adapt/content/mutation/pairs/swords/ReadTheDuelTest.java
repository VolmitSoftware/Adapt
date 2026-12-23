package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosDejaVu;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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

/** Swords leading Chronos, third ability: Read the Duel cancels or cuts a remembered blow from the duel foe. */
class ReadTheDuelTest {
  private static final int BOTTLE_SLOT = 5;
  private static final double DEJA_VU = 1D - 0.24D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRememberedBlowFromTheDuelFoeIsCancelledAndSpendsThreeSeconds() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("swords", "chronos", AbilitySlot.THIRD, ReadTheDuel.class)).isNotNull();
    duel(10D);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);

    EntityDamageByEntityEvent first = DuelBenches.struck(bench, foe, 10D);
    EntityDamageByEntityEvent second = DuelBenches.struck(bench, foe, 10D);

    assertThat(first.isCancelled()).isFalse();
    assertThat(second.isCancelled()).isTrue();
    assertThat(stored()).isCloseTo(7D, within(1.0E-6D));
  }

  @Test
  void aSpectatorNearbyDoesNotEndTheDuel() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 1);
    duel(10D);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);
    FakePlayer watcher = bench.world.add(new FakePlayer("Watcher", new Loc(bench.world, 4.5D, SignatureBench.Y, 0.5D)));
    watcher.setGameMode(GameMode.SPECTATOR);

    DuelBenches.struck(bench, foe, 10D);
    EntityDamageByEntityEvent second = DuelBenches.struck(bench, foe, 10D);

    assertThat(second.isCancelled()).isTrue();
  }

  @Test
  void aFirstSightingIsNotRead() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 3);
    duel(10D);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);

    EntityDamageByEntityEvent first = DuelBenches.struck(bench, foe, 10D);

    assertThat(first.isCancelled()).isFalse();
    assertThat(stored()).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void anEmptyBottleReadsNothing() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 3);
    duel(2D);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);
    EntityDamageByEntityEvent first = DuelBenches.struck(bench, foe, 10D);

    EntityDamageByEntityEvent second = DuelBenches.struck(bench, foe, 10D);

    assertThat(second.isCancelled()).isFalse();
    assertThat(second.damage()).isCloseTo(first.damage() * DEJA_VU, within(1.0E-6D));
    assertThat(stored()).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void aReadHitSkipsDejaVuAndTheGateHoldsTheNextOne() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 1);
    ReadTheDuel ability = bench.handler("swords", "chronos", AbilitySlot.THIRD, ReadTheDuel.class);
    duel(10D);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);
    EntityDamageByEntityEvent first = DuelBenches.struck(bench, foe, 10D);
    DuelBenches.struck(bench, foe, 10D);

    EntityDamageByEntityEvent third = DuelBenches.struck(bench, foe, 10D);

    assertThat(bench.ready(ability)).isFalse();
    assertThat(third.isCancelled()).isFalse();
    assertThat(third.damage()).isCloseTo(first.damage() * DEJA_VU, within(1.0E-6D));
    assertThat(stored()).isCloseTo(7D, within(1.0E-6D));
  }

  @Test
  void theGateShortensPerLevel() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 1);
    ReadTheDuel ability = bench.handler("swords", "chronos", AbilitySlot.THIRD, ReadTheDuel.class);

    assertThat(ability.cooldownMillis(1)).isEqualTo(4_000L);
    assertThat(ability.cooldownMillis(2)).isEqualTo(3_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(2_000L);
  }

  @Test
  void aPlayerFootBlowIsCutByTheLevelInsteadOfCancelled() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 2);
    duel(10D);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));
    EntityDamageByEntityEvent first = DuelBenches.struck(bench, rival, 10D);

    EntityDamageByEntityEvent second = DuelBenches.struck(bench, rival, 10D);

    assertThat(second.isCancelled()).isFalse();
    assertThat(second.damage()).isCloseTo(first.damage() * 0.65D, within(1.0E-6D));
    assertThat(stored()).isCloseTo(7D, within(1.0E-6D));
  }

  @Test
  void aBossBlowIsCutByHalf() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 3);
    duel(10D);
    DuelMob boss = DuelMob.monster(bench.world, 1.5D, 0.5D);
    boss.trait(EntityTrait.BOSS);
    EntityDamageByEntityEvent first = DuelBenches.struck(bench, boss, 10D);

    EntityDamageByEntityEvent second = DuelBenches.struck(bench, boss, 10D);

    assertThat(second.isCancelled()).isFalse();
    assertThat(second.damage()).isCloseTo(first.damage() * 0.5D, within(1.0E-6D));
  }

  @Test
  void aReadArmsRiposteWindowForTwoSecondsWhenLearned() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 1);
    duel(10D);
    SwordsRiposteWindow riposte = DuelBenches.original(bench, "swords", SwordsRiposteWindow.class, 1);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);
    DuelBenches.struck(bench, foe, 10D);

    DuelBenches.struck(bench, foe, 10D);

    long left = riposte.riposteUntil.get(bench.player.uuid()) - System.currentTimeMillis();
    assertThat(left).isBetween(1_000L, 2_000L);
  }

  @Test
  void withoutRiposteWindowTheNextSwordHitIsACritical() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 1);
    duel(10D);
    ((AdaptationConfig) DuelBenches.original(bench, "swords", SwordsRiposteWindow.class, 0).getConfig()).enabled = false;
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);
    double plain = bench.kit.hit(bench.player, foe, 4D, false).damage();
    DuelBenches.struck(bench, foe, 10D);
    DuelBenches.struck(bench, foe, 10D);

    EntityDamageByEntityEvent hit = bench.kit.hit(bench.player, foe, 4D, false);

    assertThat(CritMarks.isCritical(hit)).isTrue();
    assertThat(hit.damage()).isGreaterThan(plain);
    assertThat(bench.kit.hit(bench.player, foe, 4D, false).damage()).isCloseTo(plain, within(1.0E-9D));
  }

  @Test
  void outsideADuelNothingIsRead() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 3);
    duel(10D);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);
    DuelMob.monster(bench.world, -2.5D, 0.5D);
    DuelBenches.struck(bench, foe, 10D);

    EntityDamageByEntityEvent second = DuelBenches.struck(bench, foe, 10D);

    assertThat(second.isCancelled()).isFalse();
    assertThat(stored()).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityOnlyDejaVuItselfHelps() {
    bench.kit.mutate("swords", "chronos");
    duel(10D);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);
    EntityDamageByEntityEvent first = DuelBenches.struck(bench, foe, 10D);

    EntityDamageByEntityEvent second = DuelBenches.struck(bench, foe, 10D);

    assertThat(second.isCancelled()).isFalse();
    assertThat(second.damage()).isCloseTo(first.damage() * DEJA_VU, within(1.0E-6D));
  }

  @Test
  void theReadSendsItsCueAtTheFoeWithABrassFallback() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 1);
    duel(10D);
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);
    DuelBenches.struck(bench, foe, 10D);
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      DuelBenches.struck(bench, foe, 10D);

      List<SwordsCueSpy.Sent> sent = spy.named("read_the_duel");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).fallbackParticles()).contains(Id.minecraft("dust"));
      Vec3 clock = sent.get(0).args().vector("foe", Vec3.ZERO);
      Vec3 chest = foe.location().add(0D, 1D, 0D).position();
      Vec3 duelist = bench.player.location().position();
      assertThat(clock.distance(chest)).isGreaterThan(0.4D);
      assertThat(clock.distance(duelist)).isLessThan(chest.distance(duelist));
    }
  }

  private void duel(double bottleSeconds) {
    bench.upgrade("swords", DuelistsVerdict.class, 1);
    DuelBenches.original(bench, "chronos", ChronosDejaVu.class, 1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setItem(BOTTLE_SLOT, ChronoTimeBottle.withStoredSeconds(bottleSeconds));
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(BOTTLE_SLOT));
  }
}
