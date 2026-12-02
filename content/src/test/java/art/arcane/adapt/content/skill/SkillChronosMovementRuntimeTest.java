package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SkillChronosMovementRuntimeTest {
  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillChronos chronos;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Rider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
    chronos = (SkillChronos) skill;
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void walkingTenBlocksBetweenPulsesCountsAsMovement() throws Exception {
    pulse();
    player.moveTo(new Loc(world, 10.5D, 61D, 0.5D));
    pulse();

    assertThat(profile.getData().getStat("chronos.active.distance")).isGreaterThan(0D);
  }

  @Test
  void ridingAVehicleTenBlocksPaysNoMovement() throws Exception {
    FakeEntity cart = world.add(new FakeEntity(Id.minecraft("minecart"), new Loc(world, 0.5D, 61D, 0.5D)));
    cart.addPassenger(player);
    pulse();
    player.moveTo(new Loc(world, 10.5D, 61D, 0.5D));
    pulse();

    assertThat(profile.getData().getStat("chronos.active.distance")).isZero();
  }

  private void pulse() throws Exception {
    Method process = SkillChronos.class.getDeclaredMethod("processChronosPulse", PlayerRef.class, long.class,
        long.class);
    process.setAccessible(true);
    process.invoke(chronos, player, 5050L, 5050L);
  }
}
