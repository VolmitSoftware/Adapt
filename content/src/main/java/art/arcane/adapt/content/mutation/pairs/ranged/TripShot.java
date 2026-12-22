package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Stealth, second ability: an arrow into a tripwire, pressure plate or sculk sensor, the traps Trap
 * Sense outlines, sets it off from where you stand, and from level 2 breaks it without a sound instead.
 */
public final class TripShot extends PairAbility<TripShot.Config> {
  public TripShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tripwire_hook"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, getConfig().silentBreakLevel, 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || !trap(e.hitBlock().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    BlockRef trap = e.hitBlock();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (!trap.world().uid().equals(player.world().uid()) || trap.center().distanceSquared(player.location()) > range * range) {
      return Outcome.MISSED;
    }
    if (use.level() >= getConfig().silentBreakLevel) {
      if (!canBlockBreak(player, trap.location())) {
        return Outcome.MISSED;
      }
      trap.setType(Id.minecraft("air"), false);
      cue(trap.center(), new FxCue(RangedPairCues.TRIP_DISARM, FxArgs.builder()
              .vector("direction", trap.center().position().subtract(player.location().position())).build()),
          FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.only(player).burst(Particles.SMOKE, 4, 0.2D));
      return Outcome.INSTANT;
    }
    if (!canInteract(player, trap.location())) {
      return Outcome.MISSED;
    }
    BlockStateRef state = trap.state();
    String path = trap.type().path();
    if (path.contains("sculk_sensor")) {
      trap.setState(state.with("sculk_sensor_phase", "active").with("power", "15"), true);
    } else if (path.endsWith("weighted_pressure_plate")) {
      trap.setState(state.with("power", "15"), true);
    } else {
      trap.setState(state.with("powered", "true"), true);
    }
    cue(trap.location().add(0.5D, trapTop(trap.type()), 0.5D), FxCue.of(RangedPairCues.TRIP_SHOT), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.SMOKE, 3, 0.15D));
    return Outcome.INSTANT;
  }

  /** Height of the trap's top face above its block's floor: where the set-off smoke curls. */
  static double trapTop(Id type) {
    String path = type.path();
    if (path.equals("tripwire")) {
      return 0.1D;
    }
    if (path.endsWith("pressure_plate")) {
      return 0.07D;
    }
    return 0.5D;
  }

  private static boolean trap(Id type) {
    String path = type.path();
    return path.equals("tripwire") || path.equals("tripwire_hook") || path.endsWith("pressure_plate")
        || path.equals("sculk_sensor") || path.equals("calibrated_sculk_sensor");
  }

  @ConfigDescription("An arrow into a tripwire, pressure plate or sculk sensor sets it off, or breaks it silently from level 2.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Farthest a trap may be from you, in blocks, at levels 1, 2 and 3.", impact = "Higher values disarm traps from farther.")
    double[] rangeByLevel = {24D, 36D, 48D};
    @ConfigDoc(value = "Level from which the arrow breaks traps silently instead of setting them off.", impact = "Lower values unlock the silent break sooner.")
    int silentBreakLevel = 2;
  }
}
