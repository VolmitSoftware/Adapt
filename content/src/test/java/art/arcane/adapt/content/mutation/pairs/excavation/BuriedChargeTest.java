package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BuriedChargeTest {
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private SignatureBench bench;
  private BuriedCharge charge;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillCrafting.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private BuriedCharge learn(int level) {
    Ground.setUp(bench, "crafting", AbilitySlot.THIRD, level, Map.of());
    charge = level > 0 ? bench.handler("excavation", "crafting", AbilitySlot.THIRD, BuriedCharge.class) : null;
    if (charge != null) {
      Ground.configure(charge, "cooldownMillisByLevel", new long[]{0L, 0L, 0L});
    }
    return charge;
  }

  private void spoil(int amount) {
    SpoilStore.deposit(bench.player, DIRT, amount, 100_000);
  }

  private void arm(int x, int z) {
    bench.world.set(x, 60, z, "dirt");
    Ground.sneakUse(bench, bench.world.blockAt(x, 60, z));
  }

  private int stored() {
    return SpoilStore.total(bench.player);
  }

  private FakeLiving zombieOn(double x, double z) {
    return MutationKit.zombie(bench.world, x + 0.5D, 61D, z + 0.5D);
  }

  @Test
  void armingSpendsSixteenSpoilAndCancelsTheClick() {
    learn(1);
    spoil(40);

    arm(0, 3);

    assertThat(stored()).isEqualTo(24);
    assertThat(charge.armed(bench.player)).isEqualTo(1);
  }

  @Test
  void tooLittleSpoilDoesNotArm() {
    learn(1);
    spoil(15);

    arm(0, 3);

    assertThat(stored()).isEqualTo(15);
    assertThat(charge.armed(bench.player)).isZero();
  }

  @Test
  void hardGroundDoesNotArm() {
    learn(1);
    spoil(40);
    bench.world.set(0, 60, 3, "stone");

    Ground.sneakUse(bench, bench.world.blockAt(0, 60, 3));

    assertThat(charge.armed(bench.player)).isZero();
    assertThat(stored()).isEqualTo(40);
  }

  @Test
  void withoutTheAbilityNothingArms() {
    learn(0);
    spoil(40);

    arm(0, 3);

    assertThat(stored()).isEqualTo(40);
  }

  @Test
  void aHeldCellDoesNotArm() {
    learn(1);
    spoil(40);
    bench.world.set(0, 60, 3, "dirt");
    TemporaryBlocks.hold(bench.world.blockAt(0, 60, 3));

    Ground.sneakUse(bench, bench.world.blockAt(0, 60, 3));
    TemporaryBlocks.release(bench.world.blockAt(0, 60, 3));

    assertThat(charge.armed(bench.player)).isZero();
    assertThat(stored()).isEqualTo(40);
  }

  @Test
  void armedChargesAreCappedPerLevel() {
    learn(1);
    spoil(200);

    for (int i = 0; i < 4; i++) {
      arm(i * 6, 3);
      bench.advance(100);
    }

    assertThat(charge.armed(bench.player)).isEqualTo(2);
    assertThat(stored()).isEqualTo(200 - 32);
  }

  @Test
  void levelThreeHoldsFourCharges() {
    learn(3);
    spoil(200);

    for (int i = 0; i < 6; i++) {
      arm(i * 6, 3);
      bench.advance(100);
    }

    assertThat(charge.armed(bench.player)).isEqualTo(4);
  }

  @Test
  void aHostileOnTheCellBurstsItForShovelScaledDamageAndSlows() {
    learn(1);
    spoil(40);
    arm(0, 3);
    FakeLiving zombie = zombieOn(0, 3);

    bench.advance(30);

    assertThat(charge.armed(bench.player)).isZero();
    assertThat(zombie.damageTaken()).isCloseTo(8D, within(0.01D));
    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(60);
    assertThat(zombie.velocity().y()).isGreaterThan(0.5D);
  }

  @Test
  void damageGrowsWithLevel() {
    learn(3);
    spoil(40);
    arm(0, 3);
    FakeLiving zombie = zombieOn(0, 3);

    bench.advance(30);

    assertThat(zombie.damageTaken()).isCloseTo(14D, within(0.01D));
  }

  @Test
  void aWalkingPlayerDoesNotSpringIt() {
    learn(1);
    spoil(40);
    arm(0, 3);
    bench.player.teleport(new Loc(bench.world, 0.5D, 61D, 3.5D), TeleportCause.PLUGIN);

    bench.advance(30);

    assertThat(charge.armed(bench.player)).isEqualTo(1);
  }

  @Test
  void aVillagerOnTheCellDoesNotSpringIt() {
    learn(1);
    spoil(40);
    arm(0, 3);
    FakeLiving villager = new FakeLiving(Id.minecraft("villager"), new Loc(bench.world, 0.5D, 61D, 3.5D));
    bench.world.add(villager);

    bench.advance(30);

    assertThat(charge.armed(bench.player)).isEqualTo(1);
    assertThat(villager.damageTaken()).isZero();
  }

  @Test
  void aBurstSetsOffANearbyCharge() {
    learn(3);
    spoil(100);
    arm(0, 3);
    bench.advance(100);
    arm(2, 3);
    zombieOn(0, 3);
    FakeLiving second = zombieOn(2, 3);
    second.teleport(new Loc(bench.world, 40.5D, 61D, 40.5D), TeleportCause.PLUGIN);
    FakeLiving bystander = zombieOn(2, 4);

    bench.advance(60);

    assertThat(charge.armed(bench.player)).isZero();
    assertThat(bystander.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void quittingDisarmsAndRefundsHalf() {
    learn(1);
    spoil(40);
    arm(0, 3);
    assertThat(stored()).isEqualTo(24);

    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(charge.armed(bench.player)).isZero();
    assertThat(stored()).isEqualTo(32);
  }

  @Test
  void walkingFarAwayDisarmsAndRefundsHalf() {
    learn(1);
    spoil(40);
    arm(0, 3);

    bench.player.teleport(new Loc(bench.world, 200.5D, 61D, 3.5D), TeleportCause.PLUGIN);
    bench.advance(20);

    assertThat(charge.armed(bench.player)).isZero();
    assertThat(stored()).isEqualTo(32);
  }

  @Test
  void aGolemAndAWolfOnTheCellDoNotSpringIt() {
    learn(1);
    spoil(40);
    arm(0, 3);
    FakeLiving golem = new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, 0.5D, 61D, 3.5D));
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 0.5D, 61D, 3.5D));
    bench.world.add(golem);
    bench.world.add(wolf);

    bench.advance(30);

    assertThat(charge.armed(bench.player)).isEqualTo(1);
    assertThat(golem.damageTaken()).isZero();
    assertThat(wolf.damageTaken()).isZero();
  }

  @Test
  void aCellInsideAClaimThePlayerCannotBuildInIsRefused() {
    learn(1);
    spoil(40);
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    try {
      arm(0, 3);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(charge.armed(bench.player)).isZero();
    assertThat(stored()).isEqualTo(40);
  }

  /** Refuses every block break in the world, as a claim the player cannot build in does. */
  private record Claim() implements Protector {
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
      return check != ProtectionCheck.BLOCK_BREAK;
    }
  }
}
