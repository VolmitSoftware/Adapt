package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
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

/** Blocking leading Rift, first ability: Rift Parry blinks you to a shooter's side. */
class RiftParryTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "rift", SkillRift.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aParriedShotBlinksYouBesideTheShooter() {
    shield.ability(AbilitySlot.FIRST, 1, RiftParry.class);
    FakeLiving archer = shield.zombie(0.5D, 10.5D);
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();

    shotBy(archer);

    assertThat(shield.bench.player.location().distance(archer.location())).isCloseTo(1.5D, within(0.01D));
  }

  @Test
  void theTopLevelReachesFartherShooters() {
    shield.ability(AbilitySlot.FIRST, 3, RiftParry.class);
    FakeLiving archer = shield.zombie(0.5D, 20.5D);
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();

    shotBy(archer);

    assertThat(shield.bench.player.location().distance(archer.location())).isCloseTo(1.5D, within(0.01D));
  }

  @Test
  void aLateBlockOrAFarShooterLeavesYouInPlace() {
    shield.ability(AbilitySlot.FIRST, 1, RiftParry.class);
    FakeLiving archer = shield.zombie(0.5D, 20.5D);
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();
    shotBy(archer);
    FakeLiving near = shield.zombie(0.5D, 8.5D);
    shotBy(near);

    assertThat(shield.bench.player.location().z()).isCloseTo(0.5D, within(0.01D));
  }

  @Test
  void aShooterInsideAClaimYouCannotEnterLeavesYouInPlaceWithTheCooldownUnspent() {
    RiftParry parry = shield.ability(AbilitySlot.FIRST, 1, RiftParry.class);
    FakeLiving archer = shield.zombie(0.5D, 10.5D);
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();
    Protector claim = new ClaimAroundTheShooter();
    AdaptApi.protection().register(claim);
    try {
      shotBy(archer);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(shield.bench.player.location().z()).isCloseTo(0.5D, within(0.01D));
    assertThat(shield.bench.ready(parry)).isTrue();
  }

  /** Refuses every check beyond five blocks north of the player, where the shooter stands. */
  private static final class ClaimAroundTheShooter implements Protector {
    @Override
    public String name() {
      return "claim";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return location == null || location.z() < 5D;
    }
  }

  private EntityDamageByEntityEvent shotBy(FakeLiving shooter) {
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0, 0, -1));
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
  }
}
