package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Blocking, third ability: Prow Guard blocks projectiles from ahead while you swim. */
class ProwGuardTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aTridentFromAheadIsBlocked() {
    sea.ability(AbilitySlot.THIRD, 1, ProwGuard.class);

    assertThat(shot(3D).isCancelled()).isTrue();
  }

  @Test
  void aTridentFromBehindGetsThrough() {
    sea.ability(AbilitySlot.THIRD, 3, ProwGuard.class);

    assertThat(shot(-3D).isCancelled()).isFalse();
  }

  private EntityDamageByEntityEvent shot(double x) {
    sea.jet();
    sea.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    FakeLiving drowned = sea.bench.world.add(new FakeLiving(Id.minecraft("drowned"), new Loc(sea.bench.world, 0.5D + x * 3D, SignatureBench.Y, 0.5D)));
    FakeProjectile trident = sea.bench.world.add(new FakeProjectile(Id.minecraft("trident"), new Loc(sea.bench.world, 0.5D + x, SignatureBench.Y + 1D, 0.5D)));
    trident.setShooter(drowned);
    return sea.bench.adapt.post(new EntityDamageByEntityEvent(sea.bench.player, trident, drowned, DamageCause.PROJECTILE,
        Id.minecraft("trident"), 8D, false, FinalDamage.IDENTITY));
  }
}
