package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/** Golemancy leading Discovery, second ability: Experimental Resistance runs on golem essence and cuts deeper. */
class HoardedGritTest extends GolemAbilityTest {
  private static final double EPSILON = 1.0E-6D;
  private static final int START_LEVELS = 60;
  private static final int BANK = 5_000;

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillDiscovery.class;
  }

  @Override
  String partner() {
    return "discovery";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aSavePaidInEssenceLeavesLevelsAloneAndCutsAtLeastTheLevelFloor() {
    ready(1);
    AtomicInteger bank = golemBank(2.5D, BANK);
    List<AdaptEffectEvent> cues = watchCues();

    EntityDamageEvent hit = strike(10D, DamageCause.ENTITY_ATTACK, mob());

    assertThat(bench.player.level()).isEqualTo(START_LEVELS);
    assertThat(hit.damage()).isLessThanOrEqualTo(10D * (1D - 0.45D) + EPSILON);
    assertThat(BANK - bank.get()).isPositive().isEqualTo((BANK - bank.get()) / 20 * 20);
    assertThat(named(cues, GolemancyDeclarations.CUE_HOARDED_GRIT)).hasSize(1);
  }

  @Test
  void levelThreeCutsSixtyFivePercentAndPaysTwelveEssencePerLevel() {
    ready(3);
    AtomicInteger bank = golemBank(2.5D, BANK);

    EntityDamageEvent hit = strike(10D, DamageCause.ENTITY_ATTACK, mob());

    assertThat(hit.damage()).isCloseTo(3.5D, within(EPSILON));
    assertThat(BANK - bank.get()).isPositive().isEqualTo((BANK - bank.get()) / 12 * 12);
    assertThat(bench.player.level()).isEqualTo(START_LEVELS);
  }

  @Test
  void theNearestGolemPaysFirst() {
    ready(3);
    AtomicInteger near = golemBank(2.5D, BANK);
    AtomicInteger far = golemBank(30.5D, BANK);

    strike(10D, DamageCause.ENTITY_ATTACK, mob());

    assertThat(near.get()).isLessThan(BANK);
    assertThat(far.get()).isEqualTo(BANK);
  }

  @Test
  void aSaveSpillsOverToTheNextGolemWhenTheFirstRunsDry() {
    ready(3);
    AtomicInteger near = golemBank(2.5D, 10);
    AtomicInteger far = golemBank(30.5D, BANK);

    strike(10D, DamageCause.ENTITY_ATTACK, mob());

    assertThat(near.get()).isZero();
    assertThat(far.get()).isLessThan(BANK);
    assertThat(bench.player.level()).isEqualTo(START_LEVELS);
  }

  @Test
  void theNextSaveComesBackAfterTheLevelCooldownWhileEssencePays() {
    ready(3);
    golemBank(2.5D, BANK);
    FakeLiving zombie = mob();
    strike(10D, DamageCause.ENTITY_ATTACK, zombie);
    bench.player.setHealth(10D);

    bench.advance(100);
    assertThat(strike(10D, DamageCause.ENTITY_ATTACK, zombie).damage()).isCloseTo(10D, within(EPSILON));
    bench.player.setHealth(10D);
    bench.advance(30);

    assertThat(strike(10D, DamageCause.ENTITY_ATTACK, zombie).damage()).isLessThan(10D);
  }

  @Test
  void withNoEssenceTheSaveSpendsLevelsAsUsual() {
    ready(3);
    golemBank(2.5D, 0);

    EntityDamageEvent hit = strike(10D, DamageCause.ENTITY_ATTACK, mob());

    assertThat(bench.player.level()).isLessThan(START_LEVELS);
    assertThat(hit.damage()).isLessThan(10D);
  }

  @Test
  void aPlayerAttackerHalvesTheCut() {
    ready(3);
    golemBank(2.5D, BANK);
    FakePlayer rival = bench.platform.player("Rival", 2.5D, SignatureBench.Y, 3.5D);

    EntityDamageEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, rival, rival,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 10D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isCloseTo(10D * (1D - 0.65D * 0.5D), within(EPSILON));
  }

  @Test
  void voidDamageSpendsNoEssence() {
    ready(3);
    AtomicInteger bank = golemBank(2.5D, BANK);

    strike(10D, DamageCause.VOID, null);

    assertThat(bank.get()).isEqualTo(BANK);
  }

  @Test
  void withoutTheMutationExperimentalResistanceSpendsLevels() {
    rig.learn("discovery", DiscoveryXpResist.class, 1);
    bench.player.setLevel(START_LEVELS);
    bench.player.setHealth(10D);
    AtomicInteger bank = golemBank(2.5D, BANK);

    strike(10D, DamageCause.ENTITY_ATTACK, mob());

    assertThat(bank.get()).isEqualTo(BANK);
    assertThat(bench.player.level()).isLessThan(START_LEVELS);
  }

  private void ready(int level) {
    learn(level);
    rig.learn("discovery", DiscoveryXpResist.class, 1);
    bench.player.setLevel(START_LEVELS);
    bench.player.setHealth(10D);
  }

  private FakeLiving mob() {
    return mob("zombie", 1D, 1D);
  }

  /** One hit of {@code amount} from {@code attacker}, or from nothing when it is null. */
  private EntityDamageEvent strike(double amount, DamageCause cause, FakeLiving attacker) {
    if (attacker == null) {
      return bench.adapt.post(new EntityDamageEvent(bench.player, cause, Id.minecraft("out_of_world"), amount, FinalDamage.IDENTITY));
    }
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, cause, Id.minecraft("mob_attack"), amount,
        false, FinalDamage.IDENTITY));
  }

  /** A golem {@code z} blocks off holding {@code essence} points, backed by a counter the test reads. */
  private AtomicInteger golemBank(double z, int essence) {
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 0.5D, z);
    AtomicInteger bank = new AtomicInteger(essence);
    when(golem.state().essencePoints()).thenAnswer((invocation) -> bank.get());
    when(golem.state().essence()).thenAnswer((invocation) -> (double) bank.get());
    doAnswer((invocation) -> {
      bank.set((int) Math.max(0D, (double) invocation.getArgument(0)));
      return null;
    }).when(golem.handle()).setEssence(anyDouble());
    golem.mob().moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, z));
    return bank;
  }
}
