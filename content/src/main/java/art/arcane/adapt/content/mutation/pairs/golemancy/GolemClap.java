package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Golemancy leading Unarmed, second ability: when hostiles swarm you, a Guardian golem near you claps them back, as
 * Shockwave Clap does.
 */
public final class GolemClap extends PairAbility<GolemClap.Config> {
  private static final Id CLAP_GLASS = Id.minecraft("white_stained_glass");

  public GolemClap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sticky_piston"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().swarmSize, 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0 && swarm(player).size() >= getConfig().swarmSize) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    List<LivingRef> swarm = swarm(owner);
    GolemHandle guardian = Golems.nearest(Golems.near(owner, getConfig().guardianRadius,
        (GolemHandle h) -> Golems.runs(h, GolemCoreType.GUARDIAN)), owner.location());
    if (swarm.size() < getConfig().swarmSize || guardian == null) {
      return Outcome.MISSED;
    }
    Loc from = guardian.entity().location();
    for (LivingRef mob : swarm) {
      Vec3 away = mob.location().position().subtract(owner.location().position());
      Vec3 flat = new Vec3(away.x(), 0D, away.z());
      Vec3 push = (flat.length() < 1.0E-3D ? new Vec3(0D, 0D, 0D) : flat.normalize().multiply(getConfig().force))
          .add(0D, getConfig().upwardForce, 0D);
      AdaptApi.scheduler().runEntity(mob, () -> mob.setVelocity(push));
    }
    if (!ShockPort.current().shock(from, new ShockSpec(getConfig().swarmRadius, getConfig().force, 8, owner))) {
      fx(from.add(0, 1.2D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, owner).burst(Particles.SWEEP_ATTACK, 3, 0.6D);
      GolemRigs.wave(this, from, 0.2D, CLAP_GLASS, 20, 0.6D, getConfig().swarmRadius, 8, FxKind.AESTHETIC, owner,
          GolemRigs::everyone);
    }
    return Outcome.INSTANT;
  }

  /** The hostiles within the swarm radius of the player, at most a bounded few. */
  private List<LivingRef> swarm(PlayerRef owner) {
    List<LivingRef> swarm = new ArrayList<>();
    double r = getConfig().swarmRadius;
    for (EntityRef near : owner.nearbyEntities(r, r, r)) {
      if (swarm.size() >= getConfig().maxPushed) {
        break;
      }
      if (near instanceof LivingRef mob && !(near instanceof PlayerRef) && !mob.isDead() && mob.has(EntityTrait.MONSTER)
          && Golems.of(mob).isEmpty() && canPVE(owner, mob)) {
        swarm.add(mob);
      }
    }
    return swarm;
  }

  @ConfigDescription("When hostiles swarm you, a Guardian golem near you claps them back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hostiles that must be close around you before the golem claps.", impact = "Lower values clap at smaller crowds.")
    int swarmSize = 3;
    @ConfigDoc(value = "Blocks around you that count as close.", impact = "Higher values count hostiles farther out.")
    double swarmRadius = 4D;
    @ConfigDoc(value = "Blocks from you within which a Guardian can clap.", impact = "Higher values let farther Guardians help.")
    double guardianRadius = 10D;
    @ConfigDoc(value = "Sideways speed of the clap.", impact = "Higher values push hostiles farther.")
    double force = 1.1D;
    @ConfigDoc(value = "Upward speed of the clap.", impact = "Higher values lift hostiles higher.")
    double upwardForce = 0.35D;
    @ConfigDoc(value = "Most hostiles one clap pushes.", impact = "Higher values push bigger crowds.")
    int maxPushed = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
