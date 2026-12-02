package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.sword.SwordsExecutionersEdge;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Taming leading Swords, first ability: your pets' bites carry Hamstring and Executioner's Edge, slowing fleeing
 * targets and hitting wounded ones harder, at a share of your own.
 */
public final class BladePack extends PairAbility<BladePack.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public BladePack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || getActiveLevel(owner) <= 0 || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    boolean hamstring = PetEvents.level(SwordsHamstring.ID, owner) > 0 && fleeing(victim);
    boolean execute = PetEvents.level(SwordsExecutionersEdge.ID, owner) > 0
        && victim.health() <= victim.maxHealth() * getConfig().executeHealthShare;
    if (hamstring || execute) {
      fire(owner, victim, victim.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef victim = use.target();
    if (e == null || victim == null) {
      return Outcome.MISSED;
    }
    double strength = byLevel(getConfig().strengthByLevel, use.level());
    PlayerRef owner = use.player();
    boolean landed = false;
    if (PetEvents.level(SwordsHamstring.ID, owner) > 0 && fleeing(victim)) {
      victim.addEffect(EffectInstance.of(SLOWNESS, Math.max(10, (int) Math.round(getConfig().hamstringTicks * strength)),
          getConfig().hamstringAmplifier));
      landed = true;
    }
    if (PetEvents.level(SwordsExecutionersEdge.ID, owner) > 0 && victim.health() <= victim.maxHealth() * getConfig().executeHealthShare) {
      e.setDamage(e.damage() * (1D + (getConfig().executeBonus * strength)));
      landed = true;
    }
    if (landed) {
      Vec3 bite = e.damager().location().direction();
      double yaw = Math.toDegrees(Math.atan2(-bite.x(), bite.z()));
      GuardFx.cue(this, victim.location().add(0, 0.5D, 0), TamingDeclarations.CUE_BLADE_STREAK, GuardFx.args("yaw", yaw),
          FxPriority.COMBAT, owner, (FxEmitter fx) -> fx.burst(Particles.CRIT, 4, 0.2D));
    }
    return landed ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean fleeing(LivingRef victim) {
    if (victim instanceof PlayerRef player && player.isSprinting()) {
      return true;
    }
    Vec3 velocity = victim.velocity();
    return Math.sqrt((velocity.x() * velocity.x()) + (velocity.z() * velocity.z())) >= getConfig().fleeSpeed;
  }

  @ConfigDescription("Your pets' bites slow fleeing targets and hit wounded ones harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Swords strength the bites carry at levels 1, 2 and 3.", impact = "Higher values make the bites slow longer and hit harder.")
    double[] strengthByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Slowness ticks a bite gives a fleeing target at the full share.", impact = "Higher values slow fleeing targets longer.")
    int hamstringTicks = 60;
    @ConfigDoc(value = "Amplifier of the bite's Slowness, 0 for Slowness I.", impact = "Higher values slow harder.")
    int hamstringAmplifier = 1;
    @ConfigDoc(value = "Horizontal speed in blocks per tick from which a target counts as fleeing.", impact = "Lower values slow more targets.")
    double fleeSpeed = 0.18D;
    @ConfigDoc(value = "Health share at or below which a target counts as wounded.", impact = "Higher values give the extra damage sooner.")
    double executeHealthShare = 0.3D;
    @ConfigDoc(value = "Extra bite damage on a wounded target at the full share. 0.4 is 40%.", impact = "Higher values make bites finish wounded targets faster.")
    double executeBonus = 0.4D;
  }
}
