package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The hooks pair abilities call on the ranged skill's own adaptations and kit classes. */
class RangedKitHooksTest {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id TIPPED = Id.minecraft("tipped_arrow");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillKinetics.class));
    bench.player.holding(new FakeItem(Id.minecraft("bow"), 1));
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void fullDrawDamageCountsPowerAndCrossbowSpeed() {
    assertThat(RangedBows.fullDrawDamage(new FakeItem(Id.minecraft("bow"), 1))).isEqualTo(6D);
    assertThat(RangedBows.fullDrawDamage(new FakeItem(Id.minecraft("bow"), 1).enchant("power", 5))).isEqualTo(15D);
    assertThat(RangedBows.fullDrawDamage(new FakeItem(Id.minecraft("crossbow"), 1))).isEqualTo(7D);
  }

  @Test
  void fullDrawIsACriticalOrCrossbowShot() {
    FakeProjectile plain = arrow();
    FakeProjectile critical = arrow();
    critical.setCritical(true);
    FakeProjectile bolt = arrow();
    bolt.setShotFromCrossbow(true);

    assertThat(RangedShots.fullDraw(plain)).isFalse();
    assertThat(RangedShots.fullDraw(critical)).isTrue();
    assertThat(RangedShots.fullDraw(bolt)).isTrue();
  }

  @Test
  void stampOwnerMakesThePlayerTheShooter() {
    FakeProjectile snowball = bench.world.add(new FakeProjectile(Id.minecraft("snowball"), bench.player.eyeLocation()));

    RangedShots.stampOwner(snowball, bench.player);

    assertThat(snowball.shooter()).isSameAs(bench.player);
  }

  @Test
  void fromBowLoosesAPaidCriticalArrowWithTheBowsEnchantments() {
    bench.player.inventory().setItem(5, new FakeItem(ARROW, 2));
    ItemRef bow = new FakeItem(Id.minecraft("bow"), 1).enchant("power", 1).enchant("flame", 1);

    ProjectileRef arrow = RangedShots.fromBow(bench.player, bow, new Vec3(0D, 0D, 3D));

    assertThat(arrow).isNotNull();
    assertThat(arrow.isCritical()).isTrue();
    assertThat(arrow.damage()).isEqualTo(3D);
    assertThat(arrow.fireTicks()).isEqualTo(100);
    assertThat(arrow.pickupRule()).isEqualTo(ArrowPickup.ALLOWED);
    assertThat(arrow.velocity().z()).isEqualTo(3D);
    assertThat(bench.player.inventory().item(5).amount()).isEqualTo(1);
  }

  @Test
  void fromBowCostsNothingWithInfinityAndFailsWithoutArrows() {
    ItemRef plainBow = new FakeItem(Id.minecraft("bow"), 1);
    assertThat(RangedShots.fromBow(bench.player, plainBow, new Vec3(0D, 0D, 3D))).isNull();

    ProjectileRef free = RangedShots.fromBow(bench.player, new FakeItem(Id.minecraft("bow"), 1).enchant("infinity", 1),
        new Vec3(0D, 0D, 3D));

    assertThat(free).isNotNull();
    assertThat(free.pickupRule()).isEqualTo(ArrowPickup.CREATIVE_ONLY);
  }

  @Test
  void isShardIsTrueOnlyWhileAbilityDamageIsDealt() {
    List<Boolean> shard = new ArrayList<>();
    FakeLiving mob = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, 3.5D, SignatureBench.Y, 3.5D)) {
      @Override
      public void damage(double amount, EntityRef source) {
        shard.add(ShotFilter.isShard(hit(this, arrow(), amount)));
        super.damage(amount, source);
      }
    });
    mob.trait(EntityTrait.MONSTER);
    mob.setHealth(20D);

    assertThat(ShotFilter.isShard(hit(mob, arrow(), 2D))).isFalse();
    AbilityDamage.deal(mob, 2D, bench.player);

    assertThat(shard).isNotEmpty().containsOnly(true);
  }

  @Test
  void pinSlowsAMobAtThePlayersPinningShotStrength() {
    RangedPinningShot pinning = learn(RangedPinningShot.ID, RangedPinningShot.class, 0);
    double speed = zombie.attributeValue(Attributes.MOVEMENT_SPEED);
    assertThat(pinning.pin(bench.player, zombie, 40)).isFalse();

    learn(RangedPinningShot.ID, RangedPinningShot.class, 3);

    assertThat(pinning.pin(bench.player, bench.player, 40)).isFalse();
    assertThat(pinning.pin(bench.player, zombie, 40)).isTrue();
    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isLessThan(speed);
  }

  @Test
  void trackDrawsTheArcOnlyForAPlayerWithTrajectorySight() {
    bench.platform.fx().clear();
    RangedTrajectorySight.track(bench.player, new Vec3(0D, 0.4D, 1.2D), 0.03D);
    assertThat(bench.platform.fx().particles()).isEmpty();

    learn(RangedTrajectorySight.ID, RangedTrajectorySight.class, 5);
    RangedTrajectorySight.track(bench.player, new Vec3(0D, 0.4D, 1.2D), 0.03D);

    assertThat(bench.platform.fx().particles()).isNotEmpty();
  }

  @Test
  void contributeRecoverySwapsWhatAnArrowHitHandsBack() {
    RangedArrowRecovery recovery = learn(RangedArrowRecovery.ID, RangedArrowRecovery.class, 1);
    recovery.getConfig().hitChance = new double[]{100D};
    RangedArrowRecovery.contributeRecovery(Id.adapt("test/tipped"),
        (ProjectileRef arrow) -> arrow.item() != null && TIPPED.equals(arrow.item().type()) ? new FakeItem(ARROW, 1) : null);
    try {
      FakeProjectile arrow = loose(new FakeItem(TIPPED, 1));
      strike(arrow);
      bench.advance(2);

      assertThat(count(ARROW)).isEqualTo(1);
      assertThat(count(TIPPED)).isZero();
    } finally {
      RangedArrowRecovery.contributeRecovery(Id.adapt("test/tipped"), (ProjectileRef arrow) -> null);
    }
  }

  @Test
  void anEmptyContributionRecoversNothing() {
    RangedArrowRecovery recovery = learn(RangedArrowRecovery.ID, RangedArrowRecovery.class, 1);
    recovery.getConfig().hitChance = new double[]{100D};
    RangedArrowRecovery.contributeRecovery(Id.adapt("test/none"), (ProjectileRef arrow) -> FakeItem.empty());
    try {
      FakeProjectile arrow = loose(new FakeItem(ARROW, 1));
      strike(arrow);
      bench.advance(2);

      assertThat(count(ARROW)).isZero();
      assertThat(arrow.pickupRule()).isEqualTo(ArrowPickup.ALLOWED);
    } finally {
      RangedArrowRecovery.contributeRecovery(Id.adapt("test/none"), (ProjectileRef arrow) -> null);
    }
  }

  @Test
  void bowKeyClaimsAPressOnceForAnActiveAbility() {
    bench.ability("ranged", "kinetics", AbilitySlot.THIRD, 1);
    PairAbility<?> owner = bench.handler("ranged", "kinetics", AbilitySlot.THIRD, PairAbility.class);
    PlayerSwapHandItemsEvent press = swap();

    assertThat(RangedKeys.bowKey(press, owner)).isSameAs(bench.player);
    assertThat(press.isCancelled()).isTrue();
    assertThat(RangedKeys.bowKey(press, owner)).isNull();

    bench.player.setSneaking(true);
    assertThat(RangedKeys.bowKey(swap(), owner)).isNull();
  }

  @Test
  void bowKeyIgnoresAPressWithoutABowOrTheAbility() {
    bench.kit.mutate("ranged", "kinetics");
    PairAbility<?> unlearned = bench.handler("ranged", "kinetics", AbilitySlot.THIRD, PairAbility.class);
    assertThat(RangedKeys.bowKey(swap(), unlearned)).isNull();

    bench.kit.learn("ranged", "kinetics", AbilitySlot.THIRD, 1);
    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));
    assertThat(RangedKeys.bowKey(swap(), unlearned)).isNull();
  }

  @Test
  void projectileMemoKeepsAValueUntilTheProjectileLeavesForGood() {
    ProjectileMemo<String> memo = ProjectileMemo.create();
    FakeProjectile arrow = arrow();
    memo.set(arrow, "tagged");

    RangedProjectiles.forgetRemoved(arrow, EntityRemoveEvent.Cause.UNLOAD);
    bench.advance(2);
    assertThat(memo.get(arrow)).isEqualTo("tagged");

    RangedProjectiles.forgetRemoved(arrow, EntityRemoveEvent.Cause.DESPAWN);
    bench.advance(2);
    assertThat(memo.has(arrow)).isFalse();
    assertThat(memo.getOrDefault(arrow, "none")).isEqualTo("none");
  }

  @Test
  void markCopyTagsOnlyTheCopy() {
    FakeProjectile original = arrow();
    FakeProjectile copy = arrow();

    RangedProjectiles.markCopy(copy);

    assertThat(RangedProjectiles.isCopy(copy)).isTrue();
    assertThat(RangedProjectiles.isCopy(original)).isFalse();
  }

  @Test
  void flySetsSpeedAlongTheDirectionAndFallsBackToForward() {
    FakeProjectile arrow = arrow();

    HeartseekerGuidance.fly(arrow, new Vec3(3D, 0D, 4D), 2D);
    assertThat(arrow.velocity().x()).isCloseTo(1.2D, within(1.0E-9D));
    assertThat(arrow.velocity().z()).isCloseTo(1.6D, within(1.0E-9D));

    HeartseekerGuidance.fly(arrow, new Vec3(0D, 0D, 0D), 1.5D);
    assertThat(arrow.velocity().z()).isCloseTo(1.5D, within(1.0E-9D));
  }

  @Test
  void trailDrawsTheAccentForPlainViewersAndNothingWithoutOne() {
    RangedTrajectorySight owner = learn(RangedTrajectorySight.ID, RangedTrajectorySight.class, 1);
    FakeProjectile arrow = arrow();
    bench.platform.fx().clear();

    HeartseekerGuidance.trail(owner, arrow, null);
    assertThat(bench.platform.fx().particles()).isEmpty();

    HeartseekerGuidance.trail(owner, arrow, ParticleSpec.of(Id.minecraft("crit")));
    assertThat(bench.platform.fx().particles()).isNotEmpty();
  }

  private PlayerSwapHandItemsEvent swap() {
    return new PlayerSwapHandItemsEvent(bench.player, FakeItem.empty(), bench.player.inventory().mainHand());
  }

  private <A extends art.arcane.adapt.api.content.Adaptation<?>> A learn(Id id, Class<A> type, int level) {
    A adaptation = PairAbility.owned(id, type);
    assertThat(adaptation).isNotNull();
    bench.profile.getData().getSkillLine("ranged").setAdaptation(adaptation, level);
    return adaptation;
  }

  private FakeProjectile arrow() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(ARROW, bench.player.eyeLocation()));
    arrow.setShooter(bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 3D));
    return arrow;
  }

  private FakeProjectile loose(ItemRef carried) {
    FakeProjectile arrow = arrow();
    arrow.setItem(carried);
    arrow.setPickupRule(ArrowPickup.ALLOWED);
    bench.adapt.post(new EntityShootBowEvent(bench.player, bench.player.inventory().mainHand(), carried, arrow,
        Hand.MAIN_HAND, 1F, true));
    return arrow;
  }

  private void strike(FakeProjectile arrow) {
    arrow.moveTo(zombie.location().add(0D, 1D, 0D));
    bench.adapt.post(new ProjectileHitEvent(arrow, zombie, null, null));
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, FakeProjectile arrow, double damage) {
    return new EntityDamageByEntityEvent(target, arrow, bench.player, DamageCause.PROJECTILE, ARROW, damage, false,
        FinalDamage.IDENTITY);
  }

  private int count(Id type) {
    int total = 0;
    for (ItemRef stack : bench.player.inventory().contents()) {
      if (stack != null && !stack.isEmpty() && type.equals(stack.type())) {
        total += stack.amount();
      }
    }
    return total;
  }
}
