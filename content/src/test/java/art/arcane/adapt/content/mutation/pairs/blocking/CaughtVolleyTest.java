package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Ranged, first ability: Caught Volley keeps blocked arrows and crits the next shot. */
class CaughtVolleyTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "ranged", SkillRanged.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockedArrowIsKeptAndTheNextShotIsACrit() {
    shield.ability(AbilitySlot.FIRST, 3, CaughtVolley.class);
    blockedShot(shot("arrow", shield.zombie(0.5D, 8D)));
    assertThat(shield.bench.count(Id.minecraft("arrow"))).isEqualTo(1);

    FakeProjectile mine = fired();

    assertThat(mine.isCritical()).isTrue();
  }

  @Test
  void theCritIsSpentOnTheFirstShot() {
    shield.ability(AbilitySlot.FIRST, 1, CaughtVolley.class);
    blockedShot(shot("arrow", shield.zombie(0.5D, 8D)));
    assertThat(fired().isCritical()).isTrue();

    assertThat(fired().isCritical()).isFalse();
  }

  @Test
  void aShotWithoutABlockBeforeItIsPlain() {
    shield.ability(AbilitySlot.FIRST, 3, CaughtVolley.class);

    assertThat(fired().isCritical()).isFalse();
  }

  private FakeProjectile fired() {
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1.5D, 1D)));
    arrow.setShooter(shield.bench.player);
    shield.bench.adapt.post(new EntityShootBowEvent(shield.bench.player, FakeItem.tool("bow", 384), FakeItem.of("arrow"), arrow,
        Hand.MAIN_HAND, 1F, true));
    return arrow;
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
