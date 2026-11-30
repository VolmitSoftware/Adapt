package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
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

class WitheringHourTest {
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
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WITHER = Id.minecraft("wither");

  @Test
  void theSkullOpensAFieldThatSlowsAndWithers() {
    nether.learn(AbilitySlot.FIRST, 1, WitheringHour.class);
    register();
    FakeLiving zombie = nether.zombie(6D, 0.5D);

    nether.hitEntity(nether.skull(zombie.location(), Vec3.ZERO), zombie);

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
    assertThat(zombie.hasEffect(WITHER)).isTrue();
  }

  @Test
  void arrowsInsideStopDead() {
    nether.learn(AbilitySlot.FIRST, 3, WitheringHour.class);
    register();
    FakeLiving zombie = nether.zombie(6D, 0.5D);
    FakeProjectile arrow = nether.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(nether.bench.world, 6D,
        zombie.location().y() + 1D, 1.5D)));
    arrow.trait(EntityTrait.ARROW);
    arrow.setVelocity(new Vec3(1D, 0D, 0D));

    nether.hitEntity(nether.skull(zombie.location(), Vec3.ZERO), zombie);
    nether.bench.advance(5);

    assertThat(arrow.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void mobsOutsideTheFieldAreUntouched() {
    nether.learn(AbilitySlot.FIRST, 1, WitheringHour.class);
    register();
    FakeLiving hit = nether.zombie(6D, 0.5D);
    FakeLiving far = nether.zombie(12D, 0.5D);

    nether.hitEntity(nether.skull(hit.location(), Vec3.ZERO), hit);

    assertThat(far.hasEffect(SLOWNESS)).isFalse();
  }

  private void register() {
    nether.bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    nether.bench.platform.host().effect(WITHER, EffectCategory.HARMFUL, false);
  }
}
