package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Taming leading Agility, third ability: when one of your pets lands a kill you surge after the pack, with a burst of
 * Wind Up's speed and a dash forward along your view.
 */
public final class KillRush extends PairAbility<KillRush.Config> {
  private static final Id SPEED = Id.minecraft("speed");

  public KillRush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedAmplifierByLevel, level) + 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().speedTicksByLevel, level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0) {
      fire(owner, null, owner.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    player.addEffect(EffectInstance.of(SPEED, byLevel(getConfig().speedTicksByLevel, level),
        byLevel(getConfig().speedAmplifierByLevel, level)).withParticles(false));
    Vec3 look = player.location().direction();
    Vec3 flat = look.withY(0);
    if (GuardFx.fire(player, TamingDeclarations.KERNEL_RUSH, level)) {
      flat = Vec3.ZERO;
    }
    if (flat.lengthSquared() > 1.0E-4D) {
      Vec3 dash = flat.normalize().multiply(getConfig().dashStrength);
      player.setVelocity(player.velocity().add(dash.withY(getConfig().dashLift)));
    }
    cue(player.location(), new FxCue(TamingDeclarations.CUE_KILL_RUSH,
            FxArgs.builder().vector("direction", player.location().direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.CLOUD, 8, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A pet's kill gives you Speed and a dash forward.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed amplifier at levels 1, 2 and 3, 0 for Speed I.", impact = "Higher values run faster after a pet's kill.")
    int[] speedAmplifierByLevel = {0, 1, 1};
    @ConfigDoc(value = "Speed duration at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the speed longer.")
    int[] speedTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Forward push of the dash.", impact = "Higher values dash farther.")
    double dashStrength = 0.9D;
    @ConfigDoc(value = "Upward lift of the dash.", impact = "Higher values hop higher.")
    double dashLift = 0.2D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
