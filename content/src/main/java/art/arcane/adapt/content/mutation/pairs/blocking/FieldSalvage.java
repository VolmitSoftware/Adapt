package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Blocking leading Crafting, second ability: a parry against an armed mob strips one piece of its gear, the weapon
 * first, then its best armor. Gear it spawned with breaks down into a share of its materials for you; gear it picked up
 * drops at its feet unchanged, so nothing anyone owned is lost.
 */
public final class FieldSalvage extends ShieldAbility<FieldSalvage.Config> {
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD,
      EquipmentSlot.FEET);

  public FieldSalvage(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shears"), Hook.PARRY);
  }

  private record Strip(LivingRef target, EquipmentSlot slot, boolean farmed) {
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().salvageShareByLevel, level), 0), 1);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker == null || attacker instanceof PlayerRef || !attacker.isValid() || TargetRules.isBoss(attacker)
        || !TargetRules.harmable(this, defender, attacker)) {
      return;
    }
    EquipmentSlot slot = strippable(attacker);
    if (slot != null) {
      fire(defender, attacker, attacker.location(), Mutations.farmed(defender, attacker),
          new Strip(attacker, slot, Mutations.farmed(defender, attacker)));
    }
  }

  /** The weapon when it holds one it could drop, else the armor piece worth the most points, else null. */
  static @Nullable EquipmentSlot strippable(LivingRef mob) {
    if (droppable(mob, EquipmentSlot.MAIN_HAND)) {
      return EquipmentSlot.MAIN_HAND;
    }
    EquipmentSlot best = null;
    double bestPoints = -1D;
    for (EquipmentSlot slot : ARMOR) {
      double points = droppable(mob, slot) ? Armor.points(mob.equipment(slot), slot) : -1D;
      if (points > bestPoints) {
        best = slot;
        bestPoints = points;
      }
    }
    return best;
  }

  private static boolean droppable(LivingRef mob, EquipmentSlot slot) {
    return ItemKinds.isItem(mob.equipment(slot)) && mob.equipmentDropChance(slot) > 0F;
  }

  @Override
  public Outcome run(BlockUse use) {
    Strip strip = context(Strip.class);
    if (strip == null || !strip.target().isValid() || !droppable(strip.target(), strip.slot())) {
      return Outcome.MISSED;
    }
    LivingRef mob = strip.target();
    PlayerRef player = use.player();
    ItemRef piece = mob.equipment(strip.slot()).copy();
    boolean pickedUp = mob.equipmentDropChance(strip.slot()) >= getConfig().pickedUpDropChance;
    mob.setEquipment(strip.slot(), AdaptApi.platform().host().items().empty());
    Vec3 chest = mob.location().position().add(0D, mob.height() * 0.6D, 0D);
    int parts = 0;
    if (pickedUp) {
      mob.world().dropItemNaturally(mob.location().position(), piece);
      addStat(player, "blocking.field-salvage.knocked-loose", 1);
    } else if (!strip.farmed()) {
      for (ItemRef part : salvage(piece, byLevel(getConfig().salvageShareByLevel, use.level()))) {
        parts += part.amount();
        for (ItemRef spill : player.inventory().addItem(part)) {
          player.world().dropItemNaturally(player.location().position(), spill);
        }
      }
      addStat(player, "blocking.field-salvage.salvaged", 1);
    }
    GuardFx.cue(this, mob, BlockingDeclarations.CUE_FIELD_SALVAGE, FxArgs.builder().id("item", piece.type())
            .flag("dropped", pickedUp).integer("parts", parts).entity("owner", player.uuid()).build(),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
            .particle(Particles.itemCrack(piece), 10, 0D, mob.height() * 0.6D, 0D, 0.25D, 0.08D)
            .chord(Sounds.ENTITY_ITEM_BREAK, 0.8F, 1.0F, Id.minecraft("block.smithing_table.use"), 0.4F, 1.3F));
    return Outcome.QUIET;
  }

  /**
   * {@code share} of the main ingredient a plain {@code piece} is made from, the fraction rolled; empty when
   * Deconstruction is off or the item has no recipe. Deconstruction pays half of what one item took, so asking for two
   * gives the whole count.
   */
  static List<ItemRef> salvage(ItemRef piece, double share) {
    CraftingDeconstruction deconstruction = owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    if (deconstruction == null || !deconstruction.isEnabled()) {
      return List.of();
    }
    ItemRef plain = AdaptApi.platform().host().items().create(piece.type(), 1);
    plain.setAmount(2);
    List<ItemRef> parts = new ArrayList<>();
    for (ItemRef part : deconstruction.getDeconstructionOfferings(plain)) {
      double kept = part.amount() * Math.max(0D, Math.min(1D, share));
      int whole = (int) Math.floor(kept);
      int amount = whole + (ThreadLocalRandom.current().nextDouble() < kept - whole ? 1 : 0);
      if (amount > 0) {
        parts.add(part.copyWithAmount(amount));
      }
    }
    return parts;
  }

  @ConfigDescription("A parry against an armed mob strips its weapon or best armor; spawned gear breaks into materials for you, picked-up gear drops intact.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a stripped piece's materials you get at levels 1, 2 and 3.", impact = "Higher values pay more materials per parry.")
    double[] salvageShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Drop chance at or above which a mob's gear counts as picked up and drops intact.", impact = "Rarely needs changing; mobs that pick up items carry them at 2.")
    float pickedUpDropChance = 1F;
  }
}
