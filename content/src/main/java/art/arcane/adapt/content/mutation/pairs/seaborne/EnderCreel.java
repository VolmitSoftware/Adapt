package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/** Seaborne leading Rift, third ability: with a full inventory, your catches go into your ender chest. */
public final class EnderCreel extends PairAbility<EnderCreel.Config> {
  private static final Set<Id> FISH = Set.of(Id.minecraft("cod"), Id.minecraft("salmon"), Id.minecraft("tropical_fish"),
      Id.minecraft("pufferfish"));
  private static final Set<Id> TREASURE = Set.of(Id.minecraft("name_tag"), Id.minecraft("saddle"),
      Id.minecraft("nautilus_shell"), Id.minecraft("enchanted_book"), Id.minecraft("bow"), Id.minecraft("fishing_rod"),
      Id.minecraft("heart_of_the_sea"));

  public EnderCreel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= 3 ? "all" : level >= 2 ? "fish, treasure" : "fish", 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    ItemEntityRef caught = SeaborneKit.caught(e);
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (caught == null || level <= 0 || !routed(caught.item().type(), level) || fits(player, caught.item())) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerFishEvent e = context(PlayerFishEvent.class);
    ItemEntityRef caught = e == null ? null : SeaborneKit.caught(e);
    PlayerRef player = use.player();
    if (caught == null || !player.enderChest().addItem(caught.item().copy()).isEmpty()) {
      return Outcome.MISSED;
    }
    caught.remove();
    fx(player.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.PORTAL, 10, 0D, 0D, 0D, 0.4D, 0.1D)
        .sound(Sounds.BLOCK_ENDER_CHEST_CLOSE, 0.5F, 1.4F);
    return Outcome.INSTANT;
  }

  private static boolean routed(Id type, int level) {
    return level >= 3 || FISH.contains(type) || (level >= 2 && TREASURE.contains(type));
  }

  private static boolean fits(PlayerRef player, ItemRef item) {
    for (ItemRef slot : player.inventory().contents()) {
      if (slot == null || slot.isEmpty() || (slot.isSimilar(item) && slot.amount() + item.amount() <= slot.maxStackSize())) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("When your inventory is full, catches go into your ender chest instead of the water.")
  public static class Config extends PairAbility.Config {
  }
}
