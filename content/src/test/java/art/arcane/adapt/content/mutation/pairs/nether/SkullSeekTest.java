package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SkullSeekTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillDiscovery.class, "discovery");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aSkullCurvesTowardAStudiedCreature() {
    nether.learn(AbilitySlot.THIRD, 1, SkullSeek.class);
    FakeLiving zombie = study();
    FakeProjectile skull = skull();

    nether.launch(skull);
    nether.bench.advance(SkullSteer.PERIOD_TICKS);

    assertThat(skull.velocity().x()).isPositive();
    assertThat(zombie.isValid()).isTrue();
  }

  @Test
  void aStudyFadesAfterItsTime() {
    SkullSeek ability = nether.learn(AbilitySlot.THIRD, 1, SkullSeek.class);
    ability.getConfig().studyMillisByLevel = new long[]{-1L, -1L, -1L};
    study();
    FakeProjectile skull = skull();

    nether.launch(skull);
    nether.bench.advance(SkullSteer.PERIOD_TICKS);

    assertThat(skull.velocity().x()).isZero();
  }

  @Test
  void anUnstudiedThrowFliesStraight() {
    nether.learn(AbilitySlot.THIRD, 3, SkullSeek.class);
    nether.zombie(10D, 0.5D);
    FakeProjectile skull = skull();

    nether.launch(skull);
    nether.bench.advance(SkullSteer.PERIOD_TICKS);

    assertThat(skull.velocity().x()).isZero();
  }

  private FakeLiving study() {
    FakeLiving zombie = nether.zombie(10D, 0.5D);
    nether.bench.adapt.post(new PlayerInteractEntityEvent(nether.bench.player, zombie, Hand.MAIN_HAND, Vec3.ZERO));
    return zombie;
  }

  private FakeProjectile skull() {
    return nether.skull(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1.5D, 1.5D), new Vec3(0D, 0D, 1D));
  }
}
