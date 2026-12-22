package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Agility, first ability: Overvault turns a parry and a jump into a vault and a crit. */
class OvervaultTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "agility", SkillAgility.class);
    for (int x = -2; x <= 3; x++) {
      for (int z = -2; z <= 8; z++) {
        shield.bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aJumpRightAfterAParryVaultsOverTheAttacker() {
    Overvault vault = shield.ability(AbilitySlot.FIRST, 1, Overvault.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(10);
    jump();

    assertThat(shield.bench.player.velocity().z()).isGreaterThan(0.2D);
    assertThat(shield.bench.player.velocity().y()).isGreaterThan(0.42D);
    assertThat(shield.bench.ready(vault)).isFalse();
  }

  @Test
  void aJumpTooLongAfterTheParryDoesNothing() {
    Overvault vault = shield.ability(AbilitySlot.FIRST, 1, Overvault.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(16);
    jump();

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(shield.bench.ready(vault)).isTrue();
  }

  @Test
  void aJumpWithoutAParryDoesNothing() {
    Overvault vault = shield.ability(AbilitySlot.FIRST, 1, Overvault.class);
    shield.blocked(shield.zombie(0.5D, 2.5D), 3D);

    jump();

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(shield.bench.ready(vault)).isTrue();
  }

  @Test
  void aLandingInsideAClaimRefusesTheVaultAndSpendsNoCooldown() {
    Overvault vault = shield.ability(AbilitySlot.FIRST, 1, Overvault.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    Protector claim = new Claim(3D);
    AdaptApi.protection().register(claim);
    try {
      shield.parry(attacker);
      jump();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(shield.bench.ready(vault)).isTrue();
  }

  @Test
  void theNextHitOnTheVaultedAttackerCritsOnce() {
    shield.ability(AbilitySlot.FIRST, 1, Overvault.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.parry(attacker);
    jump();

    assertThat(strike(attacker).damage()).isCloseTo(14D, within(1.0E-6D));
    assertThat(strike(attacker).damage()).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void theTopLevelCritsHarder() {
    shield.ability(AbilitySlot.FIRST, 3, Overvault.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.parry(attacker);
    jump();

    assertThat(strike(attacker).damage()).isCloseTo(18D, within(1.0E-6D));
  }

  @Test
  void theCritRunsOutAfterItsWindowAndNeverReachesAnotherTarget() {
    shield.ability(AbilitySlot.FIRST, 1, Overvault.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    FakeLiving other = shield.zombie(2.5D, 0.5D);
    shield.parry(attacker);
    jump();

    assertThat(strike(other).damage()).isCloseTo(10D, within(1.0E-6D));
    shield.bench.advance(51);
    assertThat(strike(attacker).damage()).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void bossesAndCreaturesTallerThanThreeBlocksAreNotVaulted() {
    Overvault vault = shield.ability(AbilitySlot.FIRST, 1, Overvault.class);
    FakeLiving tall = shield.bench.world.add(new FakeLiving(Id.minecraft("ravager"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 2.5D)) {
      @Override
      public double height() {
        return 3.5D;
      }
    });
    shield.parry(tall);
    jump();
    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();

    FakeLiving boss = shield.zombie(0.5D, 2.5D);
    boss.trait(EntityTrait.BOSS);
    shield.bench.advance(20);
    shield.parry(boss);
    jump();

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(shield.bench.ready(vault)).isTrue();
  }

  @Test
  void aVaultedMobLosesItsTarget() {
    shield.ability(AbilitySlot.FIRST, 1, Overvault.class);
    FakeMob mob = shield.bench.world.add(new FakeMob(Id.minecraft("vindicator"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 2.5D)));
    mob.trait(EntityTrait.MONSTER);
    mob.setTarget(shield.bench.player);
    shield.parry(mob);
    jump();
    shield.bench.advance(1);

    assertThat(mob.target()).isNull();
  }

  @Test
  void aPlayerIsVaultedOverWithoutLosingAnything() {
    shield.ability(AbilitySlot.FIRST, 1, Overvault.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    shield.parry(rival);
    jump();
    shield.bench.advance(25);

    assertThat(shield.bench.player.velocity().z()).isGreaterThan(0.2D);
    assertThat(rival.isValid()).isTrue();
  }

  private void jump() {
    shield.bench.adapt.post(new PlayerJumpEvent(shield.bench.player, shield.bench.player.location()));
  }

  private EntityDamageByEntityEvent strike(FakeLiving target) {
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(target, shield.bench.player, shield.bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 10D, false, FinalDamage.IDENTITY));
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
