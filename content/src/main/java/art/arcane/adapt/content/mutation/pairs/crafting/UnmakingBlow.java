package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.item.ItemWear;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Axes, third ability: an axe blow on a creature at your full Sunder or Sundering Cleave shred tears
 * its best armor piece off for good and lands harder; a player's piece only loses durability.
 */
public final class UnmakingBlow extends PairAbility<UnmakingBlow.Config> {
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final Map<EquipmentSlot, Double> HEIGHTS = Map.of(EquipmentSlot.HEAD, 0.9D, EquipmentSlot.CHEST, 0.65D,
      EquipmentSlot.LEGS, 0.4D, EquipmentSlot.FEET, 0.1D);

  private final Map<UUID, Map<UUID, Long>> spacing = playerState();

  public UnmakingBlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().mobBonusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().playerBonusByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().playerWearShareByLevel, level), 0), 3);
    statLore(v, Format.duration(byLevel(getConfig().spacingMillisByLevel, level), 0), 4);
  }

  @Override
  public void unregister() {
    spacing.clear();
    super.unregister();
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || !TargetRules.harmable(this, hit.attacker(), hit.target()) || !fullyShredded(hit.attacker(), hit.target())) {
      return;
    }
    Long until = spacing.getOrDefault(hit.attacker().uuid(), Map.of()).get(hit.target().uuid());
    if (until != null && until > System.currentTimeMillis()) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false, new Blow(e, hit.target()));
  }

  /**
   * Whether {@code target} carries the attacker's full Sunder or full Sundering Cleave shred. Sunder's cap is read at
   * the level its own stacking uses, at least 1, since a mutated line lends it a level its marks do not use.
   */
  static boolean fullyShredded(PlayerRef attacker, LivingRef target) {
    AxeSunder sunder = owned(AxeSunder.ID, AxeSunder.class);
    if (sunder != null && Mutations.workingLevel(sunder, attacker) > 0
        && AxeSunder.stacks(target) >= sunder.getMaxStacks(Math.max(1, sunder.getActiveLevel(attacker)))) {
      return true;
    }
    SunderingCleave cleave = owned(SunderingCleave.ID, SunderingCleave.class);
    int cleaveLevel = cleave == null ? 0 : cleave.getActiveLevel(attacker);
    return cleaveLevel > 0 && cleave.stacks(attacker, target) >= cleave.getMaxStacks(cleaveLevel);
  }

  @Override
  public Outcome run(BlockUse use) {
    Blow blow = context(Blow.class);
    if (blow == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = blow.target();
    int level = use.level();
    long now = System.currentTimeMillis();
    Map<UUID, Long> struck = spacing.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    struck.values().removeIf((Long until) -> until <= now);
    if (struck.size() >= getConfig().maxTracked) {
      return Outcome.MISSED;
    }
    struck.put(target.uuid(), now + byLevel(getConfig().spacingMillisByLevel, level));
    boolean victim = target instanceof PlayerRef;
    double bonus = byLevel(victim ? getConfig().playerBonusByLevel : getConfig().mobBonusByLevel, level);
    blow.hit().setDamage(blow.hit().damage() + bonus);
    EquipmentSlot slot = TargetRules.isBoss(target) ? null : bestPiece(target);
    if (slot == null) {
      return Outcome.QUIET;
    }
    ItemRef piece = target.equipment(slot).copy();
    boolean dropped = false;
    if (target instanceof PlayerRef wearer) {
      ItemWear.damage(wearer, slot, Math.max(1, (int) Math.ceil(piece.maxDamage() * byLevel(getConfig().playerWearShareByLevel, level))));
    } else {
      float chance = target.equipmentDropChance(slot);
      target.setEquipment(slot, null);
      if (!Mutations.farmed(player, target) && ThreadLocalRandom.current().nextFloat() < chance) {
        target.world().dropItem(target.location().position().add(0D, target.height() * HEIGHTS.get(slot), 0D), piece);
        dropped = true;
      }
    }
    unmade(player, target, slot, piece, !victim, dropped);
    return Outcome.QUIET;
  }

  /** The worn piece with the most armor, or null when the target wears none. */
  private static @Nullable EquipmentSlot bestPiece(LivingRef target) {
    EquipmentSlot best = null;
    double most = 0D;
    for (EquipmentSlot slot : WORN) {
      ItemRef item = target.equipment(slot);
      double points = item == null || item.isEmpty() ? 0D : Armor.points(item, slot);
      if (points > most) {
        most = points;
        best = slot;
      }
    }
    return best;
  }

  private void unmade(PlayerRef player, LivingRef target, EquipmentSlot slot, ItemRef piece, boolean torn, boolean dropped) {
    double up = target.height() * HEIGHTS.get(slot);
    Vec3 away = target.location().position().subtract(player.location().position()).withY(0D);
    Vec3 heading = away.lengthSquared() <= 1.0E-6D ? new Vec3(0D, 0D, 1D) : away.normalize();
    Loc at = target.location().add(0D, up, 0D);
    FxArgs args = FxArgs.builder().id("item", piece.type()).vector("direction", heading).flag("torn", torn)
        .flag("dropped", dropped).build();
    cue(at, new FxCue(CraftingPairCues.UNMAKING_BLOW, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.itemCrack(piece), torn ? 14 : 8, 0, 0, 0, 0.2D, 0.06D)
            .sound(Sounds.ITEM_SHIELD_BREAK, 0.7F, torn ? 1.5F : 1.8F));
    GuardFx.packDrop(this, at, player, PackLook.FRAGMENT, SkillMaterial.CRAFTING_WARM_IRON, torn ? 3 : 2, 0.2D, heading,
        up, 8);
  }

  /** One axe blow on a fully shredded creature and that creature. */
  private record Blow(EntityDamageByEntityEvent hit, LivingRef target) {
  }

  @ConfigDescription("An axe blow on a creature at your full shred tears its best armor piece off for good and lands harder; players only lose durability.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added to the blow on a creature at levels 1, 2 and 3.", impact = "Higher values make the unmaking blow hit harder.")
    double[] mobBonusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Damage added to the blow on a player at levels 1, 2 and 3.", impact = "Higher values make the blow hit players harder.")
    double[] playerBonusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Share of a player's armor piece's maximum durability the blow takes at levels 1, 2 and 3.", impact = "Higher values wear player armor faster; it is never removed.")
    double[] playerWearShareByLevel = {0.08D, 0.12D, 0.16D};
    @ConfigDoc(value = "Milliseconds before the same target can be unmade again at levels 1, 2 and 3.", impact = "Higher values make the blow rarer on one target.")
    long[] spacingMillisByLevel = {6_000L, 5_000L, 4_000L};
    @ConfigDoc(value = "Most targets one player's spacing remembers at once.", impact = "Lower values bound memory in big fights.")
    int maxTracked = 256;
  }
}
