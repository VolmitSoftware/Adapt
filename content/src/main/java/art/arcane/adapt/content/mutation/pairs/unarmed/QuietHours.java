package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglass;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Chronos, third ability: while you Meditate, the death-save cooldown Hourglass Guard and Second
 * Chance share runs faster.
 */
public final class QuietHours extends MeditationAbility<QuietHours.Config> {
  private static final Rgb SAND = new Rgb(232, 195, 106);
  private final Map<UUID, Long> spans = new ConcurrentHashMap<>();

  public QuietHours(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedByLevel, level), 1), 1);
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    long now = System.currentTimeMillis();
    long remaining = ChronosHourglassGuard.DEATH_SAVE.remaining(player, now);
    if (remaining <= 0L || remaining == Long.MAX_VALUE) {
      spans.remove(player.uuid());
      return false;
    }
    long extra = Math.round(1000D * (byLevel(getConfig().speedByLevel, level) - 1D));
    long left = Math.max(0L, remaining - extra);
    player.data().set(ChronosHourglassGuard.DEATH_SAVE.deadlineKey(), now + left);
    ChronosHourglassGuard guard = owned(ChronosHourglassGuard.ID, ChronosHourglassGuard.class);
    if (guard != null) {
      guard.deadlineMoved(player.uuid(), now + left);
    } else {
      ChronosHourglass.retime(player.uuid(), now + left);
    }
    long span = spans.merge(player.uuid(), remaining, Math::max);
    ScreenPort.current().hud(player, HudWidgets.HOURGLASS, FxArgs.builder()
        .integer(HudWidgets.TICKS, (int) Math.max(1L, left / 50L))
        .number(HudWidgets.VALUE, span <= 0L ? 0D : left / (double) span)
        .color(HudWidgets.COLOR, SAND).build());
    cue(player.location(), new FxCue(UnarmedDeclarations.cue("quiet_hours"),
        FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
        });
    return true;
  }

  @ConfigDescription("While you Meditate, the death-save cooldown of Hourglass Guard or Second Chance runs faster.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "How many times as fast the cooldown runs at levels 1, 2 and 3.", impact = "Higher values wind the clock back sooner.")
    double[] speedByLevel = {1.5D, 2D, 2.5D};
  }
}
