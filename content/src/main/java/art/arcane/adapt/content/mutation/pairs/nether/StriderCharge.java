package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaRetort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Nether leading Kinetics, third ability: spear hits from a strider's back carry its speed as Mounted Shock does, and
 * add fire damage.
 */
public final class StriderCharge extends PairAbility<StriderCharge.Config> {
  public StriderCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trident"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().fireDamageByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isSpear);
    if (hit == null) {
      return;
    }
    LivingRef strider = NetherKit.strider(hit.attacker());
    if (strider != null) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    LivingRef strider = NetherKit.strider(use.player());
    if (e == null || target == null || strider == null) {
      return Outcome.MISSED;
    }
    double speed = Math.min(getConfig().maxSpeedShare, strider.velocity().withY(0D).length() / getConfig().fullSpeed);
    e.setDamage((e.damage() * (1D + (speed * getConfig().speedDamageShare))) + byLevel(getConfig().fireDamageByLevel, use.level()));
    NetherMagmaRetort.burn(target, getConfig().burnTicks);
    cue(target.location().add(0D, 1D, 0D), new FxCue(NetherDeclarations.Cues.STRIDER_CHARGE, FxArgs.builder()
            .number("speed", speed).entity("rider", use.player().uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        use.player(), (FxEmitter fx) -> fx.burst(Particles.FLAME, 8, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Spear hits from a strider's back carry its speed and add fire damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fire damage added to each hit, at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] fireDamageByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Strider speed in blocks per tick that counts as full speed.", impact = "Lower values reach the full speed bonus sooner.")
    double fullSpeed = 0.3D;
    @ConfigDoc(value = "Damage added at full strider speed, as a share of the hit.", impact = "Higher values reward fast charges more.")
    double speedDamageShare = 0.5D;
    @ConfigDoc(value = "Most of full speed counted, so a launched strider cannot multiply a hit without limit.", impact = "Higher values allow bigger charge hits.")
    double maxSpeedShare = 1.5D;
    @ConfigDoc(value = "How long a struck target burns, in ticks.", impact = "Higher values burn longer.")
    int burnTicks = 40;
  }
}
