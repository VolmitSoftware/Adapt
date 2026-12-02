package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftInflatedPocketDimension;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Rift leading Enchanting, first ability: an enchanting table you use tops its lapis slot up from your ender chest
 * through Inflated Pocket Dimension, enough for the cheapest offer at level 1 and for any offer at level 3. Lapis the
 * table still holds when you close it comes back to your inventory, as it always does.
 */
public final class LapisRift extends PairAbility<LapisRift.Config> {
  private static final Id CUE = Id.adapt("rift/lapis_rift");

  private static final Id LAPIS = Id.minecraft("lapis_lazuli");
  private static final int LAPIS_SLOT = 1;

  public LapisRift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lapisByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareItemEnchantEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    RiftInflatedPocketDimension pocket = owned(RiftInflatedPocketDimension.ID, RiftInflatedPocketDimension.class);
    if (pocket == null || !pocket.isEnabled()
        || Mutations.level(pocket, (Adaptation<?> adaptation) -> adaptation.getActiveLevel(player)) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> fire(player, null, e.table().center(), false), 1L);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    InventoryRef table = player.openMenuInventory();
    if (table == null || table.size() <= LAPIS_SLOT) {
      return Outcome.MISSED;
    }
    ItemRef slot = table.item(LAPIS_SLOT);
    boolean empty = slot == null || slot.isEmpty();
    if (!empty && !LAPIS.equals(slot.type())) {
      return Outcome.MISSED;
    }
    int have = empty ? 0 : slot.amount();
    int need = byLevel(getConfig().lapisByLevel, use.level()) - have;
    int drawn = need <= 0 ? 0 : player.enderChest().removeItem(LAPIS, need);
    if (drawn <= 0) {
      return Outcome.MISSED;
    }
    table.setItem(LAPIS_SLOT, AdaptApi.platform().host().items().create(LAPIS, have + drawn));
    Loc tear = use.center().add(0D, 1.2D, 0D);
    if (FlyInPort.current().fly(AdaptApi.platform().host().items().create(LAPIS, drawn), tear, use.center(),
        RiftFidelity.TEAR_FLIGHT)) {
      RiftFidelity.tear(this, tear, player);
      return Outcome.INSTANT;
    }
    cue(use.center(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .burst(Particles.PORTAL, 10, 0.4D)
        .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.4F, 1.5F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An enchanting table you use tops its lapis up from your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lapis the table is topped up to at levels 1, 2 and 3.", impact = "Higher values pay for dearer offers; 3 covers every offer.")
    int[] lapisByLevel = {1, 2, 3};
  }
}
