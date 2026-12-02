package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglass;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.notification.HudStatusSpec;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mockStatic;

/** Unarmed leading Chronos, third ability: Quiet Hours winds the rewind cooldown while meditating. */
class QuietHoursTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillChronos.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ScreenPort.class);
    moves.close();
    bench.close();
  }

  private QuietHours learn(int level) {
    bench.ability("unarmed", "chronos", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "chronos", AbilitySlot.THIRD, QuietHours.class);
  }

  private long cooldownLeft() {
    return ChronosHourglassGuard.DEATH_SAVE.remaining(bench.player, System.currentTimeMillis());
  }

  @Test
  void meditatingTakesHalfASecondMoreOffTheRewindCooldownAtTheFirstLevel() {
    QuietHours hours = learn(1);
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), 60_000L);
    moves.meditate();
    long before = cooldownLeft();

    hours.onTick();

    assertThat(before - cooldownLeft()).isBetween(480L, 600L);
  }

  @Test
  void theTopLevelTakesAndAHalfSecondsMore() {
    QuietHours hours = learn(3);
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), 60_000L);
    moves.meditate();
    long before = cooldownLeft();

    hours.onTick();

    assertThat(before - cooldownLeft()).isBetween(1480L, 1600L);
  }

  @Test
  void theCooldownGlyphEndsAtTheMovedDeadline() {
    QuietHours hours = learn(3);
    long saved = System.currentTimeMillis();
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, saved, 60_000L);
    moves.meditate();
    try (MockedStatic<AdaptHud> hud = mockStatic(AdaptHud.class)) {
      hud.when(() -> AdaptHud.capable(any())).thenReturn(true);
      ChronosHourglass.showCooldown(bench.player.uuid(), bench.registry.getAdaptation(ChronosHourglassGuard.ID), saved,
          60_000L);

      hours.onTick();

      ArgumentCaptor<HudStatusSpec> shown = ArgumentCaptor.forClass(HudStatusSpec.class);
      hud.verify(() -> AdaptHud.status(any(), anyString(), shown.capture()), atLeastOnce());
      HudStatusSpec last = shown.getValue();
      long deadline = bench.player.data().getOrDefault(ChronosHourglassGuard.DEATH_SAVE.deadlineKey(), 0L);
      assertThat(last.startedAtMillis()).isEqualTo(saved);
      assertThat(last.startedAtMillis() + last.durationMillis()).isEqualTo(deadline).isLessThan(saved + 60_000L - 1_000L);
    }
  }

  @Test
  void standingDoesNotSpeedTheCooldown() {
    QuietHours hours = learn(3);
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), 60_000L);
    long before = cooldownLeft();

    hours.onTick();

    assertThat(before - cooldownLeft()).isLessThan(100L);
  }

  @Test
  void meditatingShowsTheCooldownAsAnHourglass() {
    QuietHours hours = learn(1);
    List<Id> widgets = new ArrayList<>();
    AdaptPorts.install(ScreenPort.class, new ScreenPort() {
      @Override
      public boolean hud(PlayerRef viewer, Id widget, FxArgs args) {
        widgets.add(widget);
        return true;
      }
    });
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), 60_000L);
    moves.meditate();

    hours.onTick();

    assertThat(widgets).containsExactly(HudWidgets.HOURGLASS);
  }
}
