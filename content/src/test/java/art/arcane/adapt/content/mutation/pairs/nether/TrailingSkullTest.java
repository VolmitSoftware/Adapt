package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TrailingSkullTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillHunter.class, "hunter");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aSkullTurnsTowardTheCreatureYouWounded() {
    nether.learn(AbilitySlot.FIRST, 1, TrailingSkull.class);
    FakeLiving zombie = nether.zombie(10D, 0.5D);
    zombie.setHealth(8D);
    nether.bench.kit.hit(nether.bench.player, zombie, 3D, false);
    FakeProjectile skull = skull();

    nether.launch(skull);
    nether.bench.advance(SkullSteer.PERIOD_TICKS);

    assertThat(skull.velocity().x()).isPositive();
  }

  @Test
  void aCreatureStillAboveHalfHealthIsNotTrailed() {
    nether.learn(AbilitySlot.FIRST, 3, TrailingSkull.class);
    FakeLiving zombie = nether.zombie(10D, 0.5D);
    nether.bench.kit.hit(nether.bench.player, zombie, 1D, false);
    FakeProjectile skull = skull();

    nether.launch(skull);
    nether.bench.advance(SkullSteer.PERIOD_TICKS);

    assertThat(skull.velocity().x()).isZero();
  }

  @Test
  void bendingKeepsTheSkullsSpeed() {
    Vec3 bent = SkullSteer.bend(new Vec3(0D, 0D, 1D), Vec3.ZERO, new Vec3(1D, 0D, 0D), 0.5D);

    assertThat(bent.length()).isCloseTo(1D, within(1.0E-9D));
    assertThat(bent.x()).isPositive();
  }

  private FakeProjectile skull() {
    return nether.skull(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1.5D, 1.5D), new Vec3(0D, 0D, 1D));
  }
}
