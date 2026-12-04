package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * Crafting leading Stealth, first ability: armor you craft is lined, and wearing enough of your own pieces, a mob that
 * is not looking your way does not notice you, as if you were sneaking past it with Silent Step.
 */
public final class FeltLining extends PairAbility<FeltLining.Config> {
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  public FeltLining(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("white_wool"));
    requires(StealthCore.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().piecesByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (e.result() != null && Armor.is(e.result()) && getActiveLevel(e.player()) > 0) {
      ItemRef lined = e.result().copy();
      Forging.stamp(lined, e.player());
      ItemVariants.apply(lined, ItemVariants.FELT_LINING);
      e.setResult(lined);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player) || player.isSneaking() || e.entity() instanceof PlayerRef) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || lined(player) < byLevel(getConfig().piecesByLevel, level) || facing(e, player)
        || !Parents.learned(player, StealthCore.ID)) {
      return;
    }
    if (fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  private static int lined(PlayerRef player) {
    int pieces = 0;
    for (EquipmentSlot slot : WORN) {
      pieces += Forging.craftedBy(player.inventory().armor(slot), player) ? 1 : 0;
    }
    return pieces;
  }

  /** Whether the mob looks toward the player. */
  private boolean facing(EntityTargetEvent e, PlayerRef player) {
    Vec3 toPlayer = player.location().position().subtract(e.entity().location().position());
    if (toPlayer.lengthSquared() < 1.0E-6D) {
      return true;
    }
    Vec3 look = e.entity().location().direction();
    return look.normalize().dot(toPlayer.normalize()) > getConfig().lookingAlignment;
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.INSTANT;
  }

  @ConfigDescription("Armor you craft is lined; wearing enough of your own pieces, mobs not looking your way do not notice you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Own crafted pieces needed at levels 1, 2 and 3.", impact = "Lower values need less of a set.")
    int[] piecesByLevel = {4, 3, 2};
    @ConfigDoc(value = "How squarely a mob must face you to still notice you, from -1 to 1.", impact = "Higher values let more mobs miss you.")
    double lookingAlignment = 0.3D;
  }
}
