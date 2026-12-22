package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Unarmed leading Stealth, third ability: a Shockwave Clap inside your own smoke blows a cloud of it forward over the
 * mobs in front of you.
 */
public final class SmokeClap extends ClapAbility<SmokeClap.Config> {
  /** Ticks the smoke tongues take to reach the new cloud. */
  static final int TONGUE_TICKS = 8;
  private static final Id BAT_TAKEOFF = Id.minecraft("entity.bat.takeoff");
  private final StealthSmoke smoke = new StealthSmoke(this);

  public SmokeClap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gunpowder"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PhantomDecoy decoy = PairAbility.owned(PhantomDecoy.ID, PhantomDecoy.class);
    if (decoy == null || !decoy.isEnabled() || !decoy.smoke.isConcealed(player)) {
      return Outcome.MISSED;
    }
    Loc origin = player.location();
    Loc ahead = origin.add(origin.direction().normalize().multiply(byLevel(getConfig().distanceByLevel, use.level())))
        .add(0D, 1D, 0D);
    smoke.release(player, ahead, getConfig().cloudRadius, getConfig().cloudPulses);
    Vec3 flat = new Vec3(origin.direction().x(), 0D, origin.direction().z());
    Vec3 forward = flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
    StealthSmoke.Cloud hiding = decoy.smoke.cloudAround(player);
    Loc start = hiding == null ? origin.add(0D, 0.4D, 0D)
        : new Loc(origin.world(), hiding.center().x(), origin.y() + 0.4D, hiding.center().z()).add(forward.multiply(hiding.radius()));
    Fx.cue(this, start, new FxCue(UnarmedDeclarations.cue("smoke_clap"), FxArgs.builder().vector("to", ahead.position())
            .integer("ticks", TONGUE_TICKS).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.LARGE_SMOKE, 4, 0D, 0D, 0D, 0.3D, 0.04D));
    Fx.now(this, ahead, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).sound(BAT_TAKEOFF, 0.3F, 0.7F);
    push(player);
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    smoke.close();
    super.unregister();
  }

  @ConfigDescription("A Shockwave Clap inside your own smoke blows a cloud of it forward.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Blocks ahead the smoke lands at levels 1, 2 and 3.", impact = "Higher values cover mobs farther away.")
    double[] distanceByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Radius of the blown cloud in blocks.", impact = "Higher values cover more mobs.")
    double cloudRadius = 3D;
    @ConfigDoc(value = "Pulses the blown cloud lasts, half a second each.", impact = "Higher values keep it longer.")
    int cloudPulses = 8;
  }
}
