package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemWorkMotion;
import art.arcane.adapt.content.golem.GolemActing;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Golemancy leading Unarmed, second ability: when hostiles swarm you, a Guardian golem near you claps them back, as
 * Shockwave Clap does.
 */
public final class GolemClap extends PairAbility<GolemClap.Config> {
  private static final Id CLAP_GLASS = Id.minecraft("white_stained_glass");
  private static final Id GOLEM_ATTACK = Id.minecraft("entity.iron_golem.attack");
  private static final Id KNOCKBACK = Id.minecraft("entity.player.attack.knockback");
  private static final int FACE_TICKS = 12;
  private static final int SLAM_TICK = 7;
  private static final int PUSH_TICK = 10;
  private static final int MAX_MOBS_SHOWN = 6;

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
    MobRef body = guardian.entity();
    Loc feet = owner.location();
    GolemActing.face(body, feet, FACE_TICKS);
    GolemWorkMotion.swing(body, feet);
    for (LivingRef mob : swarm) {
      Vec3 away = mob.location().position().subtract(feet.position());
      Vec3 flat = new Vec3(away.x(), 0D, away.z());
      Vec3 push = (flat.length() < 1.0E-3D ? new Vec3(0D, 0D, 0D) : flat.normalize().multiply(getConfig().force))
          .add(0D, getConfig().upwardForce, 0D);
      AdaptApi.scheduler().runEntity(mob, () -> mob.setVelocity(push), PUSH_TICK);
    }
    clapFx(owner, body, swarm);
    return Outcome.INSTANT;
  }

  /**
   * The slam, the front it sends along the ground to the owner and the ring that throws the swarm back, all at the
   * owner's feet, timed to the guardian's own blow.
   */
  private void clapFx(PlayerRef owner, MobRef body, List<LivingRef> swarm) {
    Loc feet = owner.location();
    Vec3 anchor = feet.position();
    Loc golem = body.location();
    BlockRef below = golem.world().blockAt(golem.blockX(), (int) Math.floor(golem.y() - 0.1D), golem.blockZ());
    boolean solid = below != null && below.type() != null && !below.type().path().endsWith("air");
    Vec3 from = golem.position().subtract(anchor);
    double radius = getConfig().swarmRadius;
    FxArgs.Builder args = FxArgs.builder().vector("from", from).number("radius", radius);
    if (solid) {
      args.id("ground", below.type());
    }
    List<Vec3> mobs = new ArrayList<>();
    for (LivingRef mob : swarm.subList(0, Math.min(MAX_MOBS_SHOWN, swarm.size()))) {
      Vec3 offset = mob.location().position().subtract(anchor);
      mobs.add(offset);
      args.vector("m" + (mobs.size() - 1), offset);
    }
    cue(feet, new FxCue(GolemancyDeclarations.CUE_GOLEM_CLAP, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> FxTimeline.at(this, feet, FxKind.AESTHETIC, owner).duration(PUSH_TICK + 1)
            .frame((FxEmitter frame, int tick, double progress) -> {
              if (tick == SLAM_TICK) {
                if (solid) {
                  frame.particle(Particles.blockCrack(below.state()), 4, from.x(), from.y() + 0.1D, from.z(), 0.3D, 0.05D);
                }
                frame.sound(GOLEM_ATTACK, 0.9F, 0.8F);
              }
              if (tick == PUSH_TICK) {
                for (Vec3 mob : mobs) {
                  frame.particle(Particles.POOF, 2, mob.x(), mob.y() + 0.1D, mob.z(), 0.2D, 0.02D);
                }
                frame.sound(KNOCKBACK, 0.7F, 1F);
              }
            }).start());
    AdaptApi.scheduler().runEntity(owner, () -> GolemRigs.wave(this, owner.location(), 0.2D, CLAP_GLASS, 20, 0.6D, radius, 8,
        FxKind.AESTHETIC, owner, DisplayRig::fallbackViewer), PUSH_TICK);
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
      cooldownMillisByLevel = new long[]{9000L, 7000L, 5000L};
    }
  }
}
