package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Pickaxes leading Stealth, second ability: a sneaking pickaxe hit on a mob that has not noticed you lands as an
 * Assassinate strike, and its point goes through some of the target's armor.
 */
public final class CaveAmbush extends PairAbility<CaveAmbush.Config> {
  private static final Id ASSASSINATE = Id.adapt("stealth/assassinate");

  public CaveAmbush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_pickaxe"));
    requires(ASSASSINATE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().armorIgnoredByLevel, level), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !player.isSneaking()
        || !(e.entity() instanceof MobRef mob) || mob.target() == player
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || PickaxeSignals.active(ASSASSINATE, player) == null) {
      return;
    }
    fire(player, mob, mob.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || use.target() == null) {
      return Outcome.MISSED;
    }
    double pierce = Math.min(getConfig().maxPierceShare,
        byLevel(getConfig().armorIgnoredByLevel, use.level()) * getConfig().reductionPerArmor);
    e.setDamage(e.damage() * getConfig().strikeMultiplier * (1D + pierce));
    cue(use.target().location().add(0, 1, 0),
        new FxCue(PickaxesDeclarations.CUE_PICK_POINT,
        FxArgs.builder().vector("direction", use.player().location().direction()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.CRIT, 10, 0, 0.3D, 0, 0.3D, 0.2D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.6F, 0.7F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A sneaking pickaxe hit on a mob that has not noticed you lands as an armor-piercing Assassinate strike.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor points the point goes through at levels 1, 2 and 3.", impact = "Higher values hit armored mobs harder.")
    int[] armorIgnoredByLevel = {3, 5, 7};
    @ConfigDoc(value = "Damage multiplier of the ambush strike.", impact = "Higher values make the opening hit stronger.")
    double strikeMultiplier = 1.5D;
    @ConfigDoc(value = "Share of damage one armor point would have stopped, given back by the pierce.", impact = "Higher values make each ignored point count for more.")
    double reductionPerArmor = 0.04D;
    @ConfigDoc(value = "Largest share the pierce can add.", impact = "Higher values allow bigger pierce bonuses.")
    double maxPierceShare = 0.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 3_000L, 3_000L};
    }
  }
}
