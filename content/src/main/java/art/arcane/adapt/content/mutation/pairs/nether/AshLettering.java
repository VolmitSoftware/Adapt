package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Nether leading Enchanting, first ability: a mob that dies burning by your Magma Skin or Fire Aspect can leave the
 * best enchantment on its gear behind as a book.
 */
public final class AshLettering extends PairAbility<AshLettering.Config> {
  private static final List<EquipmentSlot> GEAR = List.of(EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND,
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

  public AshLettering(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || victim instanceof PlayerRef || !NetherKit.burning(victim)
        || getActiveLevel(killer) <= 0 || !kindled(killer) || best(victim, e.drops()) == null) {
      return;
    }
    fire(killer, victim, victim.location(), Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Map.Entry<Id, Integer> best = best(e.entity(), e.drops());
    if (best == null) {
      return Outcome.MISSED;
    }
    ItemRef book = NetherKit.item(Id.minecraft("enchanted_book"), 1);
    book.setStoredEnchantment(best.getKey(), best.getValue());
    e.drops().add(book);
    cue(e.entity().location().add(0D, 0.8D, 0D), new FxCue(NetherDeclarations.Cues.ASH_LETTERS, FxArgs.EMPTY),
        FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .burst(Particles.ENCHANT, 14, 0.5D)
        .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  /** Best enchantment on gear the mob keeps; a piece that also drops (such as gear it picked up) is never copied. */
  static Map.@Nullable Entry<Id, Integer> best(LivingRef victim, List<ItemRef> drops) {
    Map.Entry<Id, Integer> best = null;
    for (EquipmentSlot slot : GEAR) {
      ItemRef gear = victim.equipment(slot);
      if (gear == null || gear.isEmpty() || drops(gear, drops)) {
        continue;
      }
      for (Map.Entry<Id, Integer> enchantment : gear.enchantments().entrySet()) {
        if (best == null || enchantment.getValue() > best.getValue()) {
          best = enchantment;
        }
      }
    }
    return best;
  }

  private static boolean drops(ItemRef gear, List<ItemRef> drops) {
    for (ItemRef drop : drops) {
      if (drop != null && gear.isSimilar(drop)) {
        return true;
      }
    }
    return false;
  }

  private static boolean kindled(PlayerRef killer) {
    return NetherKit.burning(killer) || killer.inventory().mainHand().enchantmentLevel(KindledBlade.FIRE_ASPECT) > 0;
  }

  @ConfigDescription("Mobs you burn to death can leave the best enchantment on their gear as a book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a burning kill leaves a book, at levels 1, 2 and 3.", impact = "Higher values leave books more often.")
    double[] chanceByLevel = {0.3D, 0.5D, 0.7D};

    public Config() {
      cooldownMillisByLevel = new long[]{180_000L, 120_000L, 90_000L};
    }
  }
}
