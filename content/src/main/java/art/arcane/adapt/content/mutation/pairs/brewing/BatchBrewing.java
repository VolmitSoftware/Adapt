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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Crafting, first ability: shift-click an ingredient into your stand and it brews more rounds in a
 * row, as Bulk Artisan does for crafts. After each round the finished bottles go to your inventory and fresh base
 * bottles and another ingredient come from it.
 */
public final class BatchBrewing extends PairAbility<BatchBrewing.Config> {
  private final Map<BlockRef, Batch> batches = new ConcurrentHashMap<>();

  public BatchBrewing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hopper"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().roundsByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.viewKind() != InventoryKind.BREWING || e.clickedKind() != InventoryKind.PLAYER
        || e.action() != InventoryAction.MOVE_TO_OTHER_INVENTORY || e.currentItem().isEmpty()
        || !Brews.effects(e.currentItem()).isEmpty() || getActiveLevel(player) <= 0) {
      return;
    }
    player.openContainerBlock().ifPresent((BlockRef block) ->
        batches.put(block, new Batch(player.uuid(), byLevel(getConfig().roundsByLevel, getActiveLevel(player)))));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BrewEvent e) {
    Batch batch = e.isCancelled() ? null : batches.get(e.block());
    PlayerRef player = batch == null ? null : AdaptApi.platform().host().player(batch.player());
    if (player == null) {
      batches.remove(e.block());
      return;
    }
    fire(player, null, e.block().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent e = context(BrewEvent.class);
    Batch batch = e == null ? null : batches.get(e.block());
    if (batch == null) {
      return Outcome.MISSED;
    }
    if (batch.rounds() <= 1) {
      batches.remove(e.block());
    } else {
      batches.put(e.block(), new Batch(batch.player(), batch.rounds() - 1));
    }
    ItemRef ingredient = e.ingredient().copyWithAmount(1);
    List<ItemRef> bases = e.potions();
    PlayerRef player = use.player();
    AdaptApi.scheduler().runAt(e.block().location(), () -> refill(player, e.block(), ingredient, bases), 1L);
    return Outcome.INSTANT;
  }

  private void refill(PlayerRef player, BlockRef block, ItemRef ingredient, List<ItemRef> bases) {
    Optional<BrewingStandRef> found = block.brewingStand();
    if (found.isEmpty() || !player.isOnline()) {
      batches.remove(block);
      return;
    }
    BrewingStandRef stand = found.get();
    InventoryRef inventory = player.inventory();
    int filled = 0;
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS && slot < bases.size(); slot++) {
      ItemRef base = bases.get(slot);
      if (base.isEmpty() || inventory.removeSimilar(base.copyWithAmount(1), 1) <= 0) {
        continue;
      }
      ItemRef finished = stand.bottle(slot);
      if (!finished.isEmpty()) {
        Brews.fly(finished, block.center(), player);
        for (ItemRef leftover : inventory.addItem(finished)) {
          player.world().dropItemNaturally(player.location().position(), leftover);
        }
      }
      Brews.fly(base, player.location().add(0D, 1D, 0D), block.center());
      stand.setBottle(slot, base.copyWithAmount(1));
      filled++;
    }
    if (filled > 0 && stand.ingredient().isEmpty() && inventory.removeSimilar(ingredient, 1) > 0) {
      Brews.fly(ingredient, player.location().add(0D, 1D, 0D), block.center().add(0D, 0.4D, 0D));
      stand.setIngredient(ingredient.copy());
      cue(block.center(), FxCue.of(BrewingDeclarations.Cues.BATCH_LOOP), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback
          .particle(Particles.HAPPY_VILLAGER, 6, 0.3D, 0.3D, 0.3D, 0D, 0D));
    } else {
      batches.remove(block);
    }
  }

  private record Batch(UUID player, int rounds) {
  }

  @ConfigDescription("Shift-clicking an ingredient into your stand brews extra rounds, refilled from your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra rounds one shift-click brews at levels 1, 2 and 3.", impact = "Higher values brew more without tending the stand.")
    int[] roundsByLevel = {1, 2, 3};
  }
}
