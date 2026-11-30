package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SkullLaunchTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aSkullThrownDownMidAirLaunchesYou() {
    nether.learn(AbilitySlot.SECOND, 1, SkullLaunch.class);
    airborne(80F);

    FakeProjectile skull = throwSkull();

    assertThat(nether.launch(skull).isCancelled()).isTrue();
    assertThat(nether.bench.player.velocity().y()).isPositive();
    assertThat(nether.bench.player.velocity().z()).isGreaterThan(0.5D);
  }

  @Test
  void theTopLevelLaunchesFurther() {
    nether.learn(AbilitySlot.SECOND, 3, SkullLaunch.class);
    airborne(80F);

    nether.launch(throwSkull());

    assertThat(nether.bench.player.velocity().z()).isGreaterThan(1.5D);
  }

  @Test
  void aLevelThrowFliesOn() {
    nether.learn(AbilitySlot.SECOND, 3, SkullLaunch.class);
    airborne(0F);

    assertThat(nether.launch(throwSkull()).isCancelled()).isFalse();
  }

  private void airborne(float pitch) {
    nether.bench.player.setOnGround(false);
    nether.bench.player.moveTo(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 3D, 0.5D, 0F, pitch));
  }

  private FakeProjectile throwSkull() {
    return nether.skull(nether.bench.player.eyeLocation(), new Vec3(0D, -1D, 0D));
  }
}
