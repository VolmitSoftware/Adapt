package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RunningUse;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Agility, third ability: an arrow loosed at a full sprint, as Wind Up builds it, takes your running
 * speed with it and flies faster, and the shot leaves your sprint going.
 */
public final class RunningRelease extends PairAbility<RunningRelease.Config> {
  private final RunningUse runs = new RunningUse(playerState());
  private final Map<UUID, Volley> volleys = playerState();

  public RunningRelease(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedBonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      runs.mark(e, (PlayerInteractEvent use) -> ShotFilter.launcher(getConfig().launchers, use.item()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    RunningUse.Start start = volley(player);
    if (start != null && start.speed() >= getConfig().sprintSpeed) {
      fire(player, null, player.location(), false, new Shot(e, start.speed()));
    }
  }

  /** The run this shot began at; a crossbow's multishot looses every projectile of one volley on the same tick. */
  private @Nullable RunningUse.Start volley(PlayerRef player) {
    long now = AdaptApi.clock().tick();
    RunningUse.Start start = runs.take(player);
    if (start != null) {
      volleys.put(player.uuid(), new Volley(now, start));
      return start;
    }
    Volley last = volleys.get(player.uuid());
    return last != null && last.tick() == now ? last.start() : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    Shot shot = context(Shot.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double share = Math.min(1D, shot.speed() / Math.max(0.01D, getConfig().topSpeed));
    ProjectileRef arrow = ArrowShots.arrow(shot.event());
    arrow.setVelocity(arrow.velocity().multiply(1D + (share * byLevel(getConfig().speedBonusByLevel, use.level()))));
    ClientStatePort client = ClientStatePort.current();
    if (client.renders(player) && client.keepSprint(player, getConfig().keepSprintTicks)) {
      RangedFidelity.adoptArrow(arrow, (BoltSpec.Builder spec) -> spec.inheritsMotion(1D));
    } else {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline() && !player.isSneaking()) {
          player.setSprinting(true);
        }
      }, 1L);
    }
    cue(player.location(), new FxCue(RangedPairCues.RUNNING_RELEASE, FxArgs.builder().vector("direction", player.location().direction()).number("share", share).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CLOUD, 4, 0.2D));
    return Outcome.INSTANT;
  }

  /** The bow shot, and the running speed its draw began at; the draw itself slows the archer to a walk. */
  private record Shot(EntityShootBowEvent event, double speed) {
  }

  private record Volley(long tick, RunningUse.Start start) {
  }

  @ConfigDescription("An arrow loosed at full sprint flies faster, and the shot keeps your sprint going.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Extra arrow speed at Wind Up's top speed, at levels 1, 2 and 3.", impact = "Higher values make running shots fly faster.")
    double[] speedBonusByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Least running speed, in blocks per tick, that counts as a sprint shot.", impact = "Higher values need a faster run before arrows gain.")
    double sprintSpeed = 0.2D;
    @ConfigDoc(value = "Running speed, in blocks per tick, that gives the full bonus, Wind Up's top speed.", impact = "Lower values reach the full bonus sooner.")
    double topSpeed = 0.4D;
    @ConfigDoc(value = "Ticks the client keeps you sprinting through the release where it can.", impact = "Higher values carry the sprint further past the shot.")
    int keepSprintTicks = 10;
  }
}
