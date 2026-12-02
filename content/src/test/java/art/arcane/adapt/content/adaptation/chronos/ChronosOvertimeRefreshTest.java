package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChronosOvertimeRefreshTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Beaconed", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
    learn(ChronosOvertime.class, 5);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aBeaconsFirstEffectIsStretched() {
    EffectInstance beacon = EffectInstance.of(SPEED, 260, 1);
    player.addEffect(beacon);
    adapt.post(new EntityPotionEffectEvent(player, SPEED, null, beacon, EntityPotionEffectEvent.Action.ADDED,
        EntityPotionEffectEvent.Cause.BEACON));
    platform.scheduler().advance(2);

    assertThat(player.effect(SPEED).durationTicks()).isGreaterThan(260);
  }

  @Test
  void aBeaconsPeriodicRefreshIsNotStretchedAgain() {
    EffectInstance old = EffectInstance.of(SPEED, 200, 1);
    EffectInstance beacon = EffectInstance.of(SPEED, 260, 1);
    player.addEffect(beacon);
    adapt.post(new EntityPotionEffectEvent(player, SPEED, old, beacon, EntityPotionEffectEvent.Action.CHANGED,
        EntityPotionEffectEvent.Cause.BEACON));
    platform.scheduler().advance(2);

    assertThat(player.effect(SPEED).durationTicks()).isEqualTo(260);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("chronos").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
