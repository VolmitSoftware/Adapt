package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.UUID;

/**
 * Brewing leading Rift, second ability: a stand you own sends finished potions straight into your ender chest when a
 * brew completes. Bottles the chest has no room for stay in the stand.
 */
public final class BrewedDelivery extends PairAbility<BrewedDelivery.Config> {
  public BrewedDelivery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bottlesByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BrewEvent e) {
    UUID owner = e.isCancelled() ? null : BlockOwners.owner(e.block()).orElse(null);
    PlayerRef brewer = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (brewer != null && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent e = context(BrewEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int left = byLevel(getConfig().bottlesByLevel, use.level());
    List<ItemRef> results = e.results();
    int sent = 0;
    for (int slot = 0; slot < results.size() && sent < left; slot++) {
      ItemRef potion = results.get(slot);
      if (Brews.effects(potion).isEmpty()) {
        continue;
      }
      Brews.stamp(potion, use.player().uuid());
      Brews.fly(potion, use.center(), use.center().add(0D, 1.4D, 0D));
      if (use.player().enderChest().addItem(potion.copy()).isEmpty()) {
        results.set(slot, AdaptApi.platform().host().items().empty());
        sent++;
      }
    }
    if (sent <= 0) {
      return Outcome.MISSED;
    }
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.ENDER_DROP), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.PORTAL, 16, 0.3D, 0.4D, 0.3D, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your stands send finished potions straight into your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bottles each brew sends at levels 1, 2 and 3.", impact = "Higher values send more of each brew.")
    int[] bottlesByLevel = {1, 2, 3};
  }
}
