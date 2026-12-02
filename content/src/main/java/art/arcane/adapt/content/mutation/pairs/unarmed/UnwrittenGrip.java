package art.arcane.adapt.content.mutation.pairs.unarmed;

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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;

/**
 * Unarmed leading Enchanting, third ability: at a high combo, your next punch lifts the best enchantment off the target's
 * weapon for a while.
 */
public final class UnwrittenGrip extends PairAbility<UnwrittenGrip.Config> {
  public UnwrittenGrip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || victim instanceof PlayerRef || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player)) {
      return;
    }
    if (UnarmedKit.stacks(player) >= byLevel(getConfig().stacksByLevel, getActiveLevel(player))) {
      fire(player, victim, victim.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    ItemRef weapon = victim == null ? null : victim.equipment(EquipmentSlot.MAIN_HAND);
    if (weapon == null || weapon.isEmpty() || weapon.enchantments().isEmpty()) {
      return Outcome.MISSED;
    }
    Id best = null;
    int bestLevel = 0;
    for (Map.Entry<Id, Integer> enchantment : weapon.enchantments().entrySet()) {
      if (enchantment.getValue() > bestLevel) {
        best = enchantment.getKey();
        bestLevel = enchantment.getValue();
      }
    }
    ItemRef plain = weapon.copy();
    plain.removeEnchantment(best);
    victim.setEquipment(EquipmentSlot.MAIN_HAND, plain);
    Id lifted = best;
    int liftedLevel = bestLevel;
    int ticks = byLevel(getConfig().ticksByLevel, use.level());
    AdaptApi.scheduler().runEntity(victim, () -> {
      ItemRef held = victim.equipment(EquipmentSlot.MAIN_HAND);
      if (victim.isValid() && held != null && held.type().equals(plain.type()) && held.enchantmentLevel(lifted) == 0) {
        ItemRef restored = held.copy();
        restored.setEnchantment(lifted, liftedLevel);
        victim.setEquipment(EquipmentSlot.MAIN_HAND, restored);
      }
    }, ticks);
    UnarmedFx.cue(this, use.player(), UnarmedDeclarations.cue("grip_glyph"), FxArgs.builder().integer("ticks", ticks)
        .entity("weapon", victim.uuid()).build(), use.player(), (FxEmitter fx) -> {
        });
    Loc grip = victim.location().add(0D, 1D, 0D);
    cue(grip, new FxCue(UnarmedDeclarations.cue("unwritten"), UnarmedFx.offset(FxArgs.builder(), grip,
        use.player().location().add(0D, 1.2D, 0D)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 14, 0.3D, 0.4D, 0.3D, 0.6D, 0D));
    return Outcome.lasting(victim, ticks);
  }

  @ConfigDescription("At a high combo, your next punch lifts the best enchantment off the target's weapon for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Combo stacks needed at levels 1, 2 and 3.", impact = "Lower values strip sooner in a chain.")
    int[] stacksByLevel = {5, 4, 3};
    @ConfigDoc(value = "Ticks the enchantment stays off at levels 1, 2 and 3.", impact = "Higher values keep the weapon plain longer.")
    int[] ticksByLevel = {160, 200, 240};

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 10_000L, 12_000L};
    }
  }
}
