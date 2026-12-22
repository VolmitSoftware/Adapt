package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Brewing leading Crafting, second ability: potions finished at your stand stack with identical ones, lasting brews
 * to 4, 8 or 16 a slot and brews with an instant effect to 2, 3 or 4. Bases never stack, and a stand's bottle slots
 * only ever take one bottle, whoever moves it.
 */
public final class CompactVials extends PairAbility<CompactVials.Config> {
  private static final Set<Id> BOTTLES = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));

  public CompactVials(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stackByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().instantStackByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BrewEvent e) {
    PlayerRef brewer = e.isCancelled() ? null : owner(e.block());
    if (brewer != null) {
      fire(brewer, null, e.block().center(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    PlayerRef brewer = e.brewerId() == null ? null : AdaptApi.platform().host().player(e.brewerId());
    if (brewer != null && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false, e);
    }
  }

  /** A hopper or other block move of a stacked potion into a stand puts one bottle in an empty slot, never the stack. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(InventoryMoveItemEvent e) {
    if (e.destinationKind() != InventoryKind.BREWING || !stacked(e.item())) {
      return;
    }
    e.setCancelled(true);
    BrewingStandRef stand = e.destinationBlock() == null ? null : e.destinationBlock().brewingStand().orElse(null);
    int slot = stand == null ? -1 : emptyBottleSlot(stand);
    if (slot >= 0 && e.source().removeSimilar(e.item().copyWithAmount(1), 1) > 0) {
      stand.setBottle(slot, e.item().copyWithAmount(1));
    }
  }

  /** Clicks that would put a stack of potions into a stand's bottle slot move one bottle instead. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(InventoryClickEvent e) {
    if (e.viewKind() != InventoryKind.BREWING) {
      return;
    }
    InventoryAction action = e.action();
    boolean shift = e.clickedKind() == InventoryKind.PLAYER && action == InventoryAction.MOVE_TO_OTHER_INVENTORY
        && stacked(e.currentItem());
    boolean bottleSlot = e.clickedKind() == InventoryKind.BREWING && e.slot() >= 0 && e.slot() < BrewingStandRef.BOTTLE_SLOTS;
    boolean place = bottleSlot && stacked(e.cursor()) && (action == InventoryAction.PLACE_ALL
        || action == InventoryAction.PLACE_SOME || action == InventoryAction.SWAP_WITH_CURSOR);
    boolean swap = bottleSlot && action == InventoryAction.HOTBAR_SWAP;
    if (!shift && !place && !swap) {
      return;
    }
    BrewingStandRef stand = e.player().openContainerBlock().flatMap(BlockRef::brewingStand).orElse(null);
    if (swap) {
      ItemRef hotbar = e.hotbarButton() < 0 ? null : e.player().inventory().item(e.hotbarButton());
      if (stacked(hotbar)) {
        e.setCancelled(true);
      }
      return;
    }
    e.setCancelled(true);
    if (stand == null) {
      return;
    }
    if (shift) {
      int slot = emptyBottleSlot(stand);
      if (slot >= 0) {
        stand.setBottle(slot, e.currentItem().copyWithAmount(1));
        e.setCurrentItem(e.currentItem().copyWithAmount(e.currentItem().amount() - 1));
      }
    } else if (stand.bottle(e.slot()).isEmpty()) {
      stand.setBottle(e.slot(), e.cursor().copyWithAmount(1));
      e.setCursor(e.cursor().copyWithAmount(e.cursor().amount() - 1));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent brew = context(BrewEvent.class);
    AdaptBrewCompleteEvent custom = context(AdaptBrewCompleteEvent.class);
    int compacted = 0;
    ItemRef shown = null;
    if (brew != null) {
      List<ItemRef> results = brew.results();
      for (int slot = 0; slot < results.size(); slot++) {
        ItemRef bottle = results.get(slot);
        if (compact(bottle, use.level())) {
          results.set(slot, bottle);
          compacted++;
          shown = bottle;
        }
      }
    } else if (custom != null) {
      Optional<BrewingStandRef> stand = custom.block().brewingStand();
      for (int slot = 0; stand.isPresent() && slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
        ItemRef bottle = stand.get().bottle(slot);
        if (compact(bottle, use.level())) {
          stand.get().setBottle(slot, bottle);
          compacted++;
          shown = bottle;
        }
      }
    }
    if (compacted == 0) {
      return Outcome.MISSED;
    }
    Rgb color = BrewFx.color(shown);
    int dust = compacted * 2;
    FxArgs args = FxArgs.builder().color("potion", color).integer("bottles", compacted)
        .integer("stack", size(shown, use.level())).build();
    cue(use.center(), new FxCue(BrewingDeclarations.Cues.COMPACT_VIALS, args), FxPriority.AMBIENT, FxKind.AESTHETIC,
        use.player(), (FxEmitter fallback) -> fallback
            .dustBurst(color, dust, 0.2D, 0.6F)
            .sound(Id.minecraft("block.brewing_stand.brew"), 0.3F, 1.5F));
    return Outcome.QUIET;
  }

  /** Gives a finished bottle its stack size for {@code level}; false for bases, opened bottles and anything else. */
  boolean compact(@Nullable ItemRef bottle, int level) {
    int size = size(bottle, level);
    if (size <= 1 || bottle.maxStackSize() == size) {
      return false;
    }
    bottle.setMaxStackSize(size);
    return true;
  }

  /** How many of {@code bottle} one slot holds at {@code level}: 1 for bases, opened bottles and non-potions. */
  int size(@Nullable ItemRef bottle, int level) {
    if (bottle == null || bottle.isEmpty() || !BOTTLES.contains(bottle.type()) || BrewingDoses.opened(bottle)) {
      return 1;
    }
    List<EffectInstance> effects = Brews.effects(bottle);
    if (effects.isEmpty()) {
      return 1;
    }
    boolean instant = effects.stream().anyMatch((EffectInstance effect) -> Brews.instant(effect.type()));
    return Math.max(1, byLevel(instant ? getConfig().instantStackByLevel : getConfig().stackByLevel, level));
  }

  private @Nullable PlayerRef owner(BlockRef block) {
    UUID owner = BlockOwners.owner(block).orElse(null);
    PlayerRef brewer = owner == null ? null : AdaptApi.platform().host().player(owner);
    return brewer != null && getActiveLevel(brewer) > 0 ? brewer : null;
  }

  private static boolean stacked(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && BOTTLES.contains(item.type()) && item.amount() > 1;
  }

  private static int emptyBottleSlot(BrewingStandRef stand) {
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      if (stand.bottle(slot).isEmpty()) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("Potions finished at your stand stack with identical ones.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bottles of a lasting brew one slot holds at levels 1, 2 and 3.", impact = "Higher values carry more buffs per slot.")
    int[] stackByLevel = {4, 8, 16};
    @ConfigDoc(value = "Bottles of a brew with an instant effect, such as Healing or Harming, one slot holds at levels 1, 2 and 3.", impact = "Higher values carry more heals per slot.")
    int[] instantStackByLevel = {2, 3, 4};
  }
}
