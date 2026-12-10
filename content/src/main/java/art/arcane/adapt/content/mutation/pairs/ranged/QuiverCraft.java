package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.content.adaptation.crafting.CraftingBulkArtisan;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Crafting, first ability: drawing a bow with no arrows crafts a few from flint, sticks and feathers in
 * the inventory, more with Bulk Artisan.
 */
public final class QuiverCraft extends PairAbility<QuiverCraft.Config> {
  private static final Id FLINT = Id.minecraft("flint");
  private static final Id STICK = Id.minecraft("stick");
  private static final Id FEATHER = Id.minecraft("feather");
  private static final List<Id> AMMO = List.of(ArrowShots.ARROW, Id.minecraft("tipped_arrow"), Id.minecraft("spectral_arrow"));

  public QuiverCraft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fletching_table"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().arrowsByLevel, level), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.startsItemUse() || !ShotFilter.launcher(getConfig().launchers, e.item()) || getActiveLevel(player) <= 0
        || player.gameMode() == GameMode.CREATIVE || hasAmmo(player.inventory())) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    int wanted = byLevel(getConfig().arrowsByLevel, use.level());
    CraftingBulkArtisan bulk = PairAbility.owned(CraftingBulkArtisan.ID, CraftingBulkArtisan.class);
    if (bulk != null && bulk.isEnabled() && bulk.getActiveLevel(player) > 0) {
      wanted *= Math.max(1, getConfig().bulkArtisanMultiplier);
    }
    int perSet = Math.max(1, getConfig().arrowsPerSet);
    int sets = Math.min((wanted + perSet - 1) / perSet, Math.min(count(inventory, FLINT), Math.min(count(inventory, STICK),
        count(inventory, FEATHER))));
    if (sets <= 0) {
      return Outcome.MISSED;
    }
    inventory.removeItem(FLINT, sets);
    inventory.removeItem(STICK, sets);
    inventory.removeItem(FEATHER, sets);
    int arrows = Math.min(wanted, sets * perSet);
    Loc hand = player.eyeLocation();
    int side = 0;
    for (Id part : List.of(FLINT, STICK, FEATHER)) {
      double angle = Math.toRadians(player.location().yaw() + 90D * (side++ - 1));
      ArrowShots.flyTo(AdaptApi.platform().host().items().create(part, 1),
          hand.add(-Math.sin(angle) * 1.2D, -0.4D, Math.cos(angle) * 1.2D), hand);
    }
    for (ItemRef leftover : inventory.addItem(AdaptApi.platform().host().items().create(ArrowShots.ARROW, arrows))) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
    cue(player.location().add(0D, 1D, 0D), FxCue.of(RangedPairCues.QUIVER_CRAFT), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  private static boolean hasAmmo(PlayerInventoryRef inventory) {
    for (Id type : AMMO) {
      if (inventory.contains(type, 1) || ArrowShots.holds(inventory.offHand(), type)) {
        return true;
      }
    }
    return false;
  }

  private static int count(PlayerInventoryRef inventory, Id type) {
    int count = 0;
    for (ItemRef item : inventory.contents()) {
      if (ArrowShots.holds(item, type)) {
        count += item.amount();
      }
    }
    return count;
  }

  @ConfigDescription("Drawing a bow with no arrows crafts a few from flint, sticks and feathers, more with Bulk Artisan.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = "Arrows one empty draw crafts at levels 1, 2 and 3.", impact = "Higher values craft more arrows per draw.")
    int[] arrowsByLevel = {2, 4, 8};
    @ConfigDoc(value = "Arrows made from one flint, one stick and one feather.", impact = "Higher values spend fewer materials per arrow.")
    int arrowsPerSet = 4;
    @ConfigDoc(value = "How many times as many arrows a draw crafts while Bulk Artisan is learned.", impact = "Higher values make Bulk Artisan matter more.")
    int bulkArtisanMultiplier = 2;
  }
}
