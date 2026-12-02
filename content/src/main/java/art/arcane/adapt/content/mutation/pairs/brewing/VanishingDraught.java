package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/**
 * Brewing leading Stealth, second ability: drinking an Invisibility brew of yours while sneaking drops a Shadow Decoy
 * where you stood, drawing the hunters while you walk off.
 */
public final class VanishingDraught extends PairAbility<VanishingDraught.Config> {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  public VanishingDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().decoyMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    boolean held = BindingRoute.vanilla(player, BrewingDeclarations.BIND_VANISHING_DECOY) ? player.isSneaking()
        : BindingRoute.down(player, BrewingDeclarations.BIND_VANISHING_DECOY);
    if (!e.isCancelled() && held && getActiveLevel(player) > 0 && Brews.brewedBy(e.item(), player)
        && Brews.carries(Brews.effects(e.item()), List.of(INVISIBILITY))) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    StealthShadowDecoy decoy = PairAbility.owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
    if (decoy == null || !decoy.isEnabled()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int ticks = (int) (byLevel(getConfig().decoyMillisByLevel, use.level()) / 50L);
    double radius = decoy.getDecoyRadius(Math.max(1, Brews.parentLevel(decoy, player)));
    Loc at = player.location();
    if (decoy.spawnDecoy(this, player, ticks, radius, (PlayerRef owner) -> {
    }) == null) {
      return Outcome.MISSED;
    }
    cue(at, FxCue.of(BrewingDeclarations.Cues.DECOY_SMOKE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Drinking your own Invisibility while sneaking drops a Shadow Decoy where you stood.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the decoy lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values draw mobs longer.")
    long[] decoyMillisByLevel = {3_000L, 4_000L, 5_000L};

    public Config() {
      cooldownMillisByLevel = new long[]{40_000L, 30_000L, 20_000L};
    }
  }
}
