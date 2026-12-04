package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Pickaxes leading Rift, second ability: when Unbreakable Pact stops your pickaxe at 1 durability, the worn pick goes
 * into your ender chest and the best spare pickaxe there comes to your hand.
 */
public final class SparePickPull extends PairAbility<SparePickPull.Config> {
  private static final List<String> TIERS = List.of("wooden", "stone", "golden", "copper", "iron", "diamond", "netherite");

  public SparePickPull(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    requires(PickaxeSignals.UNBREAKABLE_PACT);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().minimumDurability, 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !PickaxeSignals.pactHeld(e) || !e.item().isSimilar(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    InventoryRef chest = player.enderChest();
    int best = bestSpare(chest, getConfig().minimumDurability);
    if (best < 0) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef worn = player.inventory().mainHand();
      ItemRef spare = chest.item(best);
      if (!ItemKinds.isPickaxe(worn) || spare == null || !ItemKinds.isPickaxe(spare)) {
        return;
      }
      chest.setItem(best, worn.copy());
      player.inventory().setMainHand(spare.copy());
    }, 1);
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_TEAR_SWAP, FxArgs.EMPTY, FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.PORTAL, 20, 0, 0.4D, 0, 0.4D, 0.2D)
        .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.5F, 1.4F));
    return Outcome.INSTANT;
  }

  /** The slot of {@code chest} holding the best usable spare pickaxe, by tier then durability left; -1 when none. */
  public static int bestSpare(InventoryRef chest, int minimum) {
    int best = -1;
    int bestTier = -1;
    int bestLeft = -1;
    for (int slot = 0; slot < chest.size(); slot++) {
      ItemRef item = chest.item(slot);
      if (item == null || item.isEmpty() || !ItemKinds.isPickaxe(item)) {
        continue;
      }
      int left = item.maxDamage() - item.damage();
      if (item.maxDamage() > 0 && left < minimum) {
        continue;
      }
      int tier = tier(item.type());
      if (tier > bestTier || (tier == bestTier && left > bestLeft)) {
        best = slot;
        bestTier = tier;
        bestLeft = left;
      }
    }
    return best;
  }

  private static int tier(Id type) {
    String path = type.path();
    int index = path.indexOf('_');
    return index < 0 ? 0 : TIERS.indexOf(path.substring(0, index));
  }

  @ConfigDescription("When Unbreakable Pact stops your pickaxe, it trades places with the best spare in your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability a spare pickaxe needs left to be brought to your hand.", impact = "Higher values skip spares that are nearly worn out.")
    int minimumDurability = 16;

    public Config() {
      cooldownMillisByLevel = new long[]{120_000L, 60_000L, 30_000L};
    }
  }
}
