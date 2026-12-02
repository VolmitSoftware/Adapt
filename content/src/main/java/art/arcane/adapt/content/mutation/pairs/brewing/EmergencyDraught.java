package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.blocking.BlockingAxeBlows;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Brewing leading Blocking, third ability: when an axe knocks your shield out of use or it breaks, the first helpful
 * potion you brewed in your hotbar is drunk at once.
 */
public final class EmergencyDraught extends PairAbility<EmergencyDraught.Config> {
  private static final int HOTBAR = 9;

  public EmergencyDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "1", 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef defender = e.isCancelled() ? null : BlockingAxeBlows.defender(this, e);
    if (defender == null || getActiveLevel(defender) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(defender, () -> {
      if (BlockingAxeBlows.disabledTicks(defender) > 0) {
        fire(defender, null, defender.location(), false);
      }
    }, 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemBreakEvent e) {
    if (BlockingShields.isShield(e.item()) && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, e.player().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int slot = Brews.findBrew(player, HOTBAR, Brews::allHelpful);
    if (slot < 0) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = Brews.effects(player.inventory().item(slot));
    Brews.fly(player.inventory().item(slot), player.location().add(0D, 0.8D, 0D), player);
    Brews.useUp(player, slot);
    Brews.apply(player, effects, null);
    cue(player.location().add(0D, 1D, 0D), FxCue.of(BrewingDeclarations.Cues.QUICK_DRINK), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.HAPPY_VILLAGER, 10, 0.3D, 0.5D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Losing your shield to an axe or a break drinks a helpful brew of yours from the hotbar at once.")
  public static class Config extends PairAbility.Config {
    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
