package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Pickaxes leading Blocking, third ability: while you hold 2 or more Stone Skin stacks, an axe hit that disables your
 * shield takes it out for less time.
 */
public final class StoneSteady extends PairAbility<StoneSteady.Config> {
  private static final Id SHIELD = Id.minecraft("shield");

  public StoneSteady(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("polished_deepslate"));
    requires(PickaxeSignals.STONE_SKIN);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().shorterTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !player.isBlocking() || !(e.damager() instanceof LivingRef attacker)
        || !ItemKinds.isAxe(attacker.equipment(EquipmentSlot.MAIN_HAND)) || getActiveLevel(player) <= 0
        || PickaxeSignals.stoneSkinStacks(player) < getConfig().minimumStacks) {
      return;
    }
    fire(player, attacker, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int shorter = byLevel(getConfig().shorterTicksByLevel, use.level());
    AdaptApi.scheduler().runEntity(player, () -> {
      int left = player.cooldownTicks(SHIELD);
      if (left > 0) {
        player.setCooldown(SHIELD, Math.max(1, left - shorter));
        cue(player, new FxCue(PickaxesDeclarations.CUE_SHIELD_DUST, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC,
            player, (FxEmitter fallback) -> {
            });
      }
    }, 1);
    return Outcome.INSTANT;
  }

  @ConfigDescription("With 2 or more Stone Skin stacks, an axe that disables your shield takes it out for less time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks taken off the shield cooldown at levels 1, 2 and 3.", impact = "Higher values get the shield back sooner.")
    int[] shorterTicksByLevel = {20, 40, 60};
    @ConfigDoc(value = "Stone Skin stacks needed.", impact = "Lower values steady the shield with less mining.")
    int minimumStacks = 2;
  }
}
