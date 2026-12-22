package art.arcane.adapt.content.adaptation.hunter.upgraded;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.hunter.HunterBoons;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.HunterStrengthBuff;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.mutation.pairs.hunter.HunterKit;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HunterUpgradeHooksRuntimeTest {
  private static final Id HUNGER = Id.minecraft("hunger");
  private static final Id SCALE_KEY = Id.adapt("test/ramp_scale");
  private static final Id POLICY_KEY = Id.adapt("test/reset_policy");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Predator", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillHunter.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    subscriptions.forEach(Subscription::cancel);
    TestHook.active = false;
    ApexPredator.rampScale(SCALE_KEY, (PlayerRef p, LivingRef target) -> 1);
    ApexPredator.resetPolicy(POLICY_KEY, new ApexPredator.RampPolicy() {
      @Override
      public int onTargetChange(PlayerRef p, EntityRef next, int stacks) {
        return 0;
      }

      @Override
      public long idleMillis(PlayerRef p, long base) {
        return base;
      }
    });
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void apexGrantSeedAndMaxWorkThroughItsOwnRamp() {
    mutate();
    ApexPredator apex = learn(ApexPredator.class, 1);
    FakeLiving zombie = hostile("zombie", 2.5D);
    int cap = apex.getRampCap(1);

    assertThat(apex.grant(player, zombie, 2)).isEqualTo(2);
    assertThat(apex.grant(player, zombie, 99)).isEqualTo(cap);
    assertThat(apex.seedStacks(player, zombie, 1)).isEqualTo(1);
    apex.setRampMax(player, zombie);
    assertThat(stacks(apex, zombie)).isEqualTo(cap);
    assertThat(HunterRamp.raise(player, zombie, 1)).isEqualTo(cap);
  }

  @Test
  void apexHooksDoNothingWithoutApexPredator() {
    ApexPredator apex = upgrade(ApexPredator.class);
    FakeLiving zombie = hostile("zombie", 2.5D);
    assertThat(apex.grant(player, zombie, 2)).isZero();
    assertThat(apex.seedStacks(player, zombie, 2)).isZero();
    apex.setRampMax(player, zombie);
    assertThat(stacks(apex, zombie)).isZero();
  }

  @Test
  void apexHoldAndDecayHoldKeepTheRamp() {
    mutate();
    ApexPredator apex = learn(ApexPredator.class, 1);
    FakeLiving zombie = hostile("zombie", 2.5D);
    FakeLiving skeleton = hostile("skeleton", -1.5D);
    apex.seedStacks(player, zombie, 3);
    long now = System.currentTimeMillis();

    apex.holdDecay(player.uuid(), zombie.uuid(), now + 60_000L);
    assertThat(apex.ramps.stacks(player.uuid(), zombie.uuid(), apex.getDecayMillis(), now + 30_000L)).isEqualTo(3);

    apex.hold(player, 200);
    hit(skeleton, 10D);
    assertThat(stacks(apex, skeleton)).isEqualTo(4);
  }

  @Test
  void stepBonusAndRampScaleAddToEachRampedHit() {
    mutate();
    ApexPredator apex = learn(ApexPredator.class, 3);
    FakeLiving zombie = hostile("zombie", 2.5D);
    subscriptions.add(ApexPredator.stepBonus((PlayerRef p, EntityRef target) -> 1));

    hit(zombie, 10D);
    hit(zombie, 10D);
    assertThat(stacks(apex, zombie)).isEqualTo(3);

    ApexPredator.rampScale(SCALE_KEY, (PlayerRef p, LivingRef target) -> 2);
    hit(zombie, 10D);
    assertThat(stacks(apex, zombie)).isEqualTo(6);
  }

  @Test
  void hitStackLimitCapsTheMultiplierButNotTheStacks() {
    mutate();
    ApexPredator apex = learn(ApexPredator.class, 1);
    FakeLiving zombie = hostile("zombie", 2.5D);
    List<Integer> seen = new ArrayList<>();
    subscriptions.add(ApexPredator.hitStackLimit((PlayerRef p, EntityDamageByEntityEvent e) -> 1));
    subscriptions.add(ApexPredator.onStacks((PlayerRef owner, LivingRef target, int stacks) -> seen.add(stacks)));

    hit(zombie, 10D);
    assertThat(hit(zombie, 10D).damage()).isEqualTo(10D);
    assertThat(stacks(apex, zombie)).isEqualTo(2);
    assertThat(seen).containsExactly(1, 2);
  }

  @Test
  void rampRulesRaiseTheCapAndPayOvercapStacksAtTheirShare() {
    mutate();
    ApexPredator apex = learn(ApexPredator.class, 1);
    FakeLiving zombie = hostile("zombie", 2.5D);
    int cap = apex.getRampCap(1);
    double perStack = apex.getPerStackBonus(1);
    subscriptions.add(ApexPredator.rampRules(new ApexPredator.RampRules() {
      @Override
      public int capBonus(PlayerRef p, EntityRef target) {
        return 2;
      }

      @Override
      public long decayBonusMillis(PlayerRef p, EntityRef target) {
        return 1000L;
      }

      @Override
      public double overcapShare(PlayerRef p, EntityRef target) {
        return 0.5D;
      }
    }));

    double damage = 0D;
    for (int i = 0; i < cap + 4; i++) {
      damage = hit(zombie, 10D).damage();
    }
    assertThat(stacks(apex, zombie)).isEqualTo(cap + 2);
    assertThat(damage).isCloseTo(10D * (HunterRamp.damageMultiplier(cap, perStack) + 2 * perStack * 0.5D), within(1.0E-9D));
  }

  @Test
  void rampHookRaisesTheStartAndCarriesAcrossTargets() {
    mutate();
    ApexPredator apex = learn(ApexPredator.class, 3);
    FakeLiving zombie = hostile("zombie", 2.5D);
    FakeLiving skeleton = hostile("skeleton", -1.5D);
    TestHook.active = true;
    ApexPredator.ramp(new TestHook());

    hit(zombie, 10D);
    assertThat(stacks(apex, zombie)).isEqualTo(3);
    hit(skeleton, 10D);
    assertThat(stacks(apex, skeleton)).isEqualTo(4);
  }

  @Test
  void resetPolicyKeepsStacksAcrossATargetChange() {
    mutate();
    ApexPredator apex = learn(ApexPredator.class, 3);
    FakeLiving zombie = hostile("zombie", 2.5D);
    FakeLiving skeleton = hostile("skeleton", -1.5D);
    ApexPredator.resetPolicy(POLICY_KEY, new ApexPredator.RampPolicy() {
      @Override
      public int onTargetChange(PlayerRef p, EntityRef next, int stacks) {
        return stacks;
      }

      @Override
      public long idleMillis(PlayerRef p, long base) {
        return base * 2;
      }
    });

    hit(zombie, 10D);
    hit(zombie, 10D);
    hit(skeleton, 10D);
    assertThat(stacks(apex, skeleton)).isEqualTo(3);
  }

  @Test
  void projectileRulesLetShotsBuildTheRampAtTheirShare() {
    mutate();
    ApexPredator apex = learn(ApexPredator.class, 1);
    FakeLiving zombie = hostile("zombie", 6.5D);
    subscriptions.add(ApexPredator.projectileRamp(new ApexPredator.ProjectileRule() {
      @Override
      public double share(PlayerRef shooter, ProjectileRef projectile, int level) {
        return 0.5D;
      }

      @Override
      public long decayMillis(PlayerRef shooter) {
        return 5000L;
      }
    }));

    shoot(zombie, 10D);
    double second = shoot(zombie, 10D).damage();

    assertThat(stacks(apex, zombie)).isEqualTo(2);
    assertThat(second).isCloseTo(10D * HunterRamp.damageMultiplier(2, apex.getPerStackBonus(1) * 0.5D), within(1.0E-9D));
  }

  @Test
  void projectilesDoNotRampWithoutARule() {
    mutate();
    ApexPredator apex = learn(ApexPredator.class, 1);
    FakeLiving zombie = hostile("zombie", 6.5D);
    shoot(zombie, 10D);
    assertThat(stacks(apex, zombie)).isZero();
  }

  @Test
  void frenzyGrantsWithoutADamageEventAndReportsTheGrant() {
    mutate();
    BloodFrenzy frenzy = learn(BloodFrenzy.class, 1);
    List<BloodFrenzy.Grant> grants = new ArrayList<>();
    subscriptions.add(BloodFrenzy.onFrenzy(grants::add));

    assertThat(frenzy.lastGrant(player)).isNull();
    assertThat(frenzy.activeUntil(player)).isZero();
    assertThat(frenzy.frenzy(player, 0.5D, BloodFrenzy.Cause.ABILITY, true)).isTrue();
    platform.scheduler().advance(1);

    assertThat(grants).hasSize(1);
    assertThat(grants.getFirst().cause()).isEqualTo(BloodFrenzy.Cause.ABILITY);
    assertThat(grants.getFirst().scale()).isCloseTo(frenzy.getScale(1, 0.5D), within(1.0E-9D));
    assertThat(frenzy.lastGrant(player)).isSameAs(grants.getFirst());
    assertThat(frenzy.activeUntil(player)).isGreaterThan(System.currentTimeMillis());
    assertThat(frenzy.bonus(player)).isCloseTo(HunterStrengthBuff.strengthDamageBonus(1) * frenzy.getScale(1, 0.5D), within(1.0E-9D));
    assertThat(player.hasEffect(HUNGER)).isTrue();
    assertThat(frenzy.trigger(player, hostile("zombie", 2.5D), 1D, false)).isFalse();
  }

  @Test
  void frenzyWithoutHungerSkipsTheCost() {
    mutate();
    BloodFrenzy frenzy = learn(BloodFrenzy.class, 1);
    player.setFoodLevel(0);

    assertThat(frenzy.frenzy(player, 1D, BloodFrenzy.Cause.PET, false)).isTrue();
    assertThat(player.hasEffect(HUNGER)).isFalse();
  }

  @Test
  void extendPauseAndExtendOnceStretchTheRunningFrenzy() {
    mutate();
    BloodFrenzy frenzy = learn(BloodFrenzy.class, 1);
    assertThat(frenzy.extend(player, 1000L, 5000L)).isFalse();
    assertThat(frenzy.pause(player, 1000L)).isFalse();
    assertThat(frenzy.extendOnce(player, 20)).isZero();
    frenzy.frenzy(player, 1D, BloodFrenzy.Cause.ABILITY, true);
    long until = frenzy.activeUntil(player);

    assertThat(frenzy.extend(player, 1000L, 60_000L)).isTrue();
    assertThat(frenzy.activeUntil(player)).isEqualTo(until + 1000L);
    assertThat(frenzy.pause(player, 500L)).isTrue();
    assertThat(frenzy.activeUntil(player)).isEqualTo(until + 1500L);
    assertThat(frenzy.extendOnce(player, 20)).isPositive();
    assertThat(frenzy.extendOnce(player, 20)).isZero();
    assertThat(frenzy.activeUntil(player)).isEqualTo(until + 2500L);
  }

  @Test
  void grantAttackAndRearmAddAttackDamage() {
    mutate();
    BloodFrenzy frenzy = learn(BloodFrenzy.class, 1);
    double attack = player.attributeValue(Attributes.ATTACK_DAMAGE);

    frenzy.grantAttack(player, 0.5D, 2000L);

    assertThat(player.attributeValue(Attributes.ATTACK_DAMAGE) - attack)
        .isCloseTo(HunterStrengthBuff.strengthDamageBonus(1) * 0.5D, within(1.0E-9D));
    assertThat(frenzy.bonus(player)).isCloseTo(HunterStrengthBuff.strengthDamageBonus(1) * 0.5D, within(1.0E-9D));

    frenzy.frenzy(player, 1D, BloodFrenzy.Cause.ABILITY, false);
    player.removeEffect(Id.minecraft("regeneration"));
    assertThat(frenzy.frenzy(player, 1D, BloodFrenzy.Cause.ABILITY, false)).isTrue();
    frenzy.rearm(player);
    player.removeEffect(Id.minecraft("regeneration"));
    List<BloodFrenzy.Grant> grants = new ArrayList<>();
    subscriptions.add(BloodFrenzy.onFrenzy(grants::add));
    assertThat(frenzy.frenzy(player, 1D, BloodFrenzy.Cause.ABILITY, false)).isTrue();
    assertThat(grants.getFirst().damageBonus()).isPositive();
  }

  @Test
  void costOverridesRefuseOrReplaceTheHungerCost() {
    mutate();
    BloodFrenzy frenzy = learn(BloodFrenzy.class, 1);
    List<Integer> fired = new ArrayList<>();
    BloodFrenzy.Verdict[] verdict = {BloodFrenzy.Verdict.REFUSE};
    subscriptions.add(BloodFrenzy.costOverride(new BloodFrenzy.Cost() {
      @Override
      public BloodFrenzy.Verdict verdict(PlayerRef p) {
        return verdict[0];
      }

      @Override
      public void fired(PlayerRef p, int level) {
        fired.add(level);
      }
    }));

    assertThat(frenzy.frenzy(player, 0.5D, BloodFrenzy.Cause.ABILITY, true)).isFalse();

    verdict[0] = BloodFrenzy.Verdict.REPLACE;
    player.setFoodLevel(0);
    assertThat(frenzy.frenzy(player, 0.5D, BloodFrenzy.Cause.ABILITY, true)).isTrue();
    assertThat(player.hasEffect(HUNGER)).isFalse();
    assertThat(player.hasEffect(Id.minecraft("poison"))).isFalse();
    assertThat(fired).containsExactly(1);
  }

  @Test
  void missingShareProvidersGrowTheFrenzyAndTriggerStartsOne() {
    mutate();
    BloodFrenzy frenzy = learn(BloodFrenzy.class, 1);
    List<BloodFrenzy.Grant> grants = new ArrayList<>();
    subscriptions.add(BloodFrenzy.onFrenzy(grants::add));
    subscriptions.add(BloodFrenzy.missingShare((PlayerRef p) -> 0.8D));

    assertThat(frenzy.trigger(player, hostile("zombie", 2.5D), 0.5D, true)).isTrue();

    assertThat(grants.getFirst().scale()).isCloseTo(frenzy.getScale(1, 0.2D) * 0.5D, within(1.0E-9D));
    assertThat(grants.getFirst().cause()).isEqualTo(BloodFrenzy.Cause.TRIGGER);
  }

  @Test
  void fireStruckRunsBloodFrenzyWhenHeld() {
    mutate();
    BloodFrenzy frenzy = learn(BloodFrenzy.class, 1);
    assertThat(HunterStruck.holdsStruck(player)).isTrue();

    HunterBoons.fireStruck(player, 4D);

    assertThat(frenzy.lastGrant(player)).isNotNull();
    assertThat(frenzy.lastGrant(player).cause()).isEqualTo(BloodFrenzy.Cause.ABILITY);
  }

  @Test
  void stalkersTrailStartsListsAndUnboundsTrails() {
    mutate();
    StalkersTrail trail = learn(StalkersTrail.class, 1);
    FakeLiving near = hostile("zombie", 4.5D);
    FakeLiving far = hostile("skeleton", 80.5D);

    assertThat(trail.start(player, near, 100)).isTrue();
    assertThat(trail.start(player, far, 100)).isTrue();
    assertThat(trail.trailedBy(player, 20D)).containsExactly(near);
    assertThat(trail.trailedBy(player, 200D)).containsExactly(near, far);

    trail.onTick();
    platform.scheduler().advance(2);
    assertThat(trail.trailPoints(player)).isNotEmpty();

    trail.wounds.forget(player.uuid());
    trail.start(player, far, 100);
    assertThat(trail.trailedPrey(player)).isNull();
    trail.unbound(player, 100);
    assertThat(trail.trailedPrey(player)).isSameAs(far);
    assertThat(HunterSnares.of(player)).isSameAs(trail.snares());
  }

  @Test
  void refreshStartsATrailOnlyWithStalkersTrail() {
    StalkersTrail trail = upgrade(StalkersTrail.class);
    FakeLiving zombie = hostile("zombie", 4.5D);
    assertThat(trail.refresh(player, zombie)).isFalse();
    assertThat(trail.wounds.trails(player.uuid(), zombie.uuid())).isFalse();

    mutate();
    learn(StalkersTrail.class, 1);
    assertThat(trail.refresh(player, zombie)).isTrue();
    assertThat(trail.wounds.trails(player.uuid(), zombie.uuid())).isTrue();
  }

  @Test
  void hunterKitApexIsTheHeldApexPredator() {
    assertThat(HunterKit.apex(player)).isNull();
    mutate();
    ApexPredator apex = learn(ApexPredator.class, 1);
    FakeLiving zombie = hostile("zombie", 2.5D);

    assertThat(HunterKit.apex(player)).isSameAs(apex);
    long now = System.currentTimeMillis();
    HunterKit.apex(player).ramps.set(player.uuid(), zombie.uuid(), 2, now);
    assertThat(apex.ramps.stacks(player.uuid(), zombie.uuid(), apex.getDecayMillis(), now)).isEqualTo(2);
  }

  @Test
  void creditedPreciseKillsRollTrophiesWithTheirBonus() {
    mutate();
    StalkersTrail trail = learn(StalkersTrail.class, 1);
    subscriptions.add(StalkersTrail.trophyChanceBonus((PlayerRef p, EntityRef victim) -> 1D));
    FakeLiving plain = hostile("zombie", 2.5D);
    FakeLiving credited = hostile("zombie", -1.5D);

    assertThat(count(kill(plain), "rotten_flesh")).isZero();

    trail.creditPreciseKill(player, credited);
    assertThat(count(kill(credited), "rotten_flesh")).isEqualTo(trail.getTrophyAmount(1));
  }

  private int stacks(ApexPredator apex, EntityRef target) {
    return apex.ramps.stacks(player.uuid(), target.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private EntityDamageByEntityEvent shoot(FakeLiving target, double damage) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), target.location());
    arrow.setShooter(player);
    return adapt.post(new EntityDamageByEntityEvent(target, arrow, player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), damage, false, FinalDamage.IDENTITY));
  }

  private EntityDeathEvent kill(FakeLiving victim) {
    return adapt.post(new EntityDeathEvent(victim, player, player, player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 0));
  }

  private int count(EntityDeathEvent death, String type) {
    int total = 0;
    List<ItemRef> all = new ArrayList<>(death.drops());
    all.addAll(player.inventory().contents());
    for (ItemRef item : all) {
      if (item != null && !item.isEmpty() && item.type().equals(Id.minecraft(type))) {
        total += item.amount();
      }
    }
    return total;
  }

  private FakeLiving hostile(String type, double x) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(platform.world(), x, 61D, 0.5D));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    platform.world().add(mob);
    platform.host().track(mob);
    return mob;
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("hunter", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("hunter"), registry.getSkill("stealth"), "Predator"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = upgrade(type);
    profile.getData().getSkillLine("hunter").setAdaptation(upgrade, level);
    return upgrade;
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type) {
    return SkillHost.of(registry.getSkill("hunter")).getUpgrades().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
  }

  /** Starts new ramps at 3 and carries stacks across every target change while a test runs. */
  private static final class TestHook implements ApexPredator.RampHook {
    private static volatile boolean active;

    @Override
    public int start(PlayerRef p, LivingRef target, int stacks) {
      return active ? 3 : stacks;
    }

    @Override
    public boolean carry(PlayerRef p, LivingRef from, LivingRef to) {
      return active;
    }
  }
}
