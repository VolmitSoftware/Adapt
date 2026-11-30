package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Blocking, third ability: Grudge Seeker steers the next arrow at whatever struck the shield. */
class GrudgeSeekerTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillBlocking.class));
    archery = new Archery(bench);
    bench.player.inventory().setOffHand(new FakeItem(ArrowShots.SHIELD, 1));
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 10.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theNextArrowTurnsTowardTheLastShieldAttacker() {
    bench.ability("ranged", "blocking", AbilitySlot.THIRD, 1);
    GrudgeSeeker seeker = bench.handler("ranged", "blocking", AbilitySlot.THIRD, GrudgeSeeker.class);
    strikeShield();

    FakeProjectile arrow = archery.loose(1F, new Vec3(1D, 0D, 0D));
    seeker.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().z()).isGreaterThan(0.1D);
    assertThat(arrow.velocity().length()).isCloseTo(3D, within(1.0E-6D));
  }

  @Test
  void theGrudgeFadesAfterItsTime() {
    bench.ability("ranged", "blocking", AbilitySlot.THIRD, 1);
    GrudgeSeeker seeker = bench.handler("ranged", "blocking", AbilitySlot.THIRD, GrudgeSeeker.class);
    strikeShield();
    bench.advance(120);

    FakeProjectile arrow = archery.loose(1F, new Vec3(1D, 0D, 0D));
    seeker.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().z()).isZero();
  }

  @Test
  void aHitWhileNotBlockingIsNoGrudge() {
    bench.ability("ranged", "blocking", AbilitySlot.THIRD, 3);
    GrudgeSeeker seeker = bench.handler("ranged", "blocking", AbilitySlot.THIRD, GrudgeSeeker.class);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));

    FakeProjectile arrow = archery.loose(1F, new Vec3(1D, 0D, 0D));
    seeker.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().z()).isZero();
  }

  private void strikeShield() {
    bench.player.setBlocking(true);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));
    bench.player.setBlocking(false);
  }
}
