package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.mob.NavigationPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Agility, third ability: your golems climb ladders, vines and scaffolding, and step down short
 * drops without harm.
 */
public final class ClimbingFrames extends PairAbility<ClimbingFrames.Config> {
  private final Set<UUID> climbing = ConcurrentHashMap.newKeySet();
  private final Map<UUID, MobRef> pathing = new ConcurrentHashMap<>();

  public ClimbingFrames(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().safeDropByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().climbShareByLevel, level), 0), 2);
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
        AdaptApi.scheduler().runEntity(player, () -> climb(player));
      }
    }
  }

  /**
   * Lifts the player's golems that stand in a climbable block on their way somewhere. A golem starting a climb lands
   * the ability once; it lands again only after that golem has left the climb.
   */
  void climb(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    double speed = getConfig().climbSpeed * byLevel(getConfig().climbShareByLevel, level);
    for (GolemHandle golem : Golems.near(player, getConfig().radius, (GolemHandle h) -> true)) {
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> {
        if (!pathing.containsKey(body.uuid()) && NavigationPort.current().climbNodes(body, true)) {
          pathing.put(body.uuid(), body);
        }
        if (!body.isClimbing() || !body.hasPath()) {
          climbing.remove(body.uuid());
          return;
        }
        if (!pathing.containsKey(body.uuid())) {
          Vec3 velocity = body.velocity();
          body.setVelocity(new Vec3(velocity.x(), Math.max(velocity.y(), speed), velocity.z()));
        }
        if (climbing.add(body.uuid())) {
          Loc at = body.location();
          AdaptApi.scheduler().runEntity(player, () -> fire(player, null, at, false));
        }
      });
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.FALL || !(e.entity() instanceof MobRef body)) {
      return;
    }
    GolemHandle golem = Golems.of(body).orElse(null);
    PlayerRef owner = golem == null ? null : Golems.owner(golem);
    if (owner != null && getActiveLevel(owner) > 0) {
      fire(owner, null, body.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      if (use.at() == null) {
        return Outcome.MISSED;
      }
      cue(use.at(), new FxCue(GolemancyDeclarations.CUE_CLIMB_CATCH, FxArgs.builder().vector("direction", use.at().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
          (FxEmitter fx) -> fx.burst(Particles.CLOUD, 4, 0.3D));
      return Outcome.INSTANT;
    }
    double safe = byLevel(getConfig().safeDropByLevel, use.level());
    double fall = e.entity().fallDistance();
    if (fall <= safe + getConfig().vanillaSafeDrop) {
      e.setCancelled(true);
    } else {
      e.setDamage(Math.max(0D, e.damage() - safe));
    }
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    climbing.clear();
    for (MobRef body : List.copyOf(pathing.values())) {
      AdaptApi.scheduler().runEntity(body, () -> NavigationPort.current().climbNodes(body, false));
    }
    pathing.clear();
    super.unregister();
  }

  @ConfigDescription("Your golems climb ladders, vines and scaffolding and step down short drops without harm.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of fall a golem takes no harm from at levels 1, 2 and 3; longer falls hurt that much less.", impact = "Higher values let golems drop farther safely.")
    double[] safeDropByLevel = {3D, 6D, 10D};
    @ConfigDoc(value = "Share of the climbing speed golems climb at, at levels 1, 2 and 3.", impact = "Higher values climb faster.")
    double[] climbShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Upward speed of a full speed climb, about Ladder Slide's.", impact = "Higher values climb faster.")
    double climbSpeed = 0.2D;
    @ConfigDoc(value = "Blocks of fall that never hurt, on top of the safe drop.", impact = "Match the game's own safe fall height.")
    double vanillaSafeDrop = 3D;
    @ConfigDoc(value = "Blocks from you within which your golems get climbing help.", impact = "Higher values help golems farther away.")
    double radius = 48D;
  }
}
