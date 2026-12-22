package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherFireResist;
import art.arcane.adapt.content.adaptation.nether.NetherWitherResist;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
  private static final Map<EquipmentSlot, Double> HEIGHTS = Map.of(EquipmentSlot.HEAD, 0.9D, EquipmentSlot.CHEST, 0.65D,
      EquipmentSlot.LEGS, 0.4D, EquipmentSlot.FEET, 0.08D);
  /** At most one band a second shows while fire keeps being turned; the resist itself is not limited. */
  private static final long SHOW_EVERY_MILLIS = 1_000L;
  private static final Id SMITHING = Id.minecraft("block.smithing_table.use");
  private static final Id QUENCH = Id.minecraft("block.lava.extinguish");
  private static final Id SOUL_TAP = Id.minecraft("block.soul_soil.hit");
  private final Map<UUID, Long> shown = new ConcurrentHashMap<>();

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
    if (resists(player, true)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !FIRE.contains(e.cause())
        || !Parents.learned(player, NetherFireResist.ID)) {
      return;
    }
    if (resists(player, false)) {
      e.setCancelled(true);
    }
  }

  /** Taking a Masterwork netherite result off the smithing table: the strike and the quench, heard over the screen. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    ItemRef taken = e.currentItem();
    PlayerRef player = e.player();
    if (e.viewKind() != InventoryKind.SMITHING || e.slotKind() != SlotKind.RESULT || taken == null || taken.isEmpty()
        || !taken.type().path().startsWith("netherite_") || !Forging.isMasterwork(taken) || getActiveLevel(player) <= 0) {
      return;
    }
    cue(player, FxCue.of(CraftingPairCues.HELLFORGED_TAKE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.chord(SMITHING, 0.6F, 0.9F, QUENCH, 0.3F, 1.4F));
  }

  /** A roll at each worn Masterwork netherite piece's share, through the engine so cooldown and cue apply. */
  private boolean resists(PlayerRef player, boolean wither) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return false;
    }
    List<EquipmentSlot> pieces = new ArrayList<>();
    for (EquipmentSlot slot : WORN) {
      ItemRef worn = player.inventory().armor(slot);
      if (worn != null && worn.type().path().startsWith("netherite_") && Forging.isMasterwork(worn)) {
        pieces.add(slot);
      }
    }
    if (pieces.isEmpty() || ThreadLocalRandom.current().nextDouble() >= pieces.size() * byLevel(getConfig().resistPerPieceByLevel, level)) {
      return false;
    }
    EquipmentSlot shown = pieces.get(ThreadLocalRandom.current().nextInt(pieces.size()));
    return fire(player, null, player.location(), false, new Shrug(shown, wither));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Shrug shrug = context(Shrug.class);
    long now = AdaptApi.clock().millis();
    Long last = shown.get(player.uuid());
    if (shrug == null || last != null && now - last < SHOW_EVERY_MILLIS) {
      return Outcome.QUIET;
    }
    shown.put(player.uuid(), now);
    double height = HEIGHTS.get(shrug.slot());
    FxAttach band = Fx.attach(this, player, new FxCue(CraftingPairCues.HELLFORGED_SHRUG,
        FxArgs.builder().number("height", height).flag("wither", shrug.wither()).build()), FxKind.AESTHETIC, player);
    if (band.active()) {
      AdaptApi.scheduler().runEntity(player, band::end, 10L);
    } else {
      FxEmitter fx = Fx.now(this, player.location().add(0D, player.height() * height, 0D), FxPriority.AMBIENT,
          FxKind.AESTHETIC, player);
      if (shrug.wither()) {
        fx.particle(Particles.dust(SkillMaterial.NETHER_CRUST, 0.7F), 2, 0, 0, 0, 0.2D, 0D).sound(SOUL_TAP, 0.35F, 1.1F);
      } else {
        fx.particle(Particles.SMALL_FLAME, 3, 0, 0, 0, 0.2D, 0.05D).sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.25F, 1.4F);
      }
    }
    return Outcome.INSTANT;
  }

  /** Hellforged's own band and hiss are the feedback, so the shared pair voice stays quiet. */
  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    shown.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shown.remove(e.player().uuid());
  }

  /** The worn piece that turned the harm, and whether the harm was wither rather than fire. */
  private record Shrug(EquipmentSlot slot, boolean wither) {
  }

  @ConfigDescription("Gear upgraded to netherite at a smithing table likely rolls Masterwork, and Masterwork netherite pieces add to Wither and Fire Resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a netherite upgrade rolls Masterwork at levels 1, 2 and 3.", impact = "Higher values make hellforged gear Masterwork more often.")
    double[] masterworkChanceByLevel = {0.75D, 0.9D, 1D};
    @ConfigDoc(value = "Resist chance each worn Masterwork netherite piece adds at levels 1, 2 and 3.", impact = "Higher values shrug off wither and fire more often.")
    double[] resistPerPieceByLevel = {0.05D, 0.07D, 0.1D};
  }
}
