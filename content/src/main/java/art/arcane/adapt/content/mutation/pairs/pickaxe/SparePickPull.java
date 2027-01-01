package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * Pickaxes leading Rift, second ability: when Unbreakable Pact stops your pickaxe at 1 durability, the worn pick goes
 * into your ender chest and the best spare pickaxe there comes to your hand.
 */
public final class SparePickPull extends PairAbility<SparePickPull.Config> {
  private static final List<String> TIERS = List.of("wooden", "stone", "golden", "copper", "iron", "diamond", "netherite");

  public SparePickPull(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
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

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void tend(PlayerInteractEvent event) {
    PlayerRef player = event.player();
    if (PickaxeSignals.tendPick(event) && getActiveLevel(player) > 0
        && fire(player, null, player.location(), false, event)) {
      event.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    InventoryRef chest = player.enderChest();
    int best = bestSpare(chest, getConfig().minimumDurability);
    if (best < 0) {
      return Outcome.MISSED;
    }
    int slot = player.inventory().heldSlot();
    ItemRef requested = player.inventory().mainHand().copy();
    ItemRef offered = chest.item(best).copy();
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef worn = player.inventory().mainHand();
      ItemRef spare = chest.item(best);
      if (!player.isOnline() || slot != player.inventory().heldSlot() || !requested.isSimilar(worn)
          || spare == null || !offered.isSimilar(spare) || !ItemKinds.isPickaxe(worn) || !ItemKinds.isPickaxe(spare)) {
        return;
      }
      chest.setItem(best, worn.copy());
      player.inventory().setMainHand(spare.copy());
    }, 1);
    Vec3 hand = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    cue(player, new FxCue(PickaxesDeclarations.CUE_TEAR_SWAP, FxArgs.builder()
            .id("worn", player.inventory().mainHand().type()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.PORTAL, 8, hand.x(), hand.y(), hand.z(), 0.15D, 0.2D)
            .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.5F, 1.4F)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.35F, 1.7F));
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

  @ConfigDescription("Sneak and right-click air with a pick to exchange it for the best spare in your ender chest. Unbreakable Pact swaps a nearly broken pick automatically.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability a spare pickaxe needs left to be brought to your hand.", impact = "Higher values skip spares that are nearly worn out.")
    int minimumDurability = 16;

    public Config() {
      cooldownMillisByLevel = new long[]{120_000L, 60_000L, 30_000L};
    }
  }
}
