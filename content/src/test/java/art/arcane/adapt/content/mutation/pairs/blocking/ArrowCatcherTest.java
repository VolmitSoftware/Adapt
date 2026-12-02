package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Crafting, second ability: Arrow Catcher keeps blocked arrows. */
class ArrowCatcherTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "crafting", SkillCrafting.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void theTopLevelKeepsEveryBlockedArrow() {
    shield.ability(AbilitySlot.SECOND, 3, ArrowCatcher.class);
    FakeProjectile arrow = shot("arrow", shield.zombie(0.5D, 8D));

    blockedShot(arrow);

    assertThat(shield.bench.count(Id.minecraft("arrow"))).isEqualTo(1);
    assertThat(arrow.isValid()).isFalse();
  }

  @Test
  void theFirstLevelKeepsSome() {
    shield.ability(AbilitySlot.SECOND, 1, ArrowCatcher.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    for (int volley = 0; volley < 30; volley++) {
      blockedShot(shot("arrow", archer));
    }

    assertThat(shield.bench.count(Id.minecraft("arrow"))).isBetween(2, 25);
  }

  @Test
  void otherShotsAreNotKept() {
    shield.ability(AbilitySlot.SECOND, 3, ArrowCatcher.class);

    blockedShot(shot("snowball", shield.zombie(0.5D, 8D)));

    assertThat(shield.bench.count(Id.minecraft("snowball"))).isZero();
    assertThat(shield.bench.count(Id.minecraft("arrow"))).isZero();
  }

  @Test
  void aPlayersArrowThatCannotBePickedUpIsNotKept() {
    shield.ability(AbilitySlot.SECOND, 3, ArrowCatcher.class);
    FakePlayer archer = shield.bench.platform.player("Archer", 0.5D, SignatureBench.Y, 8D);
    FakeProjectile infinity = shot("arrow", archer);
    infinity.setPickupRule(ArrowPickup.DISALLOWED);
    FakeProjectile creative = shot("arrow", archer);
    creative.setPickupRule(ArrowPickup.CREATIVE_ONLY);
    FakeProjectile fair = shot("arrow", archer);

    blockedShot(infinity);
    blockedShot(creative);
    assertThat(shield.bench.count(Id.minecraft("arrow"))).isZero();

    blockedShot(fair);
    assertThat(shield.bench.count(Id.minecraft("arrow"))).isEqualTo(1);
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
