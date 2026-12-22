package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Agility, third ability: Linebreaker turns a block and a jump into a charge through the line ahead. */
class LinebreakerTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "agility", SkillAgility.class);
    for (int x = -3; x <= 4; x++) {
      for (int z = -2; z <= 14; z++) {
        shield.bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aJumpRightAfterABlockChargesThroughTheCreatureAhead() {
    Linebreaker line = shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    FakeLiving zombie = shield.zombie(0.5D, 3.5D);
    double before = zombie.health();

    shield.blocked(shield.zombie(2.5D, 6.5D), 3D);
    shield.bench.advance(4);
    jump();
    shield.bench.advance(1);

    assertThat(shield.bench.player.velocity().z()).isGreaterThan(0.2D);
    shield.bench.advance(12);
    assertThat(before - zombie.health()).isCloseTo(4D, within(1.0E-6D));
    assertThat(shield.bench.ready(line)).isFalse();
  }

  @Test
  void theTopLevelChargesHarder() {
    shield.ability(AbilitySlot.THIRD, 3, Linebreaker.class);
    FakeLiving zombie = shield.zombie(0.5D, 3.5D);
    double before = zombie.health();

    shield.blocked(shield.zombie(2.5D, 6.5D), 3D);
    jump();
    shield.bench.advance(14);

    assertThat(before - zombie.health()).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void aStruckCreatureIsSlowedForOneAndAHalfSeconds() {
    shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    FakeLiving zombie = shield.zombie(0.5D, 3.5D);

    shield.blocked(shield.zombie(2.5D, 6.5D), 3D);
    jump();
    shield.bench.advance(14);

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void aStruckPlayerIsSlowedOnlyBrieflyAndOnlyLightly() {
    shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 3.5D);

    shield.blocked(shield.zombie(2.5D, 6.5D), 3D);
    jump();
    shield.bench.advance(14);

    assertThat(rival.hasEffect(SLOWNESS)).isTrue();
    assertThat(rival.effect(SLOWNESS).amplifier()).isZero();
    assertThat(rival.effect(SLOWNESS).durationTicks()).isLessThanOrEqualTo(20);
  }

  @Test
  void eachCreatureStruckCostsTheShieldTwoDurability() {
    shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    shield.zombie(0.5D, 2.5D);
    shield.zombie(0.5D, 4.0D);

    shield.blocked(shield.zombie(2.5D, 6.5D), 3D);
    int worn = shield.bench.player.inventory().offHand().damage();
    jump();
    shield.bench.advance(14);

    assertThat(shield.bench.player.inventory().offHand().damage() - worn).isEqualTo(4);
  }

  @Test
  void aChargeStrikesAtMostSixCreatures() {
    shield.ability(AbilitySlot.THIRD, 3, Linebreaker.class);
    List<FakeLiving> crowd = new ArrayList<>();
    for (int i = 0; i < 9; i++) {
      crowd.add(shield.zombie(0.5D, 2.0D + i * 0.5D));
    }

    shield.blocked(shield.zombie(3.5D, 12.5D), 3D);
    jump();
    shield.bench.advance(14);

    assertThat(crowd.stream().filter((FakeLiving z) -> z.health() < 20D).count()).isEqualTo(6L);
  }

  @Test
  void aJumpWithNoRecentBlockDoesNothing() {
    Linebreaker line = shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    FakeLiving zombie = shield.zombie(0.5D, 3.5D);
    shield.shield();
    shield.bench.player.setBlocking(true);

    jump();
    shield.bench.advance(14);

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(zombie.health()).isEqualTo(20D);
    assertThat(shield.bench.ready(line)).isTrue();
  }

  @Test
  void aJumpTooLongAfterTheBlockDoesNothing() {
    Linebreaker line = shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    shield.zombie(0.5D, 3.5D);

    shield.blocked(shield.zombie(2.5D, 6.5D), 3D);
    shield.bench.advance(16);
    jump();

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(shield.bench.ready(line)).isTrue();
  }

  @Test
  void aJumpWithNoCreatureInTheLineDoesNothing() {
    Linebreaker line = shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    shield.zombie(6.5D, 3.5D);

    shield.blocked(shield.zombie(2.5D, 6.5D), 3D);
    jump();

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(shield.bench.ready(line)).isTrue();
  }

  @Test
  void aJumpInsideOvervaultsParryWindowVaultsInsteadOfCharging() {
    Linebreaker line = shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    shield.bench.kit.learn("blocking", "agility", AbilitySlot.FIRST, 1);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    FakeLiving behind = shield.zombie(0.5D, 4.0D);

    shield.parry(attacker);
    jump();
    shield.bench.advance(14);

    assertThat(shield.bench.ready(line)).isTrue();
    assertThat(behind.health()).isEqualTo(20D);
  }

  @Test
  void theChargeStopsAtAWallAndNeverReachesBeyondIt() {
    shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    FakeLiving near = shield.zombie(0.5D, 2.0D);
    FakeLiving beyond = shield.zombie(0.5D, 5.2D);
    shield.bench.world.set(0, SignatureBench.Y, 4, "stone");
    shield.bench.world.set(0, SignatureBench.Y + 1, 4, "stone");

    shield.blocked(shield.zombie(3.5D, 8.5D), 3D);
    jump();
    shield.bench.advance(14);

    assertThat(near.health()).isLessThan(20D);
    assertThat(beyond.health()).isEqualTo(20D);
  }

  @Test
  void aWallRightAheadRefusesTheChargeAndSpendsNoCooldown() {
    Linebreaker line = shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    shield.zombie(0.5D, 3.5D);
    shield.bench.world.set(0, SignatureBench.Y, 1, "stone");

    shield.blocked(shield.zombie(3.5D, 8.5D), 3D);
    jump();

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(shield.bench.ready(line)).isTrue();
  }

  @Test
  void theChargeStopsAtALedge() {
    shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    FakeLiving near = shield.zombie(0.5D, 2.0D);
    FakeLiving beyond = shield.zombie(0.5D, 4.6D);
    for (int x = -3; x <= 4; x++) {
      for (int z = 4; z <= 14; z++) {
        shield.bench.world.set(x, SignatureBench.Y - 1, z, "air");
      }
    }

    shield.blocked(shield.zombie(3.5D, 8.5D), 3D);
    jump();
    shield.bench.advance(14);

    assertThat(near.health()).isLessThan(20D);
    assertThat(beyond.health()).isEqualTo(20D);
  }

  @Test
  void theChargeStopsBeforeWater() {
    stopsBefore("water");
  }

  @Test
  void theChargeStopsBeforeLava() {
    stopsBefore("lava");
  }

  private void stopsBefore(String fluid) {
    shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    FakeLiving near = shield.zombie(0.5D, 2.0D);
    FakeLiving beyond = shield.zombie(0.5D, 5.2D);
    shield.bench.world.set(0, SignatureBench.Y, 4, fluid);

    shield.blocked(shield.zombie(3.5D, 8.5D), 3D);
    jump();
    shield.bench.advance(14);

    assertThat(near.health()).isLessThan(20D);
    assertThat(beyond.health()).isEqualTo(20D);
  }

  @Test
  void shotsFromTheFrontAreBlockedWhileChargingButNotAfter() {
    shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    shield.zombie(0.5D, 2.0D);
    FakeLiving skeleton = shield.zombie(0.5D, 9.5D);

    shield.blocked(shield.zombie(3.5D, 8.5D), 3D);
    jump();
    shield.bench.advance(2);

    assertThat(shot(skeleton).isCancelled()).isTrue();
    shield.bench.advance(14);
    assertThat(shot(skeleton).isCancelled()).isFalse();
  }

  @Test
  void aBlockOpensTheWindowTemperedAegisYieldsTo() {
    shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    assertThat(Linebreaker.claims(shield.bench.player)).isFalse();

    shield.blocked(shield.zombie(2.5D, 6.5D), 3D);
    assertThat(Linebreaker.claims(shield.bench.player)).isTrue();

    shield.bench.advance(16);
    assertThat(Linebreaker.claims(shield.bench.player)).isFalse();
  }

  @Test
  void anEndpointInsideAClaimRefusesTheChargeAndSpendsNoCooldown() {
    Linebreaker line = shield.ability(AbilitySlot.THIRD, 1, Linebreaker.class);
    FakeLiving zombie = shield.zombie(0.5D, 3.5D);
    Protector claim = new Claim(2D);
    AdaptApi.protection().register(claim);
    try {
      shield.blocked(shield.zombie(3.5D, 8.5D), 3D);
      jump();
      shield.bench.advance(14);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(zombie.health()).isEqualTo(20D);
    assertThat(shield.bench.ready(line)).isTrue();
  }

  private void jump() {
    shield.bench.adapt.post(new PlayerJumpEvent(shield.bench.player, shield.bench.player.location()));
  }

  private EntityDamageByEntityEvent shot(FakeLiving shooter) {
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, shooter, shooter,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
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
