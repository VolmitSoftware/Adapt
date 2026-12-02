package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Brewing leading Architect, second ability: drinking your own brew while building gives Steady Hands' grace, no
 * knockback and a softer fall, for part of the potion's time.
 */
public final class SteadyDraught extends PairAbility<SteadyDraught.Config> {
  private final PlacedBlocks placed = new PlacedBlocks(1);

  public SteadyDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
    needs(PlatformNeed.partialAttribute(Attributes.SAFE_FALL_DISTANCE, "no softer fall"),
        PlatformNeed.partialAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, "no explosion knockback resistance"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().longestMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (!e.isCancelled() && getActiveLevel(e.player()) > 0) {
      placed.placed(e.player().uuid(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !Brews.brewedBy(e.item(), player)
        || placed.sinceLastPlaced(player.uuid()) > getConfig().buildingWindowMillis) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int longest = 0;
    for (EffectInstance effect : Brews.effects(e.item())) {
      if (!effect.isInfinite() && !Brews.instant(effect.type())) {
        longest = Math.max(longest, effect.durationTicks());
      }
    }
    long ticks = Math.min(byLevel(getConfig().longestMillisByLevel, use.level()) / 50L,
        Math.round(longest * byLevel(getConfig().shareByLevel, use.level())));
    if (ticks <= 0L) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    AdaptAttributeService attributes = AdaptAttributeService.get();
    String owner = getId().toString();
    if (!BrewingDeclarations.registered()) {
      attributes.applyTimed(player, owner, "brace", Attributes.KNOCKBACK_RESISTANCE, 1D, AttributeOperation.ADD_VALUE, ticks);
      attributes.applyTimed(player, owner, "blast", Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 1D,
          AttributeOperation.ADD_VALUE, ticks);
    }
    attributes.applyTimed(player, owner, "fall", Attributes.SAFE_FALL_DISTANCE, getConfig().safeFallBlocks,
        AttributeOperation.ADD_VALUE, ticks);
    HudStatus.duration(player.uuid(), this, System.currentTimeMillis(), ticks * 50L);
    Brews.mark(player, AdaptIds.Effects.STEADY_FOOTING, (int) ticks, 1);
    cue(player.location(), FxCue.of(BrewingDeclarations.Cues.STEADY_STANCE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.END_ROD, 8, 0.4D, 0.2D, 0.4D, 0.01D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Drinking your own brew while building gives Steady Hands' grace for part of the potion's time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the potion's longest effect the grace lasts, at levels 1, 2 and 3.", impact = "Higher values keep the grace on longer.")
    double[] shareByLevel = {0.25D, 0.5D, 1D};
    @ConfigDoc(value = "Longest the grace lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values allow longer grace from long potions.")
    long[] longestMillisByLevel = {60_000L, 120_000L, 180_000L};
    @ConfigDoc(value = "How recently you must have placed a block to count as building, in milliseconds.", impact = "Higher values count slower building.")
    long buildingWindowMillis = 10_000L;
    @ConfigDoc(value = "Extra safe fall distance the grace gives, in blocks.", impact = "Higher values soften longer falls.")
    double safeFallBlocks = 6D;
  }
}
