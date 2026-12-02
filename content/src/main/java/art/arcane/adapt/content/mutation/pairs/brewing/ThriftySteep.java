package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Brewing leading Crafting, second ability: Thrifty Hands at your stand. A brew can finish without using up its
 * ingredient; the stand eats it as usual and it is put back right after.
 */
public final class ThriftySteep extends PairAbility<ThriftySteep.Config> {
  public ThriftySteep(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nether_wart"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BrewEvent e) {
    UUID owner = e.isCancelled() || e.ingredient().isEmpty() ? null : BlockOwners.owner(e.block()).orElse(null);
    PlayerRef brewer = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (brewer != null && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent e = context(BrewEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef kept = e.ingredient().copyWithAmount(1);
    AdaptApi.scheduler().runAt(e.block().location(), () -> {
      Optional<BrewingStandRef> stand = e.block().brewingStand();
      if (stand.isEmpty()) {
        return;
      }
      ItemRef now = stand.get().ingredient();
      if (now.isEmpty()) {
        stand.get().setIngredient(kept);
      } else if (now.isSimilar(kept) && now.amount() < now.maxStackSize()) {
        now.setAmount(now.amount() + 1);
        stand.get().setIngredient(now);
      }
    }, 1L);
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.INGREDIENT_BOUNCE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.HAPPY_VILLAGER, 6, 0.3D, 0.3D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A brew at your stand can finish without using up its ingredient.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a brew keeps its ingredient at levels 1, 2 and 3.", impact = "Higher values save more ingredients.")
    double[] chanceByLevel = {0.15D, 0.25D, 0.35D};
  }
}
