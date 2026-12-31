package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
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
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.crafting.CraftReceipt;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Stealth leading Crafting, third ability: an unseen hit on a mob wearing armor it spawned with can lift the cut of
 * that armor, its best material. Your next tool, weapon or armor craft that uses that material gives back part of it.
 * Armor a mob picked up is ignored, so gear handed to a mob cannot mint patterns. The pattern does not also roll
 * Masterwork, which has no hook for a second roll.
 */
public final class StolenPattern extends PairAbility<StolenPattern.Config> {
  private static final int LIFT_TICKS = 10;
  private static final int REFUND_FLY_TICKS = 8;
  private static final double TABLE_REACH = 0.8D;
  private static final double TABLE_HEIGHT = 0.9D;
  private static final DataKey<Boolean> LIFTED = DataKey.of(Id.adapt("stolen_pattern_lifted"), DataCodecs.BOOLEAN);
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  /** Armor prefixes, worst to best, and the material each pattern pays back; netherite was crafted from diamond gear. */
  private static final List<Map.Entry<String, Id>> CUTS = List.of(
      Map.entry("leather_", Id.minecraft("leather")),
      Map.entry("golden_", Id.minecraft("gold_ingot")),
      Map.entry("iron_", Id.minecraft("iron_ingot")),
      Map.entry("diamond_", Id.minecraft("diamond")),
      Map.entry("netherite_", Id.minecraft("diamond")));

  private final Map<UUID, Set<Id>> patterns = new ConcurrentHashMap<>();

  public StolenPattern(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("paper"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().savedByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !(combat.target() instanceof MobRef mob) || mob.data().has(LIFTED)) {
      return;
    }
    Cut cut = armorCut(mob);
    if (cut == null || !StealthKit.unseenBy(combat.attacker(), mob)) {
      return;
    }
    fire(combat.attacker(), mob, mob.location(), Mutations.farmed(combat.attacker(), mob), cut);
  }

  /** The best armor piece a mob spawned wearing and the material its pattern pays back. */
  private record Cut(Id piece, Id material) {
  }

  /** The best armor piece the mob spawned wearing, or null when it wears none. */
  private static @Nullable Cut armorCut(MobRef mob) {
    int best = -1;
    Id bestPiece = null;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = mob.equipment(slot);
      if (piece == null || piece.isEmpty() || mob.equipmentDropChance(slot) >= 1F) {
        continue;
      }
      String path = piece.type().path();
      for (int i = CUTS.size() - 1; i > best; i--) {
        if (piece.type().isMinecraft() && path.startsWith(CUTS.get(i).getKey())) {
          best = i;
          bestPiece = piece.type();
          break;
        }
      }
    }
    return best < 0 ? null : new Cut(bestPiece, CUTS.get(best).getValue());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    Set<Id> known = patterns.get(player.uuid());
    if (known == null || known.isEmpty() || e.currentItem() == null || !gear(e.currentItem()) || getActiveLevel(player) <= 0) {
      return;
    }
    SkillCrafting.afterCraft(e, receipt -> saveParts(player, receipt));
  }

  private static boolean gear(ItemRef result) {
    return ItemKinds.isTool(result) || ItemKinds.isRanged(result) || ItemKinds.isHelmet(result)
        || ItemKinds.isChestplate(result) || ItemKinds.isLeggings(result) || ItemKinds.isBoots(result);
  }

  private void saveParts(PlayerRef player, CraftReceipt receipt) {
    Set<Id> known = patterns.get(player.uuid());
    int level = getActiveLevel(player);
    if (known == null || level <= 0) {
      return;
    }
    for (Id material : known) {
      int used = 0;
      for (ItemRef part : receipt.click().matrix()) {
        if (part != null && material.equals(part.type())) {
          used++;
        }
      }
      if (used == 0) {
        continue;
      }
      int share = Math.max(1, (int) Math.round(used * byLevel(getConfig().savedByLevel, level)));
      int amount = 0;
      while (amount < share && receipt.claim(material)) {
        amount++;
      }
      if (amount == 0) {
        continue;
      }
      for (ItemRef left : player.inventory().addItem(AdaptApi.platform().host().items().create(material).copyWithAmount(amount))) {
        player.world().dropItem(player.location().position(), left);
      }
      known.remove(material);
      fx(player.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player).only(player)
          .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.2F, 1.18F);
      refunded(player, material, amount);
      return;
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    patterns.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Cut cut = context(Cut.class);
    Id material = cut == null ? null : cut.material();
    LivingRef mob = use.target();
    if (material == null || mob == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Set<Id> known = patterns.computeIfAbsent(use.player().uuid(), (UUID id) -> ConcurrentHashMap.newKeySet());
    if (!known.add(material)) {
      return Outcome.MISSED;
    }
    mob.data().set(LIFTED, true);
    fx(use.player().location(), FxPriority.TRAIL, FxKind.AESTHETIC, use.player()).only(use.player())
        .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.2F, 0.83F);
    lifted(use.player(), mob, cut.piece());
    return Outcome.INSTANT;
  }

  /** The thief alone sees a thin layer peel off the armor where they struck and drift toward them. */
  private void lifted(PlayerRef player, LivingRef mob, Id piece) {
    Loc at = FxAnchors.contact(mob, player.location());
    Vec3 toward = player.location().position().subtract(mob.location().position());
    Vec3 flat = new Vec3(toward.x(), 0D, toward.z());
    Vec3 direction = flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
    StealthFx.ownCue(this, player, new FxCue(StealthDeclarations.cue("pattern_lift"), FxArgs.builder()
            .vector("at", at.position()).id("armor", piece).vector("direction", direction).build()), LIFT_TICKS,
        () -> fx(at, FxPriority.TRAIL, FxKind.AESTHETIC, player).only(player)
            .particle(Particles.itemCrack(AdaptApi.platform().host().items().create(piece)), 2, 0D, 0D, 0D, 0.1D, 0.02D));
  }

  /** The refunded material flies back to the crafter from the table in front of them, with two forge sparks. */
  private void refunded(PlayerRef player, Id material, int amount) {
    Vec3 look = player.location().direction();
    Loc table = player.location().add(look.x() * TABLE_REACH, TABLE_HEIGHT, look.z() * TABLE_REACH);
    cue(table, FxCue.of(StealthDeclarations.cue("pattern_refund")), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.CRIT, 2, 0D, 0D, 0D, 0.1D, 0.05D));
    FlyInPort.current().fly(AdaptApi.platform().host().items().create(material).copyWithAmount(amount), table, player,
        new FlyInSpec(1, REFUND_FLY_TICKS, 0.4D, null));
  }

  @Override
  public void unregister() {
    patterns.clear();
    super.unregister();
  }

  @ConfigDescription("An unseen hit on a mob wearing armor can lift the cut of its armor, so your next gear craft of that material costs less.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an unseen hit lifts the pattern at levels 1, 2 and 3.", impact = "Higher values lift patterns more often.")
    double[] chanceByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of the patterned material given back on the next tool, weapon or armor craft at levels 1, 2 and 3, at least one.", impact = "Higher values save more materials.")
    double[] savedByLevel = {0.25D, 0.35D, 0.5D};
  }
}
