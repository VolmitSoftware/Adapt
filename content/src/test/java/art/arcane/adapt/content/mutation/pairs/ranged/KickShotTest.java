package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Agility, second ability: Kick Shot kicks you off a wall you cling to. */
class KickShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAgility.class));
    archery = new Archery(bench);
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("stone"));
    bench.player.setOnGround(false);
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShotWhileClingingKicksYouAwayFromTheAim() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 1);

    shoot();

    assertThat(bench.player.velocity().z()).isCloseTo(-0.9D, within(1.0E-9D));
  }

  @Test
  void theFirstLevelKicksOncePerAirtimeAndLandingRefills() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 1);
    shoot();
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(1);

    shoot();
    assertThat(bench.player.velocity().lengthSquared()).isZero();

    bench.player.setOnGround(true);
    bench.adapt.post(new PlayerMoveEvent(bench.player, bench.player.location(), bench.player.location()));
    bench.player.setOnGround(false);
    bench.advance(1);
    shoot();
    assertThat(bench.player.velocity().z()).isLessThan(0D);
  }

  @Test
  void awayFromAWallNothingHappens() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 3);
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("air"));

    shoot();

    assertThat(bench.player.velocity().lengthSquared()).isZero();
  }

  private void shoot() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(ArrowShots.ARROW, bench.player.eyeLocation()));
    arrow.setShooter(bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 3D));
    bench.adapt.post(new EntityShootBowEvent(bench.player, bench.player.inventory().mainHand(), new FakeItem(ArrowShots.ARROW, 1),
        arrow, Hand.MAIN_HAND, 1F, true));
  }
}
