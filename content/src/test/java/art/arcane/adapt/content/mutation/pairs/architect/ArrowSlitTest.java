package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Ranged, second ability: Arrow Slit strengthens shots through your wall gap. */
class ArrowSlitTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "ranged", SkillRanged.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aShotThroughAGapInYourWallHitsHarder() {
    rig.learn(AbilitySlot.SECOND, 1, ArrowSlit.class);
    rig.place(-1, SignatureBench.Y + 1, 1, "stone");
    rig.place(1, SignatureBench.Y + 1, 1, "stone");
    FakeProjectile arrow = shoot();
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 8.5D);

    EntityDamageByEntityEvent hit = rig.bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, rig.bench.player,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 10D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isEqualTo(11.5D);
  }

  @Test
  void anOpenFieldShotIsUnchanged() {
    rig.learn(AbilitySlot.SECOND, 3, ArrowSlit.class);
    FakeProjectile arrow = shoot();
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 8.5D);

    EntityDamageByEntityEvent hit = rig.bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, rig.bench.player,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 10D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isEqualTo(10D);
  }

  private FakeProjectile shoot() {
    FakeProjectile arrow = rig.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), rig.bench.player.eyeLocation()));
    arrow.setVelocity(new Vec3(0D, 0D, 2D));
    rig.bench.adapt.post(new EntityShootBowEvent(rig.bench.player, FakeItem.of("bow"), FakeItem.of("arrow"), arrow, null, 1F, true));
    return arrow;
  }
}
