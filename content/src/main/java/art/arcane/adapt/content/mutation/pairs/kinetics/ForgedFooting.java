package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Crafting, third ability: armor you crafted yourself adds knockback resistance with a mace or spear held. */
public final class ForgedFooting extends PairAbility<ForgedFooting.Config> {
  private static final Id LAYER_MARK = LayerLook.declare(Id.adapt("kinetics/makers_mark"), LayerLook.pips(0xE8C15A));
  private static final Id CUE_MARK = Id.adapt("kinetics/makers_mark");
  static final DataKey<UUID> FORGED_BY = DataKey.adapt("kinetics_forged_by", DataCodecs.UUID_STRING);
  private static final String SLOT = "forged-footing";
  private static final int CHECK_TICKS = 10;
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
  private final Map<UUID, Double> applied = playerState();

  public ForgedFooting(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fletching_table"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perPieceByLevel, level), 0), 1);
  }

  /** Marks the result before it is taken; the stack ItemCraftedEvent reports is a copy of what the player receives. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(CraftItemEvent e) {
    ItemRef result = e.currentItem();
    if (!isArmor(result) || getActiveLevel(e.player()) <= 0) {
      return;
    }
    ItemRef forged = result.copy();
    forged.data().set(FORGED_BY, e.player().uuid());
    e.setCurrentItem(forged);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (p.ticksLived() % CHECK_TICKS != 0) {
      return;
    }
    int level = getActiveLevel(p);
    double value = level > 0 && KineticsKit.holdsMaceOrSpear(p) ? forged(p) * byLevel(getConfig().perPieceByLevel, level) : 0D;
    Double current = applied.get(p.uuid());
    if (value > 0D && (current == null || Math.abs(current - value) > 1.0E-9D)) {
      fire(p, null, p.location(), false, value);
    } else if (value <= 0D && applied.remove(p.uuid()) != null) {
      AdaptAttributeService.get().remove(p, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE);
      LayerPort.current().hide(p, LAYER_MARK);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    applied.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Double value = context(Double.class);
    PlayerRef p = use.player();
    if (value == null || !p.hasAttribute(Attributes.KNOCKBACK_RESISTANCE)) {
      return Outcome.MISSED;
    }
    Double before = applied.put(p.uuid(), value);
    if (LayerPort.current().available()) {
      LayerPort.current().show(p, LayerSpec.of(LAYER_MARK).value(forged(p)));
      if (before == null) {
        cue(p, KineticsKit.cue(CUE_MARK, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
      }
    }
    AdaptAttributeService.get().apply(p, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE, value,
        AttributeOperation.ADD_VALUE);
    return Outcome.INSTANT;
  }

  private static int forged(PlayerRef p) {
    int pieces = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = p.inventory().armor(slot);
      if (piece != null && !piece.isEmpty() && p.uuid().equals(piece.data().get(FORGED_BY))) {
        pieces++;
      }
    }
    return pieces;
  }

  private static boolean isArmor(ItemRef item) {
    String path = item == null || item.isEmpty() ? "" : item.type().path();
    return path.endsWith("_helmet") || path.endsWith("_chestplate") || path.endsWith("_leggings") || path.endsWith("_boots");
  }

  @ConfigDescription("Armor you crafted yourself steadies you with a mace or spear: knockback resistance for each piece worn.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Knockback resistance per crafted piece worn at levels 1, 2 and 3.", impact = "Higher values steady a full crafted set more.")
    double[] perPieceByLevel = {0.04D, 0.06D, 0.08D};
  }
}
