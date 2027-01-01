package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Crafting leading Rift, third ability: when Void Skin would save you with no ender pearl to spend, a worn Masterwork
 * piece pays instead with part of its bonus.
 */
public final class VoidStitchedArmor extends PairAbility<VoidStitchedArmor.Config> {
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD,
      EquipmentSlot.FEET);
  private final Map<UUID, EquipmentSlot> lent = playerState();

  public VoidStitchedArmor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("obsidian"));
    requires(RiftVoidSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().costByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void lend(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || player.health() - e.finalDamage() > 0D
        || player.inventory().contains(PEARL, 1) || getActiveLevel(player) <= 0) {
      return;
    }
    EquipmentSlot payer = payer(player);
    if (!Parents.learned(player, RiftVoidSkin.ID) || payer == null) {
      return;
    }
    if (player.inventory().addItem(AdaptApi.platform().host().items().create(PEARL, 1)).isEmpty()) {
      lent.put(player.uuid(), payer);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void settle(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    EquipmentSlot payer = lent.remove(player.uuid());
    if (payer == null) {
      return;
    }
    if (player.inventory().contains(PEARL, 1)) {
      player.inventory().removeItem(PEARL, 1);
      return;
    }
    fire(player, null, player.location(), false, payer);
  }

  @Override
  public Outcome run(BlockUse use) {
    EquipmentSlot slot = context(EquipmentSlot.class);
    if (slot == null || !pay(use.player(), slot, use.level())) {
      return Outcome.MISSED;
    }
    return Outcome.INSTANT;
  }

  /** Burns the level's share of the Masterwork bonus on the piece in {@code slot}; false when it has none. */
  boolean pay(PlayerRef player, EquipmentSlot slot, int level) {
    CraftingMasterwork masterwork = Forging.masterwork();
    ItemRef piece = player.inventory().armor(slot);
    CraftingMasterwork.Bonus bonus = piece == null ? null : CraftingMasterwork.bonus(piece);
    ItemRef stripped = bonus == null ? null : CraftingMasterwork.strip(piece);
    if (stripped == null || masterwork == null) {
      return false;
    }
    double left = bonus.durabilityShare() * (1D - byLevel(getConfig().costByLevel, level));
    ItemRef paid = masterwork.apply(stripped, new CraftingMasterwork.Bonus(left, bonus.edge()));
    player.inventory().setArmor(slot, paid == null ? stripped : paid);
    return true;
  }

  private static @Nullable EquipmentSlot payer(PlayerRef player) {
    for (EquipmentSlot slot : WORN) {
      ItemRef worn = player.inventory().armor(slot);
      if (worn != null && CraftingMasterwork.bonus(worn) != null) {
        return slot;
      }
    }
    return null;
  }

  @ConfigDescription("Void Skin can spend part of a worn Masterwork piece's bonus in place of an ender pearl.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the piece's Masterwork bonus a save burns at levels 1, 2 and 3.", impact = "Lower values keep more of the bonus per save.")
    double[] costByLevel = {0.3D, 0.2D, 0.1D};
  }
}
