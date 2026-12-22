package art.arcane.adapt.content.adaptation.sword.upgraded;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The accessors and extension points the sword pair abilities call on Witherblade, Tempest Flow and Duelist's Verdict. */
class SwordUpgradeHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Duelist", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    mutate();
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void witherbladeApplyLaysTheWitherAndAskedForAgainWaitsOutTheCooldown() {
    Witherblade witherblade = learn(Witherblade.class, 1);
    FakeLiving target = zombie();

    assertThat(witherblade.apply(player, target)).isTrue();
    assertThat(target.effect(Id.minecraft("wither"))).isNotNull();
    assertThat(witherblade.apply(player, zombie())).isFalse();
  }

  @Test
  void witherbladeApplyStacksIgnoresTheCooldownAndApplyHitKeepsIt() {
    Witherblade witherblade = learn(Witherblade.class, 1);
    FakeLiving first = zombie();
    FakeLiving second = zombie();
    FakeLiving third = zombie();

    witherblade.applyHit(player, first);
    witherblade.applyStacks(player, second);
    witherblade.applyHit(player, third);

    assertThat(first.effect(Id.minecraft("wither"))).isNotNull();
    assertThat(second.effect(Id.minecraft("wither"))).isNotNull();
    assertThat(third.effect(Id.minecraft("wither"))).isNull();
  }

  @Test
  void witherbladeBleedPulsesAreReportedAndBleedingFromTracksTheOwner() {
    Witherblade witherblade = learn(Witherblade.class, 1);
    FakeLiving target = zombie();
    List<Boolean> pulses = new ArrayList<>();
    Subscription sub = Witherblade.onBleed((PlayerRef a, LivingRef t, long left, boolean noJump, boolean died) -> pulses.add(noJump));

    assertThat(witherblade.bleed(player, target, 3_000L, true)).isTrue();
    assertThat(witherblade.bleedingFrom(target, player)).isTrue();
    platform.scheduler().advance(6);
    sub.cancel();

    assertThat(pulses).isNotEmpty().containsOnly(true);
    FakePlayer other = platform.player("Other", 5.5D, 61D, 0.5D);
    assertThat(witherblade.bleedingFrom(target, other)).isFalse();
  }

  @Test
  void witherbladeApplyBleedHasNoCooldown() {
    Witherblade witherblade = learn(Witherblade.class, 1);
    FakeLiving target = zombie();

    assertThat(witherblade.applyBleed(player, target)).isTrue();
    assertThat(witherblade.applyBleed(player, target)).isTrue();
  }

  @Test
  void detonateBleedEndsThePulsesAndReturnsTheDamageLeft() {
    Witherblade witherblade = learn(Witherblade.class, 1);
    FakeLiving target = zombie();
    assertThat(witherblade.detonateBleed(target)).isZero();

    witherblade.bleed(player, target, 3_000L, false);
    double left = witherblade.detonateBleed(target);
    double health = target.health();
    platform.scheduler().advance(40);

    assertThat(left).isGreaterThan(0D);
    assertThat(target.health()).isEqualTo(health);
    assertThat(witherblade.bleedingFrom(target, player)).isFalse();
    assertThat(witherblade.detonateBleed(target)).isZero();
  }

  @Test
  void tempestFlowAddStacksUpToTheCapAndDropOneRemovesOne() {
    TempestFlow tempest = learn(TempestFlow.class, 1);
    int cap = tempest.getStackCap(1);

    assertThat(tempest.add(player)).isEqualTo(1);
    assertThat(tempest.addStacks(player, 50)).isEqualTo(cap);
    tempest.dropOne(player);

    assertThat(tempest.flow.stacks(player.uuid(), System.currentTimeMillis())).isEqualTo(cap - 1);
    assertThat(tempest.addStacks(player, 0)).isEqualTo(cap - 1);
  }

  @Test
  void tempestFlowAddIsZeroWithoutTheUpgrade() {
    assertThat(upgrade(TempestFlow.class).add(player)).isZero();
  }

  @Test
  void tempestFlowSlashReportsBonusDamageAndAMarkedCritReleasesIt() {
    TempestFlow tempest = learn(TempestFlow.class, 1);
    FakeLiving target = zombie();
    List<Double> damages = new ArrayList<>();
    List<Boolean> full = new ArrayList<>();
    Subscription slash = TempestFlow.onSlash((PlayerRef p, double damage, Vec3 facing, List<LivingRef> hit, boolean fullStack) -> {
      damages.add(damage);
      full.add(fullStack);
    });
    Subscription bonus = TempestFlow.slashBonus((PlayerRef p, LivingRef t) -> 2D);
    tempest.addStacks(player, tempest.getStackCap(1));

    double released = hit(target, 5D, true, true).damage();
    platform.scheduler().advance(2);
    slash.cancel();
    bonus.cancel();

    assertThat(released).isCloseTo(5D + tempest.getSlashDamage(1) + 2D, within(1.0E-9D));
    assertThat(damages).containsExactly(tempest.getSlashDamage(1));
    assertThat(full).containsExactly(true);
  }

  @Test
  void protectAndKeepOnDamageKeepTheFlowThroughAHit() {
    TempestFlow tempest = learn(TempestFlow.class, 1);
    tempest.addStacks(player, 2);
    tempest.protect(player.uuid(), System.currentTimeMillis() + 60_000L);
    adapt.post(new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 3D, FinalDamage.IDENTITY));
    assertThat(tempest.flow.stacks(player.uuid(), System.currentTimeMillis())).isEqualTo(2);

    tempest.protect(player.uuid(), 0L);
    UUID kept = player.uuid();
    Subscription keep = TempestFlow.keepOnDamage((PlayerRef p) -> p.uuid().equals(kept));
    adapt.post(new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 3D, FinalDamage.IDENTITY));
    assertThat(tempest.flow.stacks(player.uuid(), System.currentTimeMillis())).isPositive();
    keep.cancel();
  }

  @Test
  void grindRulesRaiseTheLimitsAndLevelsAndLowerNothing() {
    TempestFlow tempest = learn(TempestFlow.class, 1);
    long base = tempest.grindMillis(player);
    assertThat(tempest.maxGrinds(player)).isEqualTo(1);
    assertThat(tempest.grindLevelBonus(player)).isZero();

    Subscription rules = TempestFlow.grindRules(Id.adapt("test/rules"), new TempestFlow.GrindRules() {
      @Override
      public int maxGrinds(PlayerRef p) {
        return 3;
      }

      @Override
      public long grindMillis(PlayerRef p) {
        return base * 2L;
      }

      @Override
      public int levelBonus(PlayerRef p) {
        return 1;
      }
    });
    assertThat(tempest.maxGrinds(player)).isEqualTo(3);
    assertThat(tempest.grindMillis(player)).isEqualTo(base * 2L);
    assertThat(tempest.grindLevelBonus(player)).isEqualTo(1);
    rules.cancel();

    assertThat(tempest.maxGrinds(player)).isEqualTo(1);
  }

  @Test
  void duelistsVerdictDuelTargetNamesTheSingleFoeAndAForcedFoeWins() {
    DuelistsVerdict verdict = learn(DuelistsVerdict.class, 1);
    FakeLiving lone = zombie();
    assertThat(verdict.duelTarget(player)).isSameAs(lone);

    FakeLiving second = zombie();
    assertThat(verdict.duelTarget(player)).isNull();

    Subscription forced = DuelistsVerdict.forcedFoe((PlayerRef p) -> second.uuid());
    assertThat(verdict.duelTarget(player)).isSameAs(second);
    forced.cancel();
    assertThat(verdict.duelTarget(player)).isNull();
  }

  @Test
  void startDuelOverrideAndRuleDecideWhetherTheDuelBonusApplies() {
    DuelistsVerdict verdict = learn(DuelistsVerdict.class, 1);
    FakeLiving a = zombie();
    FakeLiving b = zombie();
    double plain = 10D;
    assertThat(hit(a, plain, false, false).damage()).isEqualTo(plain);

    DuelistsVerdict.startDuel(player, a, System.currentTimeMillis() + 60_000L);
    assertThat(hit(a, plain, false, false).damage()).isCloseTo(plain * (1D + verdict.getBonusDamage(1)), within(1.0E-9D));
    assertThat(hit(b, plain, false, false).damage()).isEqualTo(plain);

    Subscription override = DuelistsVerdict.duelOverride((PlayerRef p, LivingRef t) -> t.uuid().equals(b.uuid()));
    assertThat(hit(b, plain, false, false).damage()).isCloseTo(plain * (1D + verdict.getBonusDamage(1)), within(1.0E-9D));
    override.cancel();

    Subscription rule = DuelistsVerdict.engagementRule(new DuelistsVerdict.EngagementRule() {
      @Override
      public Boolean applies(PlayerRef p, LivingRef t) {
        return false;
      }

      @Override
      public double bonusShare(PlayerRef p) {
        return 0.5D;
      }
    });
    assertThat(hit(a, plain, false, false).damage()).isEqualTo(plain);
    rule.cancel();
  }

  @Test
  void awakenedIsNullWithoutAnAwakeBlade() {
    learn(DuelistsVerdict.class, 1);

    assertThat(DuelistsVerdict.awakened(player)).isNull();
  }

  @Test
  void aFistCountsAsASwordForWitherbladeWhileTheHookHolds() {
    learn(Witherblade.class, 1);
    player.holding(FakeItem.empty());
    FakeLiving bare = zombie();
    hit(bare, 4D, false, false);
    assertThat(bare.effect(Id.minecraft("wither"))).isNull();

    Subscription fist = art.arcane.adapt.content.adaptation.sword.SwordStrikes.addFist((PlayerRef p) -> true);
    FakeLiving punched = zombie();
    hit(punched, 4D, false, false);
    fist.cancel();

    assertThat(punched.effect(Id.minecraft("wither"))).isNotNull();
  }

  @Test
  void whetstoneGrindsKeepEachGrindsOwnTimeAndDropTheSpentOnes() {
    ItemRef sword = FakeItem.tool("iron_sword", 250);
    assertThat(Whetstone.grinds(sword)).isEmpty();

    Whetstone.setGrinds(sword, java.util.Map.of(Whetstone.Grind.KEEN, 5_000L, Whetstone.Grind.SERRATED, 1_000L));
    assertThat(Whetstone.grinds(sword)).containsExactlyInAnyOrder(Whetstone.Grind.KEEN, Whetstone.Grind.SERRATED);

    Whetstone.setGrinds(sword, java.util.Map.of(Whetstone.Grind.KEEN, 4_000L, Whetstone.Grind.SERRATED, 0L));
    assertThat(Whetstone.grinds(sword)).containsExactly(Whetstone.Grind.KEEN);

    Whetstone.setGrinds(sword, java.util.Map.of());
    assertThat(Whetstone.grinds(sword)).isEmpty();
  }

  @Test
  void refundSlashLetsTheNextFullFlowCritReleaseAgain() {
    TempestFlow tempest = learn(TempestFlow.class, 1);
    int cap = tempest.getStackCap(1);
    double slash = tempest.getSlashDamage(1);

    tempest.addStacks(player, cap);
    assertThat(hit(zombie(), 5D, true, true).damage()).isCloseTo(5D + slash, within(1.0E-9D));
    tempest.addStacks(player, cap);
    assertThat(hit(zombie(), 5D, true, true).damage()).isCloseTo(5D, within(1.0E-9D));

    tempest.refundSlash(player, 1D);
    tempest.addStacks(player, cap);
    assertThat(hit(zombie(), 5D, true, true).damage()).isCloseTo(5D + slash, within(1.0E-9D));
  }

  @Test
  void aWeaponOverrideMakesAPickaxeSwingASwordHitForWitherblade() {
    learn(Witherblade.class, 1);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    FakeLiving plain = zombie();
    hit(plain, 5D, false, false);
    assertThat(plain.effect(Id.minecraft("wither"))).isNull();

    FakeLiving overridden = zombie();
    EntityDamageByEntityEvent event = new EntityDamageByEntityEvent(overridden, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 5D, false, FinalDamage.IDENTITY);
    Adaptation.MeleeContext.overrideWeapon(event, FakeItem.tool("iron_sword", 250));
    adapt.post(event);

    assertThat(overridden.effect(Id.minecraft("wither"))).isNotNull();
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("swords", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("swords"), registry.getSkill("stealth"), "Duelist"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = upgrade(type);
    profile.getData().getSkillLine("swords").setAdaptation(upgrade, level);
    return upgrade;
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type) {
    return SkillHost.of(registry.getSkill("swords")).getUpgrades().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
  }

  private FakeLiving zombie() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.trait(EntityTrait.ZOMBIE);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    platform.host().track(zombie);
    return platform.world().add(zombie);
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage, boolean critical, boolean marked) {
    EntityDamageByEntityEvent event = new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, critical, FinalDamage.IDENTITY);
    if (marked) {
      CritMarks.mark(event);
    }
    return adapt.post(event);
  }
}
