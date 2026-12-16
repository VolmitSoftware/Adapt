package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Swords leading Crafting, first ability: a sword kill on a mob in armor can break one piece down into your inventory,
 * at Deconstruction's half return.
 */
public final class StripTheFallen extends PairAbility<StripTheFallen.Config> {
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  public StripTheFallen(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  // Resolve the worn piece before a loot collector can take the same drop.
  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    LivingRef victim = e.entity();
    if (killer == null || victim instanceof PlayerRef || getActiveLevel(killer) <= 0 || worn(victim).isEmpty()) {
      return;
    }
    fire(killer, null, victim.location(), Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (random.nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    LivingRef victim = e.entity();
    List<EquipmentSlot> worn = worn(victim);
    while (!worn.isEmpty()) {
      EquipmentSlot slot = worn.remove(random.nextInt(worn.size()));
      List<ItemRef> parts = salvage(victim.equipment(slot));
      if (parts.isEmpty()) {
        continue;
      }
      PlayerRef player = use.player();
      dropNoLonger(e.drops(), victim.equipment(slot).type());
      victim.setEquipment(slot, null);
      for (ItemRef part : parts) {
        FallenKills.give(player, part, victim.location().add(0, 1, 0));
      }
      cue(victim.location().add(0, 1, 0), new FxCue(SwordsPairCues.STRIP_THE_FALLEN, FxArgs.builder().vector("to", player.location().add(0, 1, 0).position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
          .particle(Particles.CRIT, 8, 0.3D, 0.4D, 0.3D, 0.1D, 0D));
      return Outcome.INSTANT;
    }
    return Outcome.MISSED;
  }

  /** Deconstruction's half return of the main ingredient of the first recipe that makes {@code piece}. */
  static List<ItemRef> salvage(ItemRef piece) {
    ItemRef plain = AdaptApi.platform().host().items().create(piece.type(), 1);
    for (RecipeView recipe : AdaptApi.platform().recipes().recipesFor(plain)) {
      List<ItemRef> parts = CraftingDeconstruction.getDeconstructionOfferings(plain, recipe);
      if (!parts.isEmpty()) {
        return parts;
      }
    }
    return List.of();
  }

  /** Takes the broken piece out of the body's drops so it is not salvaged and dropped both. */
  private static void dropNoLonger(List<ItemRef> drops, Id type) {
    for (int i = 0; i < drops.size(); i++) {
      if (drops.get(i) != null && type.equals(drops.get(i).type())) {
        drops.remove(i);
        return;
      }
    }
  }

  private static List<EquipmentSlot> worn(LivingRef victim) {
    List<EquipmentSlot> worn = new ArrayList<>();
    for (EquipmentSlot slot : ARMOR) {
      ItemRef item = victim.equipment(slot);
      if (item != null && !item.isEmpty() && victim.equipmentDropChance(slot) > 0F) {
        worn.add(slot);
      }
    }
    return worn;
  }

  @ConfigDescription("A sword kill on a mob in armor can break one piece down into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a sword kill on an armored mob breaks a piece down, at levels 1, 2 and 3.", impact = "Higher values salvage more often.")
    double[] chanceByLevel = {0.15D, 0.30D, 0.50D};
  }
}
