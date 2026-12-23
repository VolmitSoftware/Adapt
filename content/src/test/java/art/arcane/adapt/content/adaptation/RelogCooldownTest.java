package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.content.adaptation.chronos.ChronosInstantRecall;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeBomb;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSeismicPing;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneDeepSalvager;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.DeepFortune;
import art.arcane.adapt.content.adaptation.stealth.StealthDecoySwap;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.skill.SkillHost;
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
import java.util.ArrayList;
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
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class, SkillArchitect.class, SkillStealth.class,
        SkillExcavation.class, SkillDiscovery.class, SkillSeaborne.class));
    adapt.join(player);
  }

  @AfterEach
  void stop() throws Exception {
    shared().remove(player.uuid());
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

  @Test
  void abilityCooldownsStayRunningThroughQuitAndRejoin() throws Exception {
    long cooldownMillis = 60_000L;
    List<Cooldowns> running = List.of(
        cooldowns(find(StealthShadowDecoy.class), "decoyCooldowns"),
        cooldowns(find(StealthDecoySwap.class), "cooldowns"),
        cooldowns(find(ExcavationSeismicPing.class), "cooldowns"),
        cooldowns(find(DiscoveryCartographerPulse.class), "cooldowns"),
        cooldowns(find(SeaborneDeepSalvager.class), "shimmerCooldowns"),
        cooldowns(find(DeepFortune.class), "scanCooldowns"));
    for (Cooldowns cooldowns : running) {
      cooldowns.mark(player.uuid(), cooldownMillis);
    }

    adapt.post(new PlayerQuitEvent(player));
    platform.scheduler().advance(2);
    adapt.join(player);

    for (int i = 0; i < running.size(); i++) {
      assertThat(running.get(i).isReady(player.uuid(), cooldownMillis)).as("cooldown " + i).isFalse();
    }
  }

  private static Cooldowns cooldowns(Adaptation<?> adaptation, String name) throws Exception {
    Field field = adaptation.getClass().getDeclaredField(name);
    field.setAccessible(true);
    return (Cooldowns) field.get(adaptation);
  }

  private static Adaptation<?> find(Class<? extends Adaptation<?>> type) {
    for (Skill<?> skill : AdaptCore.get().getAdaptServer().getSkillRegistry().getSkills()) {
      List<Adaptation<?>> owned = new ArrayList<>(skill.getAdaptations());
      owned.addAll(SkillHost.of(skill).getUpgrades());
      for (Adaptation<?> adaptation : owned) {
        if (type.isInstance(adaptation)) {
          return adaptation;
        }
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  @SuppressWarnings("unchecked")
  private static Map<UUID, Long> cooldowns(Adaptation<?> adaptation) throws Exception {
    if (adaptation instanceof ChronosRewind) {
      return shared();
    }
    Field field = adaptation.getClass().getDeclaredField("cooldowns");
    field.setAccessible(true);
    return (Map<UUID, Long>) field.get(adaptation);
  }

  /** Rewind and Second Chance share one recharge, kept outside the ability. */
  @SuppressWarnings("unchecked")
  private static Map<UUID, Long> shared() throws Exception {
    Field field = ChronosRewind.class.getDeclaredField("SHARED_COOLDOWNS");
    field.setAccessible(true);
    return (Map<UUID, Long>) field.get(null);
  }
}
