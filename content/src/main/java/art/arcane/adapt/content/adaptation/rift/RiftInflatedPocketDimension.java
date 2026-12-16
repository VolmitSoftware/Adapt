/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.xp.ItemTransferXp;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class RiftInflatedPocketDimension extends SimpleAdaptation<RiftInflatedPocketDimension.Config> {
  public static final Id ID = Id.adapt("rift/inflated_pocket_dimension");
  public static final PlayerPreference<CommonPreferences.Toggle> PULL = CommonPreferences.toggle("pull", Text.key("adapt.riftinflatedpocketdimension.preferences.preference_pull"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> REFILL = CommonPreferences.toggle("refill", Text.key("adapt.riftinflatedpocketdimension.preferences.preference_refill"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> STORE = CommonPreferences.toggle("store", Text.key("adapt.riftinflatedpocketdimension.preferences.preference_store"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<Items> ITEMS = PlayerPreference.of("items", Items.class, Items.ALL, List.of(
          new PlayerPreference.Choice<>(Items.ALL, Text.key("adapt.riftinflatedpocketdimension.preferences.preference_items_all"), Id.minecraft("hopper"), 1),
          new PlayerPreference.Choice<>(Items.BLOCKS, Text.key("adapt.riftinflatedpocketdimension.preferences.preference_items_blocks"), Id.minecraft("stone"), 1),
          new PlayerPreference.Choice<>(Items.FOOD, Text.key("adapt.riftinflatedpocketdimension.preferences.preference_items_food"), Id.minecraft("bread"), 1))).labelled(Text.key("adapt.riftinflatedpocketdimension.preferences.preference_items"));

  private static final int MAIN_INVENTORY_SLOTS = 36;

  private final Map<Long, ItemRef> pendingStores = new ConcurrentHashMap<>();
  private final RiftPocket pocket = new RiftPocket(this, this::acceptsItem);
  private Subscription bound = Subscription.NONE;

  public RiftInflatedPocketDimension() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("ender_eye"));
    setInterval(600);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ender_chest"))
        .key("challenge_rift_pocket_5k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("ender_chest"))
            .key("challenge_rift_pocket_store_10k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_rift_pocket_5k", "rift.inflated-pocket.items-pulled", 5000, 400);
    registerMilestone("challenge_rift_pocket_store_10k", "rift.inflated-pocket.items-stored", 10000, 1000);
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  private boolean acceptsItem(PlayerRef player, Id type) {
    return switch (preference(player, ITEMS)) {
      case ALL -> true;
      case BLOCKS -> items().isBlock(type);
      case FOOD -> items().isEdible(type);
    };
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, PULL, REFILL, STORE, ITEMS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + "+ " + Text.key("adapt.rift.inflated_pocket_dimension.lore1").resolve());
    v.addLore(TextFormat.GREEN + "+ " + Text.key("adapt.rift.inflated_pocket_dimension.lore2").resolve());
    v.addLore(TextFormat.GREEN + "+ " + Text.key("adapt.rift.inflated_pocket_dimension.lore3").resolve());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND) {
      return;
    }

    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_BLOCK && action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.LEFT_CLICK_AIR) {
      return;
    }

    PlayerRef p = e.player();
    if (!hasActiveAdaptation(p) || !preferenceEnabled(p, PULL)) {
      return;
    }

    ItemRef hand = p.inventory().mainHand();
    if (!hand.type().isAir()) {
      return;
    }

    BlockRef target = action == InteractAction.RIGHT_CLICK_BLOCK ? e.clickedBlock() : p.targetBlock(5);
    if (target == null) {
      return;
    }

    Id requested = target.type();
    if (!items().isItem(requested) || requested.isAir()) {
      return;
    }

    int moved = pocket.pull(p, requested, getConfig().rightClickPullAmount, true);
    if (moved <= 0) {
      return;
    }

    e.setCancelled(true);
    Loc from = target.location().add(0.5, 0.5, 0.5);
    RiftFidelity.outOfTear(this, p, AdaptApi.platform().host().items().create(requested, moved));
    Vec3 toHand = p.eyeLocation().position().subtract(from.position());
    cue(from, FxCue.of(RiftCues.POCKET), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter cueFx) -> {
      cueFx.chord(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.4f, 1.7f, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.3f, 1.6f);
      RiftCues.threadRig(this, from, from.add(toHand.x(), toHand.y() - 0.4D, toHand.z()), p);
    });
    addStat(p, "rift.inflated-pocket.items-pulled", moved);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPlaceEvent e) {
    if (!preferenceEnabled(e.player(), REFILL)) {
      return;
    }
    PlayerRef p = e.player();
    if (!hasActiveAdaptation(p)) {
      return;
    }

    pocket.refillAfterPlace(p, e.block(), getConfig().buildRefillAmount,
        (PlayerRef player) -> preferenceEnabled(player, REFILL),
        (PlayerRef player, int moved) -> addStat(player, "rift.inflated-pocket.items-pulled", moved));
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, RiftDeclarations.POCKET_STORE, this::storeHeld);
  }

  @Override
  public void unregister() {
    bound.cancel();
    pendingStores.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerDropItemEvent e) {
    PlayerRef p = e.player();
    if (e.itemDrop().isDead() || !preferenceEnabled(p, STORE) || !BindingRoute.vanilla(p, RiftDeclarations.POCKET_STORE)
        || getActiveLevel(p, PlayerRef::isSneaking) <= 0) {
      return;
    }

    ItemRef dropped = e.itemDrop().item().copy();
    if (dropped.isEmpty() || !acceptsItem(p, dropped.type())) {
      return;
    }
    if (!fits(p, dropped)) {
      e.setCancelled(true);
      return;
    }

    // Claim the gesture before Omni-Tool can split it. A cancelled drop goes back to the player.
    e.itemDrop().remove();
    pendingStores.put(e.dispatchId(), dropped);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void finishStore(PlayerDropItemEvent e) {
    ItemRef dropped = pendingStores.remove(e.dispatchId());
    if (dropped == null || e.isCancelled()) {
      return;
    }
    PlayerRef p = e.player();
    stored(p, dropped, e.itemDrop().location());
    if (masterworked(p)) {
      storeMatching(p, dropped);
    }
  }

  /** Masterworked: the rest of the main inventory's stacks of the dropped item follow it, while they fit. */
  private void storeMatching(PlayerRef p, ItemRef dropped) {
    InventoryRef inventory = p.inventory();
    int end = Math.min(MAIN_INVENTORY_SLOTS, inventory.size());
    for (int slot = 0; slot < end; slot++) {
      ItemRef stack = inventory.item(slot);
      if (stack == null || stack.isEmpty() || !stack.isSimilar(dropped)) {
        continue;
      }
      ItemRef moved = stack.copy();
      if (!fits(p, moved)) {
        return;
      }
      inventory.clear(slot);
      stored(p, moved, RiftFidelity.hand(p));
    }
  }

  /** The store binding on its own key: the stack in the main hand goes to the ender chest. */
  private void storeHeld(PlayerRef p) {
    ItemRef held = p.inventory().mainHand();
    if (!preferenceEnabled(p, STORE) || !hasActiveAdaptation(p) || held == null || held.isEmpty()
        || !acceptsItem(p, held.type())) {
      return;
    }
    ItemRef stack = held.copy();
    if (!fits(p, stack)) {
      return;
    }
    p.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    stored(p, stack, RiftFidelity.hand(p));
  }

  private boolean fits(PlayerRef p, ItemRef item) {
    InventoryRef enderChest = p.enderChest();
    if (canFullyFitInInventory(enderChest, item, enderChest.maxStackSize())) {
      return true;
    }
    cue(p, FxCue.of(RiftCues.POCKET), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p, (FxEmitter cueFx) -> cueFx
        .burst(Particles.SMOKE, 3, 0.2)
        .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f));
    HudStatus.show(p, this, Text.key("adapt.rift.inflated_pocket_dimension.ender_chest_full"));
    return false;
  }

  private void stored(PlayerRef p, ItemRef dropped, Loc dropAt) {
    int moved = dropped.amount();
    for (ItemRef left : p.enderChest().addItem(dropped.copy())) {
      moved -= left.amount();
      safeGiveItem(p, left);
    }
    if (moved <= 0) {
      return;
    }
    dropped = dropped.copyWithAmount(moved);
    RiftFidelity.intoTear(this, dropped, dropAt, RiftFidelity.hand(p), p);

    cue(p, FxCue.of(RiftCues.POCKET), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter cueFx) -> cueFx
        .particle(Particles.PORTAL, 5, 0, 1.0, 0, 0.2, 0.03)
        .sound(Sounds.BLOCK_ENDER_CHEST_CLOSE, 0.5f, 1.4f));
    double credited = ItemTransferXp.claim(getSkill(), p, dropped.type().legacyName(),
        dropped.amount(), dropped.maxStackSize(), getConfig().transferXpWindowMillis);
    if (credited > 0D) {
      addStat(p, "rift.inflated-pocket.items-stored", credited);
      xp(p, credited * getConfig().xpPerTransferredItem, "rift:inflated-pocket:store");
    }
  }

  @Override
  protected void normalizeLoadedConfig(Config config) {
    config.transferXpWindowMillis = Math.max(1000L, Math.min(86400000L, config.transferXpWindowMillis));
  }

  private boolean canFullyFitInInventory(InventoryRef inventory, ItemRef stack, int inventoryMaxStackSize) {
    if (!ItemKinds.isItem(stack)) {
      return false;
    }

    int remaining = stack.amount();
    int maxPerSlot = Math.min(stack.maxStackSize(), inventoryMaxStackSize);
    List<ItemRef> contents = inventory.contents();

    for (ItemRef existing : contents) {
      if (!ItemKinds.isItem(existing) || !existing.isSimilar(stack)) {
        continue;
      }

      remaining -= Math.max(0, maxPerSlot - existing.amount());
      if (remaining <= 0) {
        return true;
      }
    }

    for (ItemRef existing : contents) {
      if (existing == null || existing.type().isAir()) {
        remaining -= maxPerSlot;
        if (remaining <= 0) {
          return true;
        }
      }
    }

    return false;
  }


  /** The chime of a refill; an empty hand also gets the portal puff at the placed block. */
  public static void refillFx(Adaptation<?> owner, PlayerRef p, BlockRef placedBlock, boolean wasEmptyHand) {
    if (RiftFidelity.flies() && AdaptApi.platform().host().items().isItem(placedBlock.type())) {
      RiftFidelity.outOfTear(owner, p, AdaptApi.platform().host().items().create(placedBlock.type(), 1));
    }
    if (wasEmptyHand) {
      RiftCues.play(owner, placedBlock.location().add(0.5, 0.5, 0.5), RiftCues.POCKET, FxPriority.TRAIL, FxKind.AESTHETIC, p,
          (FxEmitter cueFx) -> cueFx
          .particle(Particles.REVERSE_PORTAL, 3, 0, 0.3, 0, 0.15, 0.02)
          .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.3f, 1.9f));
    } else {
      RiftCues.play(owner, p, RiftCues.POCKET, FxPriority.TRAIL, FxKind.AESTHETIC, p,
          (FxEmitter cueFx) -> cueFx.sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.3f, 1.9f));
    }
  }

  @ConfigDescription("Building and empty-hand block targeting can fetch materials from your ender chest, and sneak-drop stores items into it.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Build Refill Amount for the Rift Inflated Pocket Dimension adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int buildRefillAmount = 64;
    @ConfigDoc(value = "Controls Right Click Pull Amount for the Rift Inflated Pocket Dimension adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int rightClickPullAmount = 64;
    @ConfigDoc(value = "Controls XP Per Transferred Item for the Rift Inflated Pocket Dimension adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerTransferredItem = 0.08;
    @ConfigDoc(value = "Milliseconds to replenish one stack of storage XP credit per material.", impact = "Higher values reduce rewards for repeatedly storing the same material.")
    long transferXpWindowMillis = 600000L;

    public Config() {
      permanent = true;
      baseCost = 5;
      costFactor = 1;
      maxLevel = 1;
      initialCost = 6;
    }
  }

  public enum Items { ALL, BLOCKS, FOOD }
}
