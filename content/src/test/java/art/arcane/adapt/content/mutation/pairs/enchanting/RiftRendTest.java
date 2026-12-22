package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Rift, first ability: Rift Rend blinks Knockback and Punch targets high into the air to fall. */
class RiftRendTest {
  private static final double GROUND = SignatureBench.Y;
  private static final double FALL_NINE = 9D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private RiftRend learn(int level, int knockback) {
    bench.ability("enchanting", "rift", AbilitySlot.FIRST, level);
    bench.player.holding(FakeItem.tool("diamond_sword", 1561).enchant("knockback", knockback));
    return bench.handler("enchanting", "rift", AbilitySlot.FIRST, RiftRend.class);
  }

  private TestMob hostile(String type, double x, double z) {
    TestMob mob = TestMob.spawn(bench.platform, type, x, z);
    mob.trait(EntityTrait.ENEMY);
    return mob;
  }

  private void swing(TestMob target) {
    bench.kit.hit(bench.player, target, 5D, false);
  }

  /** The lifted mob lands and takes {@code damage} of fall damage where it stands. */
  private void land(TestMob mob, Loc at, double damage) {
    mob.teleport(at, art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);
    Moves.hurt(bench, mob, DamageCause.FALL, "fall", damage);
  }

  @Test
  void aKnockbackHitLiftsTheMobByLevelAndEnchantmentLevel() {
    assertThat(learn(1, 2)).isNotNull();
    TestMob first = hostile("zombie", 2D, 0D);

    swing(first);

    assertThat(first.location().y()).isEqualTo(GROUND + 4D + 2D * 2D);
    stop();
    start();
    learn(3, 2);
    TestMob second = hostile("zombie", 2D, 0D);

    swing(second);

    assertThat(second.location().y()).isEqualTo(GROUND + 8D + 2D * 2D);
  }

  @Test
  void aPunchArrowLiftsTheMobItHits() {
    learn(1, 0);
    TestMob target = hostile("zombie", 4D, 0D);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 3D, GROUND + 1D, 0D)));
    arrow.setShooter(bench.player);
    FakeItem bow = FakeItem.tool("bow", 384).enchant("punch", 2);
    bench.adapt.post(new EntityShootBowEvent(bench.player, bow, FakeItem.of("arrow"), arrow, Hand.MAIN_HAND, 1F, true));

    bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY));

    assertThat(target.location().y()).isEqualTo(GROUND + 4D + 2D * 2D);
  }

  @Test
  void aHitWithoutKnockbackLiftsNothing() {
    learn(1, 0);
    TestMob target = hostile("zombie", 2D, 0D);

    swing(target);

    assertThat(target.location().y()).isEqualTo(GROUND);
  }

  @Test
  void petsVillagersAndBossesAreNeverLifted() {
    learn(3, 2);
    TestMob pet = hostile("wolf", 2D, 0D);
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(java.util.UUID.randomUUID());
    TestMob villager = TestMob.spawn(bench.platform, "villager", 2D, 3D);
    TestMob warden = hostile("warden", 2D, 6D);

    swing(pet);
    swing(villager);
    swing(warden);

    assertThat(pet.location().y()).isEqualTo(GROUND);
    assertThat(villager.location().y()).isEqualTo(GROUND);
    assertThat(warden.location().y()).isEqualTo(GROUND);
  }

  @Test
  void anArrivalInsideAClaimLeavesTheMobWhereItIs() {
    learn(1, 2);
    TestMob target = hostile("zombie", 2D, 0D);
    Protector claim = new DenyAbove(GROUND + 2D);
    AdaptApi.protection().register(claim);
    try {
      swing(target);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(target.location().y()).isEqualTo(GROUND);
  }

  @Test
  void aRoofOverTheMobLeavesNoOpenAirToArriveIn() {
    learn(1, 2);
    TestMob target = hostile("zombie", 2D, 0D);
    bench.world.set(2, (int) GROUND + 8, 0, "stone");

    swing(target);

    assertThat(target.location().y()).isEqualTo(GROUND);
  }

  @Test
  void theSecondLevelDropsTheMobOntoTheNearestOtherHostile() {
    learn(2, 1);
    TestMob target = hostile("zombie", 2D, 0D);
    TestMob far = hostile("zombie", 7D, 0D);
    TestMob near = hostile("zombie", 5D, 0D);

    swing(target);

    assertThat(target.location().x()).isEqualTo(near.location().x());
    assertThat(target.location().y()).isEqualTo(GROUND + 6D + 2D);
    land(target, near.location(), FALL_NINE);
    assertThat(near.health()).isCloseTo(20D - FALL_NINE, within(1.0E-6D));
    assertThat(far.health()).isEqualTo(20D);
  }

  @Test
  void theFirstLevelDropsItWhereItStood() {
    learn(1, 1);
    TestMob target = hostile("zombie", 2D, 0D);
    TestMob other = hostile("zombie", 5D, 0D);

    swing(target);

    assertThat(target.location().x()).isEqualTo(2D);
    land(target, other.location(), FALL_NINE);
    assertThat(other.health()).isEqualTo(20D);
  }

  @Test
  void theThirdLevelLandingCrushesWhatStandsBesideIt() {
    learn(3, 1);
    TestMob target = hostile("zombie", 2D, 0D);
    TestMob under = hostile("zombie", 5D, 0D);
    TestMob beside = hostile("zombie", 6D, 1D);
    TestMob away = hostile("zombie", 5D, 6D);

    swing(target);
    land(target, under.location(), FALL_NINE);

    assertThat(under.health()).isCloseTo(20D - FALL_NINE, within(1.0E-6D));
    assertThat(beside.health()).isCloseTo(20D - FALL_NINE * 0.5D, within(1.0E-6D));
    assertThat(beside.velocity().y()).isLessThan(0D);
    assertThat(away.health()).isEqualTo(20D);
  }

  @Test
  void theSecondLevelLandingDoesNotCrushBystanders() {
    learn(2, 1);
    TestMob target = hostile("zombie", 2D, 0D);
    TestMob under = hostile("zombie", 5D, 0D);
    TestMob beside = hostile("zombie", 6D, 1D);

    swing(target);
    land(target, under.location(), FALL_NINE);

    assertThat(under.health()).isCloseTo(20D - FALL_NINE, within(1.0E-6D));
    assertThat(beside.health()).isEqualTo(20D);
  }

  @Test
  void theLiftedMobTakesItsFallDamageInThePlayersName() {
    learn(1, 1);
    TestMob target = hostile("zombie", 2D, 0D);

    swing(target);
    land(target, new Loc(bench.world, 2D, GROUND, 0D), FALL_NINE);

    assertThat(target.health()).isCloseTo(20D - FALL_NINE, within(1.0E-6D));
  }

  @Test
  void theSameMobIsLiftedOnlyOnceEveryThreeSeconds() {
    RiftRend ability = learn(1, 1);
    ability.getConfig().gapMillis = 40L;
    TestMob target = hostile("zombie", 2D, 0D);

    swing(target);
    assertThat(target.location().y()).isEqualTo(GROUND + 6D);
    target.teleport(new Loc(bench.world, 2D, GROUND, 0D), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);
    swing(target);

    assertThat(target.location().y()).isEqualTo(GROUND);
    long until = AdaptApi.clock().millis() + 60L;
    while (AdaptApi.clock().millis() <= until) {
      Thread.onSpinWait();
    }
    swing(target);

    assertThat(target.location().y()).isEqualTo(GROUND + 6D);
  }

  @Test
  void aPlayerIsNeverLifted() {
    learn(3, 2);
    PlayerRef other = bench.platform.player("Other", 2D, SignatureBench.Y, 0D);

    bench.adapt.post(new EntityDamageByEntityEvent(other, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 5D, false, FinalDamage.IDENTITY));

    assertThat(other.location().y()).isEqualTo(GROUND);
  }

  /** Refuses the region check above a height. */
  private record DenyAbove(double y) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.REGION || location == null || location.y() <= y;
    }
  }
}
