package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** Brewing leading Nether, third ability: drinking your own brew while burning turns the burn into Regeneration. */
public final class QuenchingDraught extends PairAbility<QuenchingDraught.Config> {
  private static final Id REGENERATION = Id.minecraft("regeneration");

  public QuenchingDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("water_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration((long) (byLevel(getConfig().burnSecondsPerRegenSecondByLevel, level) * 1000D), 1), 1);
    statLore(v, Format.duration(getConfig().maxRegenerationTicks * 50L, 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0
        || !Brews.brewedBy(e.item(), player)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int burn = Math.max(0, player.fireTicks());
    Id ward = Id.minecraft("fire_resistance");
    int ticks = byLevel(getConfig().wardTicksByLevel, use.level());
    EffectInstance active = player.effect(ward);
    if (ticks > 0 && (active == null || (!active.isInfinite() && active.durationTicks() < ticks))) {
      Brews.give(player, EffectInstance.of(ward, ticks, 0));
      Potions.recordApplied(player, ward);
    } else if (burn == 0) {
      return Outcome.MISSED;
    }
    int regen = Math.min(getConfig().maxRegenerationTicks,
        (int) Math.round(burn / byLevel(getConfig().burnSecondsPerRegenSecondByLevel, use.level())));
    if (burn > 0) {
      player.setFireTicks(0);
    }
    ScreenPort screen = ScreenPort.current();
    if (burn > 0 && screen.renders(player)) {
      screen.play(player, new ScreenFx(AdaptIds.ScreenEffects.SCREEN_EDGE_TINT, 0.6F, 3, 3, 12, Rgb.of(0xE8E8E8)));
    }
    if (regen > 0) {
      Brews.give(player, EffectInstance.of(REGENERATION, regen, 0));
      Potions.recordApplied(player, REGENERATION);
    }
    cue(player.location().add(0D, 1D, 0D), FxCue.of(BrewingDeclarations.Cues.QUENCH_STEAM), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.CLOUD, 10, 0.3D, 0.5D, 0.3D, 0.05D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Every potion you brew and drink guards you against fire. If you are already burning, it also puts out the flames and turns the burn time into Regeneration.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fire Resistance granted by drinking your own brew at each rank, in ticks.", impact = "Longer wards cover more of the trip over lava.")
    int[] wardTicksByLevel = {200, 400, 600};
    @ConfigDoc(value = "Seconds of burn that make one second of Regeneration, at levels 1, 2 and 3.", impact = "Lower values give more Regeneration for the same burn.")
    double[] burnSecondsPerRegenSecondByLevel = {2D, 1.5D, 1D};
    @ConfigDoc(value = "Longest Regeneration one drink gives, in ticks.", impact = "Higher values let long burns heal for longer.")
    int maxRegenerationTicks = 400;
  }
}
