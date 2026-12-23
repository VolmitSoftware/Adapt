package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.AdaptPlatform;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/** Hunter leading Kinetics, second ability: Stooping Strike turns a landed smash into Apex Predator stacks. */
class StoopingStrikeTest {
  private static final Id WIND_CHARGE = Id.minecraft("wind_charge");
  private static final double BLOW = 10D;

  @TempDir
  Path data;

  private HunterBench hunter;
  private HunterBench.Clock clock;
  private ApexPredator apex;
  private List<AdaptEffectEvent> cues;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "kinetics", SkillKinetics.class);
    clock = hunter.clock();
    hunter.mutateOnly();
    hunter.bench.upgrade("kinetics", Comet.class, 1);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 1);
    hunter.bench.player.holding(FakeItem.of("mace"));
    cues = hunter.cues(HunterPairCues.STOOPING_STRIKE);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private int ramp(FakeLiving target) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), target.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  private double smash(FakeLiving target, float fall, UseResult result) {
    hunter.bench.player.setFallDistance(fall);
    hunter.bench.adapt.post(new EntityAttemptSmashAttackEvent(hunter.bench.player, target, FakeItem.of("mace"),
        result == UseResult.DEFAULT, result));
    double damage = hunter.hit(target, BLOW).damage();
    hunter.bench.advance(2);
    return damage;
  }

  private double smash(FakeLiving target, float fall) {
    return smash(target, fall, UseResult.DEFAULT);
  }

  private void throwWindCharge() {
    FakeProjectile charge = new FakeProjectile(WIND_CHARGE,
        new Loc(hunter.bench.world, 0.5D, SignatureBench.Y + 1D, 0.5D));
    charge.setShooter(hunter.bench.player);
    hunter.bench.adapt.post(new ProjectileLaunchEvent(charge));
  }

  private int windCharges() {
    return hunter.bench.player.inventory().contents().stream()
        .filter((art.arcane.adapt.platform.item.ItemRef item) -> item != null && WIND_CHARGE.equals(item.type()))
        .mapToInt(art.arcane.adapt.platform.item.ItemRef::amount).sum();
  }

  @Test
  void aSmashAddsOneStackPerThreeBlocksFallenOnTopOfItsOwnHit() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob target = hunter.zombie(0.5D, 2.5D);

    smash(target, 7F);

    assertThat(ramp(target)).isEqualTo(1 + 3);
    assertThat(cues).hasSize(1);
  }

  @Test
  void aHigherLevelNeedsLessFallPerStack() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob first = hunter.zombie(0.5D, 2.5D);
    smash(first, 6F);
    int low = ramp(first);
    hunter.relearn(AbilitySlot.SECOND, 3);
    HunterMob second = hunter.zombie(0.5D, 3.5D);

    smash(second, 6F);

    assertThat(ramp(second)).isGreaterThan(low);
  }

  @Test
  void bigGameEarnsDoubleTheStacks() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    HunterMob ravager = hunter.mob("ravager", 0.5D, 3.5D, EntityTrait.MONSTER);

    smash(zombie, 4F);
    smash(ravager, 4F);

    assertThat(ramp(ravager) - ramp(zombie)).isGreaterThanOrEqualTo(2);
  }

  @Test
  void theSmashItselfUsesAtMostHalfTheRampCap() {
    HunterMob plain = hunter.zombie(0.5D, 2.5D);
    HunterMob staged = hunter.zombie(0.5D, 3.5D);
    int cap = apex.getRampCap(apex.getActiveLevel(hunter.bench.player));
    apex.ramps.set(hunter.bench.player.uuid(), plain.uuid(), cap, System.currentTimeMillis());
    double full = smash(plain, 0.5F);
    assertThat(full).isGreaterThan(BLOW);
    hunter.relearn(AbilitySlot.SECOND, 1);
    apex.ramps.set(hunter.bench.player.uuid(), staged.uuid(), cap, System.currentTimeMillis());

    double limited = smash(staged, 0.5F);

    assertThat(limited).isLessThan(full);
  }

  @Test
  void aSmashOnAPlayerHalvesTheStacks() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    FakePlayer rival = hunter.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    smash(rival, 12F);

    assertThat(ramp(rival)).isEqualTo(1 + 2);
  }

  @Test
  void aWindChargeThrownInTheLastFiveSecondsComesBack() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    throwWindCharge();
    clock.advance(4_000L);

    smash(hunter.zombie(0.5D, 2.5D), 6F);

    assertThat(windCharges()).isEqualTo(1);
  }

  @Test
  void aWindChargeThrownLongBeforeIsNotRefunded() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    throwWindCharge();
    clock.advance(5_500L);

    smash(hunter.zombie(0.5D, 2.5D), 6F);

    assertThat(windCharges()).isZero();
  }

  @Test
  void onlyOneChargeComesBackForOneThrow() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    throwWindCharge();
    smash(hunter.zombie(0.5D, 2.5D), 6F);

    smash(hunter.zombie(0.5D, 3.5D), 6F);

    assertThat(windCharges()).isEqualTo(1);
  }

  @Test
  void aMissedSmashGivesNothing() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    throwWindCharge();
    HunterMob target = hunter.zombie(0.5D, 2.5D);

    smash(target, 9F, UseResult.DENY);

    assertThat(ramp(target)).isEqualTo(1);
    assertThat(windCharges()).isZero();
    assertThat(cues).isEmpty();
  }

  @Test
  void anArmorStandIsLeftAlone() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    throwWindCharge();
    HunterMob stand = hunter.mob("armor_stand", 0.5D, 2.5D);

    smash(stand, 9F);

    assertThat(ramp(stand)).isLessThanOrEqualTo(1);
    assertThat(windCharges()).isZero();
  }

  @Test
  void onBukkitTheHitItselfIsTheSmashBecauseTheAttemptComesAfterIt() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    throwWindCharge();
    HunterMob target = hunter.zombie(0.5D, 2.5D);
    hunter.bench.player.setFallDistance(7F);

    try (MockedStatic<AdaptApi> api = bukkit()) {
      hunter.bench.adapt.post(new EntityDamageByEntityEvent(target, hunter.bench.player, hunter.bench.player,
          DamageCause.ENTITY_ATTACK, Id.minecraft("mace_smash"), BLOW, false, FinalDamage.IDENTITY));
      hunter.bench.adapt.post(new EntityAttemptSmashAttackEvent(hunter.bench.player, target, FakeItem.of("mace"), true,
          UseResult.DEFAULT));
      hunter.bench.advance(2);
    }

    assertThat(ramp(target)).isEqualTo(1 + 3);
    assertThat(windCharges()).isEqualTo(1);
    assertThat(cues).hasSize(1);
  }

  private static MockedStatic<AdaptApi> bukkit() {
    AdaptPlatform real = AdaptApi.platform();
    PlatformHost host = mock(PlatformHost.class, delegatesTo(real.host()));
    doReturn(PlatformFamily.BUKKIT).when(host).family();
    AdaptPlatform platform = new AdaptPlatform(host, real.scheduler(), real.fx(), real.viewers(), real.menus(),
        real.permissions(), real.protection(), real.recipes());
    MockedStatic<AdaptApi> api = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    api.when(AdaptApi::platform).thenReturn(platform);
    return api;
  }
}
