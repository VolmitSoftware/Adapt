package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Brewing, third ability: Rebound Splash banks thrown potions off walls. */
class ReboundSplashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPotionReboundsOffTheFirstWallThenBreaks() {
    bench.ability("rift", "brewing", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "brewing", AbilitySlot.THIRD, ReboundSplash.class)).isNotNull();
    FakeProjectile potion = potion();

    ProjectileHitEvent first = hit(potion, BlockFace.WEST);

    assertThat(first.isCancelled()).isTrue();
    assertThat(potion.isValid()).isFalse();
    FakeProjectile bounced = flying();
    assertThat(bounced.type()).isEqualTo(Id.minecraft("splash_potion"));
    assertThat(bounced.shooter()).isSameAs(bench.player);
    assertThat(bounced.location().x()).isLessThan(potion.location().x());
    assertThat(bounced.velocity().x()).isLessThan(0D);
    assertThat(bounced.velocity().length()).isCloseTo(0.8D, within(1.0E-9D));
    assertThat(hit(bounced, BlockFace.WEST).isCancelled()).isFalse();
  }

  @Test
  void theTopLevelReboundsTwice() {
    bench.ability("rift", "brewing", AbilitySlot.THIRD, 3);
    FakeProjectile potion = potion();

    assertThat(hit(potion, BlockFace.WEST).isCancelled()).isTrue();
    assertThat(hit(flying(), BlockFace.EAST).isCancelled()).isTrue();
    assertThat(hit(flying(), BlockFace.WEST).isCancelled()).isFalse();
  }

  @Test
  void aPotionLandingOnTheFloorBreaksThere() {
    bench.ability("rift", "brewing", AbilitySlot.THIRD, 3);

    assertThat(hit(potion(), BlockFace.UP).isCancelled()).isFalse();
  }

  @Test
  void aThrownPearlIsNoPotion() {
    bench.ability("rift", "brewing", AbilitySlot.THIRD, 3);
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, 1.7D, 62D, 0.5D));
    pearl.setShooter(bench.player);

    assertThat(hit(bench.world.add(pearl), BlockFace.WEST).isCancelled()).isFalse();
  }

  private FakeProjectile potion() {
    FakeProjectile potion = new FakeProjectile(Id.minecraft("splash_potion"), new Loc(bench.world, 1.7D, 62D, 0.5D));
    potion.setShooter(bench.player);
    potion.setVelocity(new Vec3(0.8D, 0D, 0D));
    return bench.world.add(potion);
  }

  private ProjectileHitEvent hit(FakeProjectile projectile, BlockFace face) {
    bench.world.set(2, 62, 0, "stone");
    return bench.adapt.post(new ProjectileHitEvent(projectile, null, bench.world.blockAt(2, 62, 0), face));
  }

  private FakeProjectile flying() {
    return bench.world.entities().stream()
        .filter((EntityRef entity) -> entity instanceof FakeProjectile && entity.isValid())
        .map((EntityRef entity) -> (FakeProjectile) entity)
        .reduce((FakeProjectile first, FakeProjectile second) -> second)
        .orElseThrow();
  }
}
