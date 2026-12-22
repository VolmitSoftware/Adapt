package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Seaborne, second ability: Spindrift Parry spins a parrying trident carrier through the attacker. */
class SpindriftParryTest {
  private static final int TRIDENT_SLOT = 8;
  private static final double TRIDENT_DAMAGE = 9D;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "seaborne", SkillSeaborne.class);
    for (int x = -3; x <= 4; x++) {
      for (int z = -2; z <= 24; z++) {
        shield.bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    shield.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));
    shield.bench.player.inventory().setItem(TRIDENT_SLOT, FakeItem.tool("trident", 250));
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aParryWithASwordAndAHotbarTridentSurgesThroughTheAttackerForTheTridentsDamage() {
    SpindriftParry spin = shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    FakeLiving behind = shield.zombie(0.5D, 4.5D);

    shield.parry(attacker);
    shield.bench.advance(1);
    assertThat(shield.bench.player.velocity().z()).isGreaterThan(0.3D);
    assertThat(shield.bench.player.pose()).isEqualTo(Pose.SPIN_ATTACK);
    shield.bench.advance(12);

    assertThat(attacker.damageTaken()).isCloseTo(TRIDENT_DAMAGE, within(1.0E-6D));
    assertThat(behind.damageTaken()).isCloseTo(TRIDENT_DAMAGE, within(1.0E-6D));
    assertThat(shield.bench.player.pose()).isNotEqualTo(Pose.SPIN_ATTACK);
    assertThat(shield.bench.ready(spin)).isFalse();
  }

  @Test
  void aFirstLevelSpinFallsShortOfNineAndAHalfBlocks() {
    shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);
    FakeLiving far = shield.zombie(0.5D, 9.5D);

    shield.parry(shield.zombie(0.5D, 2.5D));
    shield.bench.advance(14);

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void theTopLevelSpinsTenBlocks() {
    shield.ability(AbilitySlot.SECOND, 3, SpindriftParry.class);
    FakeLiving far = shield.zombie(0.5D, 9.5D);

    shield.parry(shield.zombie(0.5D, 2.5D));
    shield.bench.advance(14);

    assertThat(far.damageTaken()).isCloseTo(TRIDENT_DAMAGE, within(1.0E-6D));
  }

  @Test
  void impalingAddsOnADrownedAndNothingOnAZombie() {
    shield.bench.player.inventory().setItem(TRIDENT_SLOT, FakeItem.tool("trident", 250).enchant("impaling", 3));
    shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);
    FakeLiving drowned = new FakeLiving(Id.minecraft("drowned"), new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 4.5D));
    drowned.trait(EntityTrait.MONSTER);
    drowned.trait(EntityTrait.ENEMY);
    shield.bench.world.add(drowned);

    shield.parry(zombie);
    shield.bench.advance(12);

    assertThat(zombie.damageTaken()).isCloseTo(TRIDENT_DAMAGE, within(1.0E-6D));
    assertThat(drowned.damageTaken()).isCloseTo(TRIDENT_DAMAGE + 7.5D, within(1.0E-6D));
  }

  @Test
  void withoutATridentOnTheHotbarItIsAPlainParry() {
    shield.bench.player.inventory().setItem(TRIDENT_SLOT, FakeItem.empty());
    SpindriftParry spin = shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(12);

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(attacker.damageTaken()).isZero();
    assertThat(shield.bench.ready(spin)).isTrue();
  }

  @Test
  void itWorksOnDryLand() {
    shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(12);

    assertThat(attacker.damageTaken()).isPositive();
  }

  @Test
  void itWorksInRain() {
    shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);
    shield.bench.world.weather(true, false);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(12);

    assertThat(attacker.damageTaken()).isPositive();
  }

  @Test
  void itWorksInWater() {
    shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);
    shield.bench.player.setInWater(true);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(12);

    assertThat(attacker.damageTaken()).isPositive();
  }

  @Test
  void aWallStopsTheSpinBeforeCreaturesBehindIt() {
    shield.ability(AbilitySlot.SECOND, 3, SpindriftParry.class);
    shield.bench.world.set(0, SignatureBench.Y, 6, "stone");
    shield.bench.world.set(0, SignatureBench.Y + 1, 6, "stone");
    FakeLiving near = shield.zombie(0.5D, 2.5D);
    FakeLiving behindWall = shield.zombie(0.5D, 8.5D);

    shield.parry(near);
    shield.bench.advance(14);

    assertThat(near.damageTaken()).isPositive();
    assertThat(behindWall.damageTaken()).isZero();
  }

  @Test
  void aThreeBlockDropStopsTheSpin() {
    shield.ability(AbilitySlot.SECOND, 3, SpindriftParry.class);
    dropAfterFive(4);
    FakeLiving beyond = shield.zombie(0.5D, 8.5D);

    shield.parry(shield.zombie(0.5D, 2.5D));
    shield.bench.advance(14);

    assertThat(beyond.damageTaken()).isZero();
  }

  @Test
  void aTwoBlockDropDoesNot() {
    shield.ability(AbilitySlot.SECOND, 3, SpindriftParry.class);
    dropAfterFive(3);
    FakeLiving beyond = shield.zombie(0.5D, 8.5D);

    shield.parry(shield.zombie(0.5D, 2.5D));
    shield.bench.advance(14);

    assertThat(beyond.damageTaken()).isPositive();
  }

  private void dropAfterFive(int depth) {
    for (int z = 6; z <= 24; z++) {
      for (int x = -3; x <= 4; x++) {
        shield.bench.world.set(x, SignatureBench.Y - 1, z, "air");
        shield.bench.world.set(x, SignatureBench.Y - depth, z, "stone");
      }
    }
  }

  @Test
  void lavaAheadStopsTheSpinBeforeIt() {
    shield.ability(AbilitySlot.SECOND, 3, SpindriftParry.class);
    shield.bench.world.set(0, SignatureBench.Y, 6, "lava");
    FakeLiving beyond = shield.zombie(0.5D, 8.5D);

    shield.parry(shield.zombie(0.5D, 2.5D));
    shield.bench.advance(14);

    assertThat(beyond.damageTaken()).isZero();
  }

  @Test
  void channelingCallsLightningOnTheFirstCreatureInAThunderstorm() {
    shield.bench.player.inventory().setItem(TRIDENT_SLOT, FakeItem.tool("trident", 250).enchant("channeling", 1));
    shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);
    shield.bench.world.weather(true, true);
    FakeLiving first = shield.zombie(0.5D, 2.5D);
    shield.zombie(0.5D, 4.5D);

    shield.parry(first);
    shield.bench.advance(12);

    assertThat(shield.bench.world.lightningStrikes()).hasSize(1);
    assertThat(first.damageTaken()).isGreaterThan(TRIDENT_DAMAGE);
  }

  @Test
  void channelingDoesNothingOutsideAThunderstorm() {
    shield.bench.player.inventory().setItem(TRIDENT_SLOT, FakeItem.tool("trident", 250).enchant("channeling", 1));
    shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);
    FakeLiving calm = shield.zombie(0.5D, 2.5D);

    shield.parry(calm);
    shield.bench.advance(12);

    assertThat(shield.bench.world.lightningStrikes()).isEmpty();
  }

  @Test
  void theTridentNeverLeavesTheHotbar() {
    shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);

    shield.parry(shield.zombie(0.5D, 2.5D));
    shield.bench.advance(12);

    assertThat(shield.bench.player.inventory().item(TRIDENT_SLOT).type()).isEqualTo(Id.minecraft("trident"));
    assertThat(shield.bench.count(Id.minecraft("trident"))).isEqualTo(1);
  }

  @Test
  void anEndpointInsideAClaimRefusesTheSpinAndSpendsNoCooldown() {
    SpindriftParry spin = shield.ability(AbilitySlot.SECOND, 1, SpindriftParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    Protector claim = new Claim(3D);
    AdaptApi.protection().register(claim);
    try {
      shield.parry(attacker);
      shield.bench.advance(12);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(attacker.damageTaken()).isZero();
    assertThat(shield.bench.ready(spin)).isTrue();
  }

  /** Land past {@code edge} along z that the player may not enter. */
  private static final class Claim implements Protector {
    private final double edge;

    private Claim(double edge) {
      this.edge = edge;
    }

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
      return check != ProtectionCheck.INTERACT || location == null || Math.abs(location.z()) < edge;
    }
  }
}
