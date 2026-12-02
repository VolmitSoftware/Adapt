package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.content.adaptation.chronos.ChronosInstantRecall;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeBomb;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Abilities that keep their own cooldown deadlines hold a running one through a relog. */
class RelogCooldownTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class, SkillArchitect.class));
    adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void runningCooldownsSurviveQuitAndRejoin() throws Exception {
    List<Class<? extends Adaptation<?>>> types = List.of(ChronosRewind.class, ChronosInstantRecall.class,
        ChronosStasisField.class, ChronosTimeBomb.class, ArchitectFoundation.class);
    long until = System.currentTimeMillis() + 60_000L;
    for (Class<? extends Adaptation<?>> type : types) {
      cooldowns(find(type)).put(player.uuid(), until);
    }

    adapt.post(new PlayerQuitEvent(player));
    platform.scheduler().advance(2);
    adapt.join(player);

    for (Class<? extends Adaptation<?>> type : types) {
      assertThat(cooldowns(find(type))).as(type.getSimpleName()).containsEntry(player.uuid(), until);
    }
  }

  private static Adaptation<?> find(Class<? extends Adaptation<?>> type) {
    for (Skill<?> skill : AdaptCore.get().getAdaptServer().getSkillRegistry().getSkills()) {
      for (Adaptation<?> adaptation : skill.getAdaptations()) {
        if (type.isInstance(adaptation)) {
          return adaptation;
        }
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  @SuppressWarnings("unchecked")
  private static Map<UUID, Long> cooldowns(Adaptation<?> adaptation) throws Exception {
    Field field = adaptation.getClass().getDeclaredField("cooldowns");
    field.setAccessible(true);
    return (Map<UUID, Long>) field.get(adaptation);
  }
}
