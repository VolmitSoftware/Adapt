package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/**
 * Brewing leading Discovery, second ability: creatures caught by your splash brew glow through walls for a while, and
 * you get an Insight readout of the strongest one hit. Glowing is the vanilla effect, so others see it too.
 */
public final class RevealingSplash extends PairAbility<RevealingSplash.Config> {
  private static final Id GLOWING = Id.minecraft("glowing");

  public RevealingSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glow_ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().glowMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && !e.affected().isEmpty()) {
      fire(thrower, null, e.potion().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int ticks = (int) (byLevel(getConfig().glowMillisByLevel, use.level()) / 50L);
    LivingRef strongest = null;
    for (LivingRef living : e.affected().keySet()) {
      if (living.uuid().equals(use.player().uuid())) {
        continue;
      }
      if (!Brews.outline(use.player(), getId().toString(), living, Rgb.of(0xE0C060), ticks)) {
        Brews.give(living, EffectInstance.of(GLOWING, ticks, 0).withParticles(false));
      }
      if (strongest == null || living.maxHealth() > strongest.maxHealth()) {
        strongest = living;
      }
    }
    if (strongest == null) {
      return Outcome.MISSED;
    }
    MarkPort marks = MarkPort.current();
    if (marks.renders(use.player()) && marks.healthBar(getId().toString(), "health", use.player(), strongest,
        strongest.health() / Math.max(1D, strongest.maxHealth()), MarkStyle.outline(Rgb.of(0xE0C060)), ticks)) {
      marks.entityText(getId().toString(), "name", use.player(), strongest,
          List.of(strongest.type().path().replace('_', ' ')), MarkStyle.outline(Rgb.of(0xE0C060)), ticks);
      return Outcome.INSTANT;
    }
    HudStatus.show(use.player(), TextFormat.GOLD + strongest.type().path().replace('_', ' ') + TextFormat.GRAY + "  "
        + Format.f(strongest.health(), 1) + " / " + Format.f(strongest.maxHealth(), 1));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Creatures your splash brews catch glow through walls and show their health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long splashed creatures glow at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep them visible longer.")
    long[] glowMillisByLevel = {5_000L, 8_000L, 12_000L};
  }
}
