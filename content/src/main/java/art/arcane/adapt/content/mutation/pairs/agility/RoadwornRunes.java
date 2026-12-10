package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.AgilityDeclarations;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Enchanting, first ability: sprinting with Slipstream charges your enchanted boots by the block, and a
 * full charge raises one boot enchantment a level past its normal cap.
 */
public final class RoadwornRunes extends PairAbility<RoadwornRunes.Config> {
  private static final Id CUE_ETCH = Id.adapt("agility/rune_etch");
  private static final Id LAYER_RUNES = LayerLook.declare(Id.adapt("agility/boot_runes"), LayerLook.item(LayerLook.Anchor.FEET));
  private static final DataKey<Double> CHARGE = DataKey.adapt("agility_roadworn_charge", DataCodecs.DOUBLE);
  private static final Map<Id, Integer> CAPS = caps();
  private final Map<UUID, Double> pending = playerState();

  public RoadwornRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
    requires(Slipstream.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksPerLevelByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().levelsPastCapByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Loc from = e.from();
    Loc to = e.to();
    if (!player.isSprinting() || player.vehicle() != null || to == null || !from.sameWorld(to)
        || getActiveLevel(player) <= 0
        || AgilityMoves.level(AgilityMoves.slipstream(), player) <= 0) {
      return;
    }
    ItemRef boots = player.inventory().armor(EquipmentSlot.FEET);
    if (boots == null || boots.isEmpty()
        || raisable(boots, byLevel(getConfig().levelsPastCapByLevel, getActiveLevel(player))) == null) {
      return;
    }
    double dx = to.x() - from.x();
    double dz = to.z() - from.z();
    double step = Math.min(getConfig().maxStepBlocks, Math.sqrt((dx * dx) + (dz * dz)));
    double held = pending.merge(player.uuid(), step, Double::sum);
    if (held < getConfig().flushBlocks) {
      return;
    }
    pending.remove(player.uuid());
    double full = byLevel(getConfig().blocksPerLevelByLevel, getActiveLevel(player));
    double charge = charge(boots) + held;
    store(boots, charge, full);
    player.inventory().setArmor(EquipmentSlot.FEET, boots);
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(LAYER_RUNES).item(boots)
          .value((int) Math.round(100D * Math.min(1D, charge / Math.max(1D, full)))));
    }
    if (charge >= full) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef boots = player.inventory().armor(EquipmentSlot.FEET);
    if (boots == null || boots.isEmpty()) {
      return Outcome.MISSED;
    }
    Id raised = raisable(boots, byLevel(getConfig().levelsPastCapByLevel, use.level()));
    if (raised == null) {
      return Outcome.MISSED;
    }
    boots.setEnchantment(raised, boots.enchantmentLevel(raised) + 1);
    store(boots, 0D, byLevel(getConfig().blocksPerLevelByLevel, use.level()));
    player.inventory().setArmor(EquipmentSlot.FEET, boots);
    cue(player.location(), AgilityMoves.cue(CUE_ETCH, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      Looks.gatherRig(this, player.location(), 0.8D, 1.6D, 14, Rgb.of(0xB07CFF), FxKind.AESTHETIC, player);
      fx.sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.2F);
    });
    return Outcome.INSTANT;
  }

  /** Blocks charged on the boots: the registered road charge where the game has it, the item data otherwise. */
  private static double charge(ItemRef boots) {
    if (Declarations.registered()) {
      return AgilityDeclarations.ROAD_CHARGE.read(boots).map(AgilityDeclarations.RoadCharge::blocks).orElse(0D);
    }
    return boots.data().getOrDefault(CHARGE, 0D);
  }

  private static void store(ItemRef boots, double charge, double full) {
    if (Declarations.registered()) {
      AgilityDeclarations.ROAD_CHARGE.write(boots, new AgilityDeclarations.RoadCharge(charge, full));
      return;
    }
    boots.data().set(CHARGE, charge);
  }

  /** The first boot enchantment on the boots still below its cap plus {@code past}, or null. */
  private static @Nullable Id raisable(ItemRef boots, int past) {
    for (Map.Entry<Id, Integer> cap : CAPS.entrySet()) {
      int level = boots.enchantmentLevel(cap.getKey());
      if (level > 0 && level < cap.getValue() + past) {
        return cap.getKey();
      }
    }
    return null;
  }

  private static Map<Id, Integer> caps() {
    Map<Id, Integer> caps = new LinkedHashMap<>();
    caps.put(Id.minecraft("feather_falling"), 4);
    caps.put(Id.minecraft("depth_strider"), 3);
    caps.put(Id.minecraft("soul_speed"), 3);
    caps.put(Id.minecraft("swift_sneak"), 3);
    return Collections.unmodifiableMap(caps);
  }

  @ConfigDescription("Sprinting charges enchanted boots, and a full charge raises a boot enchantment past its cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of sprinting a full charge takes at levels 1, 2 and 3.", impact = "Lower values raise boots sooner.")
    double[] blocksPerLevelByLevel = {4000D, 3000D, 2000D};
    @ConfigDoc(value = "Levels a boot enchantment can rise past its cap at levels 1, 2 and 3.", impact = "Higher values allow stronger boots.")
    int[] levelsPastCapByLevel = {1, 1, 2};
    @ConfigDoc(value = "Blocks gathered before they are written onto the boots.", impact = "Higher values write less often.")
    double flushBlocks = 32D;
    @ConfigDoc(value = "Most blocks one move counts, so a teleport does not charge the boots.", impact = "Higher values count faster movement.")
    double maxStepBlocks = 2D;
  }
}
