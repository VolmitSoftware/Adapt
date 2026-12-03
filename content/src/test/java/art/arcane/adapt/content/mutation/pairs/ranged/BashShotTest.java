package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRanged;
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

/** Ranged leading Blocking, second ability: Bash Shot follows a Bulwark Bash with a full draw that lifts the mob. */
class BashShotTest {
  private static final Id LEVITATION = Id.minecraft("levitation");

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
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowSoonAfterABashFliesFullyDrawnAndLiftsTheBashedMob() {
    bench.ability("ranged", "blocking", AbilitySlot.SECOND, 1);
    bash();

    FakeProjectile arrow = archery.loose(0.3F, new Vec3(0D, 0D, 1D));

    assertThat(arrow.velocity().length()).isCloseTo(3D, within(1.0E-9D));
    assertThat(arrow.isCritical()).isTrue();
    archery.hit(arrow, zombie, 4D);
    assertThat(zombie.hasEffect(LEVITATION)).isTrue();
  }

  @Test
  void theWindowClosesAfterItsTime() {
    bench.ability("ranged", "blocking", AbilitySlot.SECOND, 1);
    bash();
    bench.advance(25);

    FakeProjectile arrow = archery.loose(0.3F, new Vec3(0D, 0D, 1D));

    assertThat(arrow.velocity().length()).isCloseTo(0.9D, within(1.0E-6D));
  }

  @Test
  void anOrdinaryPunchOpensNoWindow() {
    bench.ability("ranged", "blocking", AbilitySlot.SECOND, 3);
    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(archery.loose(0.3F, new Vec3(0D, 0D, 1D)).isCritical()).isFalse();
  }

  private void bash() {
    archery.learn("blocking", BlockingBulwarkBash.ID, BlockingBulwarkBash.class, 1);
    bench.player.setSprinting(true);
    bench.player.setOnGround(false);
    bench.player.setFallDistance(1.5F);
    bench.kit.hit(bench.player, zombie, 4D, true);
    bench.player.setOnGround(true);
    bench.player.setSprinting(false);
    assertThat(bench.player.hasCooldown(ArrowShots.SHIELD)).isFalse();
  }
}
