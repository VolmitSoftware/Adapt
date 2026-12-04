package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Blocking leading Enchanting, third ability: a Bulwark Bash knocks the struck mob's weapon enchantments down a level
 * for a while. Players' gear is never touched, so nothing can be lost when an item changes hands.
 */
public final class RuneBash extends ShieldAbility<RuneBash.Config> {
  public RuneBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().enchantmentsByLevel, level), 0), 2);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, EntityDamageByEntityEvent hit) {
    if (!(target instanceof PlayerRef) && !target.equipment(EquipmentSlot.MAIN_HAND).enchantments().isEmpty()) {
      fire(striker, target, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || target instanceof PlayerRef || !target.isValid()) {
      return Outcome.MISSED;
    }
    ItemRef weapon = target.equipment(EquipmentSlot.MAIN_HAND);
    List<Map.Entry<Id, Integer>> strongest = new ArrayList<>(weapon.enchantments().entrySet());
    strongest.sort(Map.Entry.<Id, Integer>comparingByValue().reversed());
    int count = Math.min(strongest.size(), byLevel(getConfig().enchantmentsByLevel, use.level()));
    if (count <= 0) {
      return Outcome.MISSED;
    }
    List<Map.Entry<Id, Integer>> dropped = strongest.subList(0, count);
    for (Map.Entry<Id, Integer> enchantment : dropped) {
      if (enchantment.getValue() <= 1) {
        weapon.removeEnchantment(enchantment.getKey());
      } else {
        weapon.setEnchantment(enchantment.getKey(), enchantment.getValue() - 1);
      }
    }
    target.setEquipment(EquipmentSlot.MAIN_HAND, weapon);
    List<Map.Entry<Id, Integer>> restore = List.copyOf(dropped);
    int ticks = byLevel(getConfig().ticksByLevel, use.level());
    AdaptApi.scheduler().runEntity(target, () -> {
      ItemRef held = target.equipment(EquipmentSlot.MAIN_HAND);
      if (held.isEmpty() || !held.type().equals(weapon.type())) {
        return;
      }
      for (Map.Entry<Id, Integer> enchantment : restore) {
        held.setEnchantment(enchantment.getKey(), Math.max(held.enchantmentLevel(enchantment.getKey()), enchantment.getValue()));
      }
      target.setEquipment(EquipmentSlot.MAIN_HAND, held);
    }, ticks);
    GuardFx.layer(target, LayerSpec.of(BlockingDeclarations.LAYER_RUNE_DIM).forTicks(ticks));
    GuardFx.cue(this, target.location().add(0, target.height() * 0.7D, 0), BlockingDeclarations.CUE_RUNE_KNOCK,
        GuardFx.args("count", count), FxPriority.COMBAT, use.player(), (FxEmitter emitter) -> emitter
            .particle(Particles.ENCHANT, 16, 0, 0.3D, 0.4D, 0.3D, 0.5D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.7F, 0.6F));
    return Outcome.lasting(target, ticks);
  }

  @ConfigDescription("A Bulwark Bash knocks the struck mob's weapon enchantments down a level for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the weapon stays weakened at levels 1, 2 and 3.", impact = "Higher values keep it weak longer.")
    int[] ticksByLevel = {200, 300, 400};
    @ConfigDoc(value = "Enchantments knocked down, strongest first, at levels 1, 2 and 3.", impact = "Higher values weaken more of the weapon.")
    int[] enchantmentsByLevel = {1, 1, 2};
  }
}
