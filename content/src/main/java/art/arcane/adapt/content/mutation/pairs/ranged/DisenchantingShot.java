package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Ranged leading Enchanting, first ability: a bow kill on a mob wearing enchanted gear can knock one of its
 * enchantments loose as a book, as Arcane Siphon does, and far more often from 20 blocks or more. Abilities pay no
 * XP, so the range bonus raises the book chance.
 */
public final class DisenchantingShot extends PairAbility<DisenchantingShot.Config> {
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");
  private static final List<EquipmentSlot> GEAR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND);

  public DisenchantingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("grindstone"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bookChanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeMultiplierByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || victim instanceof PlayerRef || ArrowShots.owner(e.directDamager(), getConfig().projectiles) == null
        || !killer.uuid().equals(ArrowShots.owner(e.directDamager(), getConfig().projectiles).uuid()) || getActiveLevel(killer) <= 0
        || enchantments(victim).isEmpty()) {
      return;
    }
    fire(killer, victim, victim.location(), Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    LivingRef victim = e.entity();
    double chance = byLevel(getConfig().bookChanceByLevel, use.level());
    double range = getConfig().longRange;
    if (victim.world().uid().equals(use.player().world().uid())
        && victim.location().distanceSquared(use.player().location()) >= range * range) {
      chance *= byLevel(getConfig().rangeMultiplierByLevel, use.level());
    }
    if (ThreadLocalRandom.current().nextDouble() >= chance) {
      return Outcome.MISSED;
    }
    List<Map.Entry<Id, Integer>> pool = new ArrayList<>(enchantments(victim).entrySet());
    Map.Entry<Id, Integer> picked = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    ItemRef book = AdaptApi.platform().host().items().create(ENCHANTED_BOOK);
    int max = AdaptApi.platform().host().registries().enchantmentMaxLevel(picked.getKey());
    book.setStoredEnchantment(picked.getKey(), Math.max(1, max > 0 ? Math.min(picked.getValue(), max) : picked.getValue()));
    e.drops().add(book);
    cue(victim.location().add(0D, 1D, 0D), FxCue.of(RangedFidelity.CUE_DISENCHANTING_SHOT), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.ENCHANT, 16, 0.5D));
    return Outcome.INSTANT;
  }

  private static Map<Id, Integer> enchantments(LivingRef victim) {
    Map<Id, Integer> pool = new HashMap<>();
    for (EquipmentSlot slot : GEAR) {
      ItemRef item = victim.equipment(slot);
      if (item != null && !item.isEmpty()) {
        for (Map.Entry<Id, Integer> entry : item.enchantments().entrySet()) {
          pool.merge(entry.getKey(), entry.getValue(), Math::max);
        }
      }
    }
    return pool;
  }

  @ConfigDescription("A bow kill on a mob wearing enchanted gear can knock an enchantment loose as a book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Chance a bow kill drops a book at levels 1, 2 and 3.", impact = "Higher values drop more books.")
    double[] bookChanceByLevel = {0.3D, 0.45D, 0.65D};
    @ConfigDoc(value = "How many times the book chance a long range kill gets at levels 1, 2 and 3.", impact = "Higher values reward long shots more.")
    double[] rangeMultiplierByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Blocks from the mob from which a kill counts as long range.", impact = "Lower values give the range bonus to closer kills.")
    double longRange = 20D;
  }
}
