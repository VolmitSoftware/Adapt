package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Discovery, second ability: sprinting toward a pinned Atlas place, a waypoint or the Atlas search find
 * starts the run at Slipstream's top speed and raises it, makes Skyrunner's dashes free of hunger and lets Untouchable
 * roll taller falls, until the runner turns away for a while or arrives.
 */
public final class WaymarkRun extends PairAbility<WaymarkRun.Config> {
  private static final Id CUE = Id.adapt("agility/waymark_run");
  private static final int INK_POINTS = 5;
  private final Map<UUID, Long> pulsedAt = playerState();
  private final Map<UUID, Run> runs = playerState();

  public WaymarkRun(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(Omniscience.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().ceilingByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().rollBonusByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().minDistance, 0) + " blocks", 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    long now = AgilityMoves.now();
    if (now - pulsedAt.getOrDefault(id, Long.MIN_VALUE / 2) < getConfig().pulseTicks) {
      return;
    }
    int level = getActiveLevel(player);
    Run run = runs.get(id);
    if (level <= 0) {
      if (run != null) {
        end(player);
      }
      return;
    }
    if (run == null && !player.isSprinting()) {
      return;
    }
    pulsedAt.put(id, now);
    pulse(player, level, run, now);
  }

  private void pulse(PlayerRef player, int level, @Nullable Run run, long now) {
    Loc at = player.location();
    if (run != null && (!run.target().sameWorld(at) || flat(run.target(), at) <= getConfig().minDistance)) {
      end(player);
      return;
    }
    Loc target = player.isSprinting() ? heading(player) : null;
    if (target == null) {
      if (run != null && now - run.headingAt() > getConfig().turnAwayMillis / 50L) {
        end(player);
      }
      return;
    }
    runs.put(player.uuid(), new Run(target, now));
    hold(player, level);
    if (run == null) {
      fire(player, null, at, false, target);
    } else {
      ink(player, target);
    }
  }

  /** The destination the player sprints toward: in the same world, far enough, within the heading cone; else null. */
  private @Nullable Loc heading(PlayerRef player) {
    Omniscience omniscience = PairAbility.owned(Omniscience.ID, Omniscience.class);
    if (omniscience == null || AgilityMoves.level(omniscience, player) <= 0) {
      return null;
    }
    Loc at = player.location();
    Vec3 look = at.direction().withY(0D);
    if (look.lengthSquared() <= 1.0E-6D) {
      return null;
    }
    look = look.normalize();
    double cone = Math.cos(Math.toRadians(getConfig().headingDegrees));
    Loc best = null;
    double bestCos = cone;
    for (Loc destination : omniscience.atlas().destinations(player)) {
      if (!destination.sameWorld(at) || flat(destination, at) <= getConfig().minDistance) {
        continue;
      }
      Vec3 toward = destination.position().subtract(at.position()).withY(0D).normalize();
      double cos = toward.dot(look);
      if (cos >= bestCos) {
        bestCos = cos;
        best = destination;
      }
    }
    return best;
  }

  /** Puts the run's grants on the player for the next pulse and the turn-away grace after it. */
  private void hold(PlayerRef player, int level) {
    UUID id = player.uuid();
    long until = System.currentTimeMillis() + getConfig().turnAwayMillis;
    Slipstream stream = AgilityMoves.slipstream();
    if (stream != null) {
      stream.ceilingBonus(id, getId(), byLevel(getConfig().ceilingByLevel, level));
      stream.fill(id, getConfig().pulseTicks * 50L + getConfig().turnAwayMillis);
    }
    Skyrunner sky = AgilityMoves.skyrunner();
    if (sky != null) {
      sky.freeHunger(id, until);
    }
    Untouchable guard = AgilityMoves.untouchable();
    if (guard != null) {
      guard.rollBonus(id, getId(), byLevel(getConfig().rollBonusByLevel, level));
    }
  }

  private void end(PlayerRef player) {
    UUID id = player.uuid();
    runs.remove(id);
    Slipstream stream = AgilityMoves.slipstream();
    if (stream != null) {
      stream.ceilingBonus(id, getId(), 0D);
      stream.fill(id, 0L);
    }
    Skyrunner sky = AgilityMoves.skyrunner();
    if (sky != null) {
      sky.freeHunger(id, 0L);
    }
    Untouchable guard = AgilityMoves.untouchable();
    if (guard != null) {
      guard.rollBonus(id, getId(), 0D);
    }
  }

  @Override
  public void unregister() {
    for (UUID id : runs.keySet()) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player != null) {
        end(player);
      }
    }
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc target = context(Loc.class);
    if (target == null) {
      return Outcome.MISSED;
    }
    ink(use.player(), target);
    return Outcome.QUIET;
  }

  /** A short line of map ink from the runner's feet toward the destination. */
  private void ink(PlayerRef player, Loc target) {
    Loc feet = player.location();
    Vec3 toward = target.position().subtract(feet.position()).withY(0D).normalize();
    cue(feet, new FxCue(CUE, FxArgs.builder().vector("toward", toward).number("distance", flat(target, feet)).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          ParticleData.Dust dust = new ParticleData.Dust(SkillMaterial.DISCOVERY_BRASS, 0.7F);
          for (int i = 1; i <= INK_POINTS; i++) {
            double along = i * getConfig().inkLength / INK_POINTS;
            fx.particle(Particles.DUST, 1, toward.x() * along, 0.1D, toward.z() * along, 0D, 0D, dust);
          }
        });
  }

  private static double flat(Loc a, Loc b) {
    double dx = a.x() - b.x();
    double dz = a.z() - b.z();
    return Math.sqrt(dx * dx + dz * dz);
  }

  private record Run(Loc target, long headingAt) {
  }

  @ConfigDescription("Sprinting toward a pinned Atlas place, waypoint or search find starts at top speed, runs faster, dashes free and rolls taller falls.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Widest angle between your facing and the destination that still counts as heading there, in degrees.", impact = "Higher values forgive a looser heading.")
    double headingDegrees = 30D;
    @ConfigDoc(value = "Least level distance to the destination for the run to start or hold, in blocks.", impact = "Higher values end the run farther out.")
    double minDistance = 64D;
    @ConfigDoc(value = "Slipstream's top speed raised by this share of walking speed during the run, at levels 1, 2 and 3.", impact = "Higher values run faster; the combined movement cap still holds.")
    double[] ceilingByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Untouchable's tallest rolled fall raised by this share during the run, at levels 1, 2 and 3.", impact = "Higher values roll off taller drops.")
    double[] rollBonusByLevel = {0.25D, 0.4D, 0.6D};
    @ConfigDoc(value = "Milliseconds you may face away from the destination before the run ends.", impact = "Higher values forgive longer detours.")
    long turnAwayMillis = 3000L;
    @ConfigDoc(value = "Ticks between heading checks.", impact = "Lower values react sooner but cost more.")
    long pulseTicks = 20L;
    @ConfigDoc(value = "Length of the ink line toward the destination drawn on plain clients, in blocks.", impact = "Higher values draw a longer line.")
    double inkLength = 2.5D;
  }
}
