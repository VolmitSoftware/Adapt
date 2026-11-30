package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class CaughtFireballTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aFireballAboutToHitYouFreezes() {
    nether.learn(AbilitySlot.SECOND, 1, CaughtFireball.class);
    FakeProjectile fireball = incoming();

    assertThat(nether.hitEntity(fireball, nether.bench.player).isCancelled()).isTrue();
    assertThat(fireball.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void itFliesOnWhenTheFreezeEnds() {
    nether.learn(AbilitySlot.SECOND, 1, CaughtFireball.class);
    FakeProjectile fireball = incoming();
    nether.hitEntity(fireball, nether.bench.player);

    nether.bench.advance(21);

    assertThat(fireball.velocity().z()).isEqualTo(-1D);
  }

  @Test
  void aPlayerWithoutItIsHit() {
    nether.mutateOnly();
    FakeProjectile fireball = incoming();

    assertThat(nether.hitEntity(fireball, nether.bench.player).isCancelled()).isFalse();
  }

  private FakeProjectile incoming() {
    FakeProjectile fireball = nether.fireball(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D));
    fireball.setVelocity(new Vec3(0D, 0D, -1D));
    return fireball;
  }
}
