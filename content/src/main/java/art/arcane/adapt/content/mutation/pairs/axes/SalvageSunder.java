package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.attribute.LegacyModifierKey;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Axes leading Crafting, first ability: every Sunder stack the axe lands plates the player in armor for a few seconds,
 * and an axe hit on a geared mob at the Sunder cap can knock a piece of its gear off, unmade into materials that go
 * straight into the player's inventory.
 */
public final class SalvageSunder extends PairAbility<SalvageSunder.Config> {
  private static final LegacyModifierKey PLATE = LegacyModifierKey.of(Id.of("adapt", "axes-salvage-sunder"));
  private static final EquipmentSlot[] GEAR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND};
  private static final long TICK_MILLIS = 50L;
  private final Map<UUID, Plate> plates = new ConcurrentHashMap<>();

  public SalvageSunder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    requires(SunderingCleave.ID);
    AxesKit.onShred(this, this::shredded);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().armorPerStackByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().armorCapByLevel, level)), 2);
    statLore(v, Format.pc(byLevel(getConfig().stripChanceByLevel, level), 0), 3);
  }

  private void shredded(PlayerRef attacker, LivingRef target, int before, int after, int cap, double armorRemoved) {
    int level = getActiveLevel(attacker);
    if (level > 0) {
      plate(attacker, target, level, Math.max(0, after - before));
    }
  }

  private void plate(PlayerRef player, LivingRef target, int level, int gained) {
    Plate old = plates.get(player.uuid());
    if (old == null && gained <= 0) {
      return;
    }
    double held = old == null ? 0D : old.armor();
    double next = Math.min(byLevel(getConfig().armorCapByLevel, level),
        held + gained * byLevel(getConfig().armorPerStackByLevel, level));
    if (!apply(player, next)) {
      return;
    }
    long generation = old == null ? 1L : old.generation() + 1L;
    plates.put(player.uuid(), new Plate(next, generation));
    AdaptApi.scheduler().runEntity(player, () -> fade(player, generation), getConfig().durationTicks,
        () -> plates.remove(player.uuid()));
    if (gained > 0) {
      show(player, target, next);
    }
  }

  private boolean apply(PlayerRef player, double armor) {
    return PLATE.setTransient(player, Attributes.ARMOR, armor, AttributeOperation.ADD_VALUE)
        && PLATE.setTransient(player, Attributes.ARMOR_TOUGHNESS, armor * getConfig().toughnessShare,
        AttributeOperation.ADD_VALUE);
  }

  private void fade(PlayerRef player, long generation) {
    Plate plate = plates.get(player.uuid());
    if (plate != null && plate.generation() == generation) {
      drop(player);
    }
  }

  private void drop(LivingRef holder) {
    plates.remove(holder.uuid());
    PLATE.remove(holder, Attributes.ARMOR);
    PLATE.remove(holder, Attributes.ARMOR_TOUGHNESS);
  }

  /** Flakes of the struck gear fly to the player and settle as a plating shimmer. */
  private void show(PlayerRef player, LivingRef target, double armor) {
    Vec3 from = target.location().position().add(0D, target.height() * 0.6D, 0D);
    Fx.cue(this, player, new FxCue(AxesDeclarations.CUE_SALVAGE_PLATE, FxArgs.builder().vector("from", from)
        .number("armor", armor).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.CRIT, 4, 0D, 1D, 0D, 0.3D, 0.02D)
        .sound(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.3F, 1.2F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (e.entity() instanceof PlayerRef player && plates.containsKey(player.uuid())) {
      drop(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    if (plates.containsKey(e.player().uuid())) {
      drop(e.player());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || hit.target() instanceof PlayerRef) {
      return;
    }
    PlayerRef player = hit.attacker();
    LivingRef target = hit.target();
    int cap = AxesKit.sunderCap(player);
    if (cap <= 0 || AxesKit.sunderStacks(player, target) < cap) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0) {
      plate(player, target, level, 0);
    }
    if (!worn(target).isEmpty()) {
      fire(player, target, target.location(), Mutations.farmed(player, target));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || target instanceof PlayerRef
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().stripChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<EquipmentSlot> worn = worn(target);
    if (worn.isEmpty()) {
      return Outcome.MISSED;
    }
    EquipmentSlot slot = worn.get(ThreadLocalRandom.current().nextInt(worn.size()));
    ItemRef piece = target.equipment(slot).copy();
    target.setEquipment(slot, AdaptApi.platform().host().items().empty());
    PlayerRef player = use.player();
    Loc at = target.location().add(0D, target.height() * 0.6D, 0D);
    List<ItemRef> parts = salvage(piece);
    for (ItemRef part : parts) {
      for (ItemRef left : player.inventory().addItem(part)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    Fx.cue(this, at, new FxCue(AxesDeclarations.CUE_SALVAGE_POP, FxArgs.builder()
        .vector("direction", AxeThrow.hitDirection(player, target)).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.CRIT, 10, 0.4D)
            .sound(Sounds.ITEM_SHIELD_BREAK, 0.7F, 0.8F));
    AxeFidelity.flyIn(parts, at, player);
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      if (plates.containsKey(player.uuid())) {
        drop(player);
      }
    }
    plates.clear();
    super.unregister();
  }

  private static List<ItemRef> salvage(ItemRef piece) {
    CraftingDeconstruction deconstruction = owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    List<ItemRef> parts = deconstruction == null || !deconstruction.isEnabled() ? List.of()
        : deconstruction.getDeconstructionOfferings(piece);
    return parts.isEmpty() ? List.of(piece) : parts;
  }

  private static List<EquipmentSlot> worn(LivingRef target) {
    List<EquipmentSlot> worn = new ArrayList<>(GEAR.length);
    for (EquipmentSlot slot : GEAR) {
      if (UnarmedDisarm.droppable(target, slot)) {
        worn.add(slot);
      }
    }
    return worn;
  }

  private record Plate(double armor, long generation) {
  }

  @ConfigDescription("Every Sunder stack the axe lands plates you in armor for a few seconds; capped hits knock gear off geared mobs and unmake it into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor points each Sunder stack lands adds to you, at levels 1, 2 and 3.", impact = "Higher values build armor faster while you shred.")
    double[] armorPerStackByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most armor points the plating can hold, at levels 1, 2 and 3.", impact = "Higher values raise the armor you can reach in a long fight.")
    double[] armorCapByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Armor toughness the plating adds, as a share of its armor points.", impact = "Higher values blunt big hits harder.")
    double toughnessShare = 0.5D;
    @ConfigDoc(value = "Ticks the plating lasts after the last Sunder stack or capped hit.", impact = "Higher values keep the armor longer between fights.")
    int durationTicks = 120;
    @ConfigDoc(value = "Chance a capped hit knocks one armor piece or the held weapon off a mob, at levels 1, 2 and 3.", impact = "Higher values strip geared mobs faster.")
    double[] stripChanceByLevel = {0.3D, 0.5D, 0.7D};
  }
}
