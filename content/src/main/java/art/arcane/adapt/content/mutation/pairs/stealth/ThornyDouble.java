package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Stealth leading Enchanting, second ability: a mob striking your Shadow Decoy takes the Thorns on your armor, and from
 * level 2 the Fire Aspect on your weapon sets it burning.
 */
public final class ThornyDouble extends PairAbility<ThornyDouble.Config> {
  private static final Id THORNS = Id.minecraft("thorns");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET};

  public ThornyDouble(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cactus"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().thornsScaleByLevel, level), 1) + "x", 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    StealthKit.DecoyHit hit = StealthKit.decoyHit(e);
    if (hit == null || getActiveLevel(hit.owner()) <= 0) {
      return;
    }
    fire(hit.owner(), hit.attacker(), hit.decoy().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    LivingRef attacker = use.target();
    if (attacker == null || !canDamageTarget(owner, attacker)) {
      return Outcome.MISSED;
    }
    int thorns = 0;
    for (EquipmentSlot slot : ARMOR) {
      thorns += owner.inventory().armor(slot).enchantmentLevel(THORNS);
    }
    int fireAspect = use.level() >= getConfig().fireAspectFromLevel
        ? owner.inventory().mainHand().enchantmentLevel(FIRE_ASPECT) : 0;
    if (thorns <= 0 && fireAspect <= 0) {
      return Outcome.MISSED;
    }
    if (thorns > 0) {
      double damage = Math.min(getConfig().maxThornsDamage,
          thorns * getConfig().thornsDamagePerLevel * byLevel(getConfig().thornsScaleByLevel, use.level()));
      attacker.damage(damage, owner);
      cue(attacker.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("decoy_thorns")), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
          (FxEmitter fx) -> fx.burst(Particles.CRIT, 1, 0.08D));
    }
    if (fireAspect > 0) {
      attacker.setFireTicks(Math.max(attacker.fireTicks(), fireAspect * getConfig().fireTicksPerLevel));
      Loc struck = attacker.location().add(0, 1, 0);
      cue(struck, new FxCue(StealthDeclarations.cue("decoy_scorch"), FxArgs.builder()
              .vector("direction", attacker.eyeLocation().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
          (FxEmitter fx) -> fx.burst(Particles.SMOKE, 1, 0.09D));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A mob striking your decoy takes your armor's Thorns and your weapon's Fire Aspect.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times the Thorns damage is dealt at levels 1, 2 and 3.", impact = "Higher values punish hunters harder.")
    double[] thornsScaleByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Damage per Thorns level summed over your armor, before the level scale.", impact = "Higher values make Thorns hit harder.")
    double thornsDamagePerLevel = 1D;
    @ConfigDoc(value = "Most damage one decoy hit can reflect.", impact = "Caps stacked Thorns armor.")
    double maxThornsDamage = 12D;
    @ConfigDoc(value = "Level from which Fire Aspect on your weapon burns hunters.", impact = "Lower values unlock it sooner.")
    int fireAspectFromLevel = 2;
    @ConfigDoc(value = "Burn time per Fire Aspect level, in ticks.", impact = "Higher values burn hunters longer.")
    int fireTicksPerLevel = 80;

    public Config() {
      cooldownMillisByLevel = new long[]{500L, 500L, 500L};
    }
  }
}
