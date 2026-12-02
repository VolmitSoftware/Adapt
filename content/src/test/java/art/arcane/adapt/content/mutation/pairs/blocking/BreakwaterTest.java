package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.VanillaAbsorption;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Seaborne, first ability: Breakwater turns tridents and wards wet blocks. */
class BreakwaterTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "seaborne", SkillSeaborne.class);
    VanillaAbsorption.zeroCeiling(shield.bench.player);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aWetBlockedTridentFliesBack() {
    shield.ability(AbilitySlot.FIRST, 1, Breakwater.class);
    shield.bench.player.setInWater(true);
    FakeLiving thrower = shield.zombie(0.5D, 8D);
    FakeProjectile trident = shot("trident", thrower);

    assertThat(blockedShot(trident).isCancelled()).isTrue();
    shield.bench.advance(2);

    assertThat(trident.velocity().z()).isPositive();
    assertThat(trident.shooter()).isSameAs(thrower);
  }

  @Test
  void wetBlocksWardUpToTheTopLevelCap() {
    shield.ability(AbilitySlot.FIRST, 3, Breakwater.class);
    shield.bench.player.setInWater(true);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    for (int hit = 0; hit < 10; hit++) {
      shield.blocked(attacker, 3D);
    }

    assertThat(VanillaAbsorption.kept(shield.bench.player)).isCloseTo(8D, within(0.001D));
  }

  @Test
  void aDryShieldDoesNeither() {
    shield.ability(AbilitySlot.FIRST, 3, Breakwater.class);
    FakeProjectile trident = shot("trident", shield.zombie(0.5D, 8D));
    assertThat(blockedShot(trident).isCancelled()).isFalse();

    shield.blocked(shield.zombie(0.5D, 2.5D), 3D);
    assertThat(VanillaAbsorption.kept(shield.bench.player)).isZero();
  }

  private FakeProjectile shot(String type, FakeLiving shooter) {
    FakeProjectile shot = shield.bench.world.add(new FakeProjectile(Id.minecraft(type),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0, 0, -1));
    return shot;
  }

  private EntityDamageByEntityEvent blockedShot(FakeProjectile shot) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, shot, shot.shooter(), DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
  }
}
