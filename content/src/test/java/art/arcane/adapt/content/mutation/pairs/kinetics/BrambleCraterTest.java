package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Herbalism, first ability: Bramble Crater roots the pack around a smash in thorns. */
class BrambleCraterTest {
  private static final Id SEEDS = Id.minecraft("wheat_seeds");

  @TempDir
  Path data;

  private KineticsBench k;
  private final List<FakeLiving> mobs = new ArrayList<>();

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "herbalism", SkillHerbalism.class);
    k.holdMace();
  }

  @AfterEach
  void stop() {
    for (FakeLiving mob : mobs) {
      Roots.release(mob);
    }
    k.close();
  }

  @Test
  void aSmashRootsEachFoeNearItForOneSeedApiece() {
    k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    seeds(5);
    FakeLiving struck = zombie(1.5D, 0.5D);
    FakeLiving near = zombie(3.5D, 0.5D);

    k.smash(struck, 3F);

    assertThat(Roots.rooted(struck)).isTrue();
    assertThat(Roots.rooted(near)).isTrue();
    assertThat(k.bench.count(SEEDS)).isEqualTo(3);
  }

  @Test
  void withoutSeedsOrCropsNothingGrowsAndNoCooldownStarts() {
    BrambleCrater ability = k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    FakeLiving struck = zombie(1.5D, 0.5D);

    k.smash(struck, 3F);

    assertThat(Roots.rooted(struck)).isFalse();
    assertThat(k.bench.ready(ability)).isTrue();
  }

  @Test
  void oneSeedRootsOnlyTheNearestFoe() {
    k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    seeds(1);
    FakeLiving struck = zombie(1.5D, 0.5D);
    FakeLiving near = zombie(3.5D, 0.5D);

    k.smash(struck, 3F);

    assertThat(Roots.rooted(struck)).isTrue();
    assertThat(Roots.rooted(near)).isFalse();
    assertThat(k.bench.count(SEEDS)).isZero();
  }

  @Test
  void theTopLevelReachesFartherAndHoldsLonger() {
    k.learn(AbilitySlot.FIRST, 3, BrambleCrater.class);
    seeds(5);
    FakeLiving struck = zombie(1.5D, 0.5D);
    FakeLiving far = zombie(7D, 0.5D);

    k.smash(struck, 3F);
    k.bench.advance(40);

    assertThat(Roots.rooted(far)).isTrue();
    assertThat(Roots.rooted(struck)).isTrue();
    k.bench.advance(10);
    assertThat(Roots.rooted(struck)).isFalse();
  }

  @Test
  void theFirstLevelMissesAFoeBeyondItsReach() {
    k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    seeds(5);
    FakeLiving struck = zombie(1.5D, 0.5D);
    FakeLiving far = zombie(7D, 0.5D);

    k.smash(struck, 3F);

    assertThat(Roots.rooted(far)).isFalse();
    assertThat(k.bench.count(SEEDS)).isEqualTo(4);
  }

  @Test
  void aPlayerIsOnlySlowedAndTakesNoThorns() {
    k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    seeds(5);
    FakeLiving struck = zombie(1.5D, 0.5D);
    FakePlayer other = k.bench.platform.player("Other", 2.5D, SignatureBench.Y, 0.5D);

    k.smash(struck, 3F);
    double health = other.health();
    k.bench.advance(25);

    assertThat(Roots.rooted(other)).isFalse();
    assertThat(other.hasEffect(BrambleCrater.SLOWNESS)).isTrue();
    assertThat(other.health()).isCloseTo(health, within(1.0E-9D));
  }

  @Test
  void theRootsPrickOncePerSecond() {
    k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    seeds(5);
    FakeLiving struck = zombie(1.5D, 0.5D);
    k.smash(struck, 3F);
    double health = struck.health();

    k.bench.advance(20);

    assertThat(struck.health()).isLessThan(health);
  }

  @Test
  void yourMaceHitsHarderOnlyWhileTheRootHolds() {
    k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    seeds(5);
    FakeLiving struck = zombie(1.5D, 0.5D);
    k.smash(struck, 3F);

    double held = k.bench.adapt.post(k.damage(struck, "player_attack", 10D)).damage();
    k.bench.advance(30);
    double freed = k.bench.adapt.post(k.damage(struck, "player_attack", 10D)).damage();

    assertThat(held).isCloseTo(12D, within(1.0E-9D));
    assertThat(freed).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aNaturalCreatureThatDiesInTheRootsFeedsYou() {
    k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    seeds(5);
    FakeLiving struck = zombie(1.5D, 0.5D);
    k.bench.player.setFoodLevel(10);
    k.bench.player.setSaturation(0F);
    k.smash(struck, 3F);

    die(struck);

    assertThat(k.bench.player.foodLevel()).isEqualTo(11);
    assertThat(k.bench.player.saturation()).isCloseTo(1F, within(1.0E-6F));
  }

  @Test
  void aSpawnerCreatureFeedsNothing() {
    k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    seeds(5);
    FakeLiving struck = zombie(1.5D, 0.5D);
    MobOrigin.record(struck, CreatureSpawnEvent.Reason.SPAWNER);
    k.bench.player.setFoodLevel(10);
    k.bench.player.setSaturation(0F);
    k.smash(struck, 3F);

    die(struck);

    assertThat(k.bench.player.foodLevel()).isEqualTo(10);
  }

  @Test
  void theCooldownHoldsTheNextSmash() {
    BrambleCrater ability = k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    seeds(5);
    FakeLiving struck = zombie(1.5D, 0.5D);
    k.smash(struck, 3F);
    Roots.release(struck);

    k.smash(struck, 3F);

    assertThat(k.bench.ready(ability)).isFalse();
    assertThat(Roots.rooted(struck)).isFalse();
    assertThat(k.bench.count(SEEDS)).isEqualTo(4);
  }

  @Test
  void onBukkitTheMaceSmashHitGrowsTheRoots() {
    k.learn(AbilitySlot.FIRST, 1, BrambleCrater.class);
    seeds(5);
    FakeLiving struck = zombie(1.5D, 0.5D);
    FakeLiving near = zombie(3.5D, 0.5D);

    try (MockedStatic<AdaptApi> platform = k.bukkit()) {
      k.smash(struck, 3F);
      assertThat(Roots.rooted(struck)).isFalse();
      double damage = k.bench.adapt.post(k.damage(struck, "mace_smash", 10D)).damage();

      assertThat(Roots.rooted(struck)).isTrue();
      assertThat(Roots.rooted(near)).isTrue();
      assertThat(damage).isCloseTo(12D, within(1.0E-9D));
    }
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = k.zombie(x, z);
    mobs.add(zombie);
    return zombie;
  }

  private void seeds(int count) {
    k.bench.player.inventory().setItem(5, FakeItem.of("wheat_seeds").copyWithAmount(count));
  }

  private void die(FakeLiving victim) {
    k.bench.adapt.post(new EntityDeathEvent(victim, k.bench.player, k.bench.player, k.bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }
}
