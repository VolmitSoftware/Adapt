package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Crafting, first ability: each Masterwork piece you wear makes Armor-Up's plating thicker while you
 * sprint, and that extra plating lingers longer once you stop.
 */
public final class TailoredStride extends PairAbility<TailoredStride.Config> {
  private static final Id CUE_TAILOR = Id.adapt("agility/tailored_stride");
  private static final Id LAYER_GLOW = LayerLook.declare(Id.adapt("agility/masterwork_glow"), LayerLook.pips(0xC9A8FF));
  private static final String SLOT = "tailored-stride";
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private final Map<UUID, Long> sampledAt = playerState();
  private final Map<UUID, Boolean> tailored = playerState();

  public TailoredStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fasterPerPieceByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().lingerTicksPerPieceByLevel, level) * 50L, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSprinting() || player.vehicle() != null) {
      tailored.remove(player.uuid());
      return;
    }
    long now = AgilityMoves.now();
    if (now - sampledAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) < getConfig().sampleTicks) {
      return;
    }
    int level = getActiveLevel(player);
    double plating = AgilityMoves.armorUpArmor(player);
    int pieces = pieces(player);
    if (level <= 0 || plating <= 0D || pieces == 0) {
      return;
    }
    sampledAt.put(player.uuid(), now);
    double extra = plating * pieces * byLevel(getConfig().fasterPerPieceByLevel, level);
    long linger = getConfig().sampleTicks * 2L + (pieces * byLevel(getConfig().lingerTicksPerPieceByLevel, level));
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ARMOR, extra,
        AttributeOperation.ADD_VALUE, linger);
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(LAYER_GLOW).value(pieces).forTicks((int) linger));
    }
    if (tailored.put(player.uuid(), true) == null) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    cue(player, AgilityMoves.cue(CUE_TAILOR, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> MotionRigs.plating(this, player.location(), Id.minecraft("brown_wool"), false, 14, FxKind.AESTHETIC, player));
    return Outcome.INSTANT;
  }

  private static int pieces(PlayerRef player) {
    int pieces = 0;
    for (EquipmentSlot slot : ARMOR) {
      pieces += CraftingMasterwork.bonus(player.inventory().armor(slot)) == null ? 0 : 1;
    }
    return pieces;
  }

  @ConfigDescription("Each worn Masterwork piece thickens Armor-Up's plating and keeps it on longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra plating per Masterwork piece at levels 1, 2 and 3, as a share of Armor-Up's.", impact = "Higher values armor you faster.")
    double[] fasterPerPieceByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Ticks the extra plating lingers per Masterwork piece at levels 1, 2 and 3.", impact = "Higher values keep it on longer.")
    long[] lingerTicksPerPieceByLevel = {20L, 30L, 40L};
    @ConfigDoc(value = "Ticks between checks while you sprint.", impact = "Lower values follow the plating closer but cost more.")
    long sampleTicks = 10L;
  }
}
