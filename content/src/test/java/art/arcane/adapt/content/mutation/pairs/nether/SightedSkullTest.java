package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import static org.assertj.core.api.Assertions.within;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SightedSkullTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillRanged.class, "ranged");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aThrownSkullFliesFaster() {
    nether.learn(AbilitySlot.SECOND, 1, SightedSkull.class);
    FakeProjectile skull = skull();

    nether.launch(skull);

    assertThat(skull.velocity().z()).isCloseTo(1.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelGivesAllOfForceShot() {
    nether.learn(AbilitySlot.SECOND, 3, SightedSkull.class);
    FakeProjectile skull = skull();

    nether.launch(skull);

    assertThat(skull.velocity().z()).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void otherProjectilesKeepTheirSpeed() {
    nether.learn(AbilitySlot.SECOND, 3, SightedSkull.class);
    FakeProjectile arrow = nether.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1.5D, 1.5D)));
    arrow.setShooter(nether.bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 1D));

    nether.launch(arrow);

    assertThat(arrow.velocity().z()).isEqualTo(1D);
  }

  private FakeProjectile skull() {
    return nether.skull(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1.5D, 1.5D), new Vec3(0D, 0D, 1D));
  }
}
