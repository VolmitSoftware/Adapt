package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLastRites;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** Brewing leading Trag'Oul, second ability: drinking a healing brew of your own winds back Last Rites' cooldown. */
public final class LifeTincture extends PairAbility<LifeTincture.Config> {
  private static final List<Id> LIFE = List.of(Brews.INSTANT_HEALTH, Brews.REGENERATION, Id.minecraft("health_boost"),
      Id.minecraft("absorption"));

  public LifeTincture(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("totem_of_undying"));
    requires(TragoulLastRites.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !Brews.brewedBy(e.item(), player)
        || !Brews.carries(Brews.effects(e.item()), LIFE)) {
      return;
    }
    long now = System.currentTimeMillis();
    long left = TragoulLastRites.DEATH_SAVE.remaining(player, now);
    if (left > 0L && left != Long.MAX_VALUE) {
      fire(player, null, player.location(), false, left);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Long left = context(Long.class);
    if (left == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    long kept = Math.round(left * (1D - byLevel(getConfig().cutByLevel, use.level())));
    use.player().data().set(TragoulLastRites.DEATH_SAVE.deadlineKey(), now + kept);
    TragoulLastRites rites = owned(TragoulLastRites.ID, TragoulLastRites.class);
    if (rites != null) {
      HudStatus.cooldown(use.player().uuid(), rites, now, kept);
    }
    cue(use.player().location().add(0D, 1D, 0D), FxCue.of(BrewingDeclarations.Cues.TIMER_DRAIN), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.TOTEM, 12, 0.3D, 0.5D, 0.3D, 0.1D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Drinking a Healing, Regeneration, Health Boost or Absorption potion you brewed cuts what is left of Last Rites' cooldown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Last Rites' remaining cooldown cut at levels 1, 2 and 3.", impact = "Higher values bring Last Rites back sooner.")
    double[] cutByLevel = {0.25D, 0.4D, 0.55D};

    public Config() {
      cooldownMillisByLevel = new long[]{360_000L, 300_000L, 240_000L};
    }
  }
}
