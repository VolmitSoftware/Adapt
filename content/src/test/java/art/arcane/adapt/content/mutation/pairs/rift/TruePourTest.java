package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Brewing, first ability: True Pour breaks a sneak-thrown potion where the crosshair lands. */
class TruePourTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBrewing.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(REGENERATION, EffectCategory.BENEFICIAL, false);
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    bench.platform.host().effect(INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
    RiftArrivalMoves.floor(bench);
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, -90F, 0F));
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSneakThrowBreaksOnTheCreatureUnderTheCrosshairAndSortsFoeFromFriend() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);
    FakeLiving villager = villager(21.5D);

    ProjectileLaunchEvent launch = throwPotion();
    bench.advance(2);

    assertThat(launch.isCancelled()).isTrue();
    FakeProjectile broken = spawned();
    assertThat(broken.location().x()).isBetween(19.5D, 21D);
    splash(broken, List.of(EffectInstance.of(SLOWNESS, 400, 1)), zombie, villager);
    assertThat(zombie.effect(SLOWNESS)).isNotNull();
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(400);
    assertThat(villager.effect(SLOWNESS)).isNull();
  }

  @Test
  void helpLandsOnFriendsAndSkipsHostileMobs() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);
    FakeLiving villager = villager(21.5D);

    throwPotion();
    bench.advance(2);
    splash(spawned(), List.of(EffectInstance.of(REGENERATION, 200, 0)), zombie, villager, bench.player);

    assertThat(villager.effect(REGENERATION)).isNotNull();
    assertThat(bench.player.effect(REGENERATION)).isNotNull();
    assertThat(zombie.effect(REGENERATION)).isNull();
  }

  @Test
  void harmingSkipsUndeadFoesAndHealsUndeadFriendsWhileHealingHurtsUndeadFoes() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);
    FakeLiving horse = new FakeLiving(Id.minecraft("skeleton_horse"), new Loc(bench.world, 21.5D, SignatureBench.Y, 0.5D));
    horse.trait(EntityTrait.UNDEAD);
    bench.world.add(horse);
    horse.setHealth(5D);

    throwPotion();
    bench.advance(2);
    FakeProjectile broken = spawned();
    splash(broken, List.of(EffectInstance.of(INSTANT_DAMAGE, 1, 0)), zombie, horse);
    assertThat(zombie.damageTaken()).as("harming skips the undead foe").isZero();
    assertThat(horse.health()).as("harming heals the undead friend").isGreaterThan(5D);

    splash(broken, List.of(EffectInstance.of(INSTANT_HEALTH, 1, 0)), zombie, horse);
    assertThat(zombie.damageTaken()).as("healing hurts the undead foe").isGreaterThan(0D);
  }

  @Test
  void poisonAndRegenerationSkipTheUndead() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);
    bench.platform.host().effect(Id.minecraft("poison"), EffectCategory.HARMFUL, false);

    throwPotion();
    bench.advance(2);
    splash(spawned(), List.of(EffectInstance.of(Id.minecraft("poison"), 200, 0)), zombie);

    assertThat(zombie.effect(Id.minecraft("poison"))).isNull();
  }

  @Test
  void aTargetThirtyBlocksAwayIsOutOfReachAtLevelOne() {
    learn(1);
    MutationKit.zombie(bench.world, 30.5D, SignatureBench.Y, 0.5D);

    assertThat(throwPotion().isCancelled()).isFalse();
  }

  @Test
  void aTargetThirtyBlocksAwayIsInReachAtLevelTwoAndFortyAtLevelThree() {
    learn(2);
    MutationKit.zombie(bench.world, 30.5D, SignatureBench.Y, 0.5D);
    assertThat(throwPotion().isCancelled()).isTrue();
    assertThat(bench.handler("rift", "brewing", AbilitySlot.FIRST, TruePour.class).getConfig().rangeByLevel)
        .containsExactly(24D, 36D, 48D);
  }

  @Test
  void aTargetFortyBlocksAwayIsInReachAtLevelThree() {
    learn(3);
    MutationKit.zombie(bench.world, 40.5D, SignatureBench.Y, 0.5D);

    assertThat(throwPotion().isCancelled()).isTrue();
  }

  @Test
  void standingOrNothingInSightIsAnOrdinaryThrow() {
    learn(1);
    MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);
    bench.player.setSneaking(false);
    assertThat(throwPotion().isCancelled()).as("standing").isFalse();

    bench.player.setSneaking(true);
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 90F, 0F));
    clock.advance(2_000L);
    assertThat(throwPotion().isCancelled()).as("nothing the other way").isFalse();
  }

  @Test
  void aFightablePlayerInTheSplashSeesTheRiftFirstAndTheNextThrowNearAPlayerWaits() throws Exception {
    learn(1);
    noEngineCooldown();
    FakePlayer foe = bench.platform.player("Foe", 20.5D, SignatureBench.Y, 0.5D);
    MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 2D);

    ProjectileLaunchEvent first = throwPotion();
    assertThat(first.isCancelled()).isTrue();
    bench.advance(10);
    assertThat(potions()).as("still waiting at 10 ticks").isEmpty();
    bench.advance(6);
    assertThat(potions()).as("broken after 15 ticks").hasSize(1);

    clock.advance(1_500L);
    assertThat(throwPotion().isCancelled()).as("1.5 s later near a player").isFalse();
    clock.advance(2_600L);
    assertThat(throwPotion().isCancelled()).as("4.1 s later").isTrue();
    assertThat(foe.isValid()).isTrue();
  }

  @Test
  void aMobOnlySplashBreaksAtOnceAndTheNextRiftThrowWaitsOneSecond() {
    learn(1);
    MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);

    assertThat(throwPotion().isCancelled()).isTrue();
    bench.advance(1);
    assertThat(potions()).as("no wait against mobs").hasSize(1);

    TruePour pour = bench.handler("rift", "brewing", AbilitySlot.FIRST, TruePour.class);
    assertThat(bench.ready(pour)).isFalse();
    assertThat(pour.cooldownMillis(1)).isEqualTo(1_000L);
    assertThat(throwPotion().isCancelled()).as("a second throw inside the second").isFalse();
  }

  @Test
  void aPlayerWhereRegionRulesRefuseFightsIsSplashedLikeAFriend() {
    learn(1);
    FakePlayer other = bench.platform.player("Other", 20.5D, SignatureBench.Y, 0.5D);
    MutationKit.zombie(bench.world, 22.5D, SignatureBench.Y, 0.5D);
    try (ClaimPast ignored = ClaimPast.open(10D, ProtectionCheck.PVP)) {
      throwPotion();
      bench.advance(1);
      assertThat(potions()).as("no rift ring for a player who may not be fought").hasSize(1);
      splash(spawned(), List.of(EffectInstance.of(SLOWNESS, 200, 0)), other);
      assertThat(other.effect(SLOWNESS)).isNull();
    }
  }

  @Test
  void aPlayerWithoutTheMutationThrowsNormally() {
    bench.kit.mutate("rift", "brewing");
    MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);

    assertThat(throwPotion().isCancelled()).isFalse();
  }

  private void noEngineCooldown() throws Exception {
    TruePour pour = bench.handler("rift", "brewing", AbilitySlot.FIRST, TruePour.class);
    java.lang.reflect.Field field = art.arcane.adapt.content.mutation.pairs.PairAbility.Config.class
        .getDeclaredField("cooldownMillisByLevel");
    field.setAccessible(true);
    field.set(pour.getConfig(), new long[]{0L, 0L, 0L});
  }

  private void learn(int level) {
    bench.ability("rift", "brewing", AbilitySlot.FIRST, level);
    assertThat(bench.handler("rift", "brewing", AbilitySlot.FIRST, TruePour.class)).isNotNull();
  }

  private FakeLiving villager(double x) {
    FakeLiving villager = new FakeLiving(Id.minecraft("villager"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    villager.trait(EntityTrait.VILLAGER);
    return bench.world.add(villager);
  }

  private ProjectileLaunchEvent throwPotion() {
    FakeProjectile potion = new FakeProjectile(Id.minecraft("splash_potion"), bench.player.eyeLocation());
    potion.setShooter(bench.player);
    potion.setItem(potionItem());
    return bench.adapt.post(new ProjectileLaunchEvent(potion));
  }

  private static FakeItem potionItem() {
    FakeItem bottle = FakeItem.of("splash_potion");
    bottle.setPotionContents(PotionContents.of(Id.minecraft("slowness")));
    return bottle;
  }

  private List<FakeProjectile> potions() {
    return bench.world.entities().stream().filter((art.arcane.adapt.platform.entity.EntityRef e) -> e instanceof FakeProjectile)
        .map((art.arcane.adapt.platform.entity.EntityRef e) -> (FakeProjectile) e).toList();
  }

  private FakeProjectile spawned() {
    List<FakeProjectile> found = potions();
    assertThat(found).isNotEmpty();
    return found.get(found.size() - 1);
  }

  private PotionSplashEvent splash(ProjectileRef potion, List<EffectInstance> effects, LivingRef... reached) {
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef living : reached) {
      affected.put(living, 1D);
    }
    PotionSplashEvent e = bench.adapt.post(new PotionSplashEvent(potion, potionItem(), effects, affected));
    bench.advance(2);
    return e;
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
