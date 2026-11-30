package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherFireResist;
import art.arcane.adapt.content.adaptation.nether.NetherWitherResist;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Nether, first ability: gear upgraded to netherite at a smithing table likely rolls Masterwork, and
 * each Masterwork netherite piece you wear adds its own chance to shrug off wither and fire.
 */
public final class HellforgedSmithing extends PairAbility<HellforgedSmithing.Config> {
  private static final Id WITHER = Id.minecraft("wither");
  private static final Set<DamageCause> FIRE = Set.of(DamageCause.FIRE, DamageCause.FIRE_TICK, DamageCause.LAVA,
      DamageCause.HOT_FLOOR, DamageCause.CAMPFIRE);
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  public HellforgedSmithing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_ingot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().masterworkChanceByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().resistPerPieceByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareResultEvent e) {
    PlayerRef player = e.player();
    ItemRef result = e.result();
    if (e.kind() != InventoryKind.SMITHING || result == null || result.isEmpty() || !result.type().path().startsWith("netherite_")
        || Forging.isMasterwork(result) || e.inputs().size() < 2 || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef base = e.inputs().get(1);
    Random seeded = new Random(Objects.hash(player.uuid(), base.type(), base.damage(), base.enchantments(), base.lore()));
    if (seeded.nextDouble() >= byLevel(getConfig().masterworkChanceByLevel, getActiveLevel(player))) {
      return;
    }
    ItemRef forged = Forging.force(player, result, seeded.nextDouble());
    if (forged != result) {
      e.setResult(forged);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityPotionEffectEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !WITHER.equals(e.modifiedType())
        || (e.action() != EntityPotionEffectEvent.Action.ADDED && e.action() != EntityPotionEffectEvent.Action.CHANGED)
        || !Parents.learned(player, NetherWitherResist.ID)) {
      return;
    }
    if (resists(player)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !FIRE.contains(e.cause())
        || !Parents.learned(player, NetherFireResist.ID)) {
      return;
    }
    if (resists(player)) {
      e.setCancelled(true);
    }
  }

  /** A roll at each worn Masterwork netherite piece's share, through the engine so cooldown and cue apply. */
  private boolean resists(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return false;
    }
    int pieces = 0;
    for (EquipmentSlot slot : WORN) {
      ItemRef worn = player.inventory().armor(slot);
      if (worn != null && worn.type().path().startsWith("netherite_") && Forging.isMasterwork(worn)) {
        pieces++;
      }
    }
    return pieces > 0 && ThreadLocalRandom.current().nextDouble() < pieces * byLevel(getConfig().resistPerPieceByLevel, level)
        && fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.INSTANT;
  }

  @ConfigDescription("Gear upgraded to netherite at a smithing table likely rolls Masterwork, and Masterwork netherite pieces add to Wither and Fire Resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a netherite upgrade rolls Masterwork at levels 1, 2 and 3.", impact = "Higher values make hellforged gear Masterwork more often.")
    double[] masterworkChanceByLevel = {0.4D, 0.7D, 1D};
    @ConfigDoc(value = "Resist chance each worn Masterwork netherite piece adds at levels 1, 2 and 3.", impact = "Higher values shrug off wither and fire more often.")
    double[] resistPerPieceByLevel = {0.05D, 0.07D, 0.1D};
  }
}
