package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSurfaceSkate;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWater;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Seaborne, second ability: sprinting onto water with Surface Skate skims you across it for a moment. */
public final class WaterSkim extends PairAbility<WaterSkim.Config> {
  private static final Id CUE_WAKE = Id.adapt("kinetics/water_skim");
  private static final Id WATER = Id.minecraft("water");
  private static final int STRIDE_TICKS = 5;
  /** How far over the water the feet ride: clear of it, so the game does not turn the sprint into a swim. */
  private static final double RIDE = 0.05D;
  private static final double LIFT = 0.02D;
  private static final double SETTLE = 0.05D;
  /** Share of the missing height made up each step: positions arrive late, and a full correction would bob. */
  private static final double EASE = 0.15D;
  private final Map<UUID, Skim> skimming = playerState();

  /** One running skim: when it ends, the attached wake and, without one, the plain splash timeline. */
  private record Skim(long until, FxAttach wake, @Nullable FxTimeline plain) {
  }

  public WaterSkim(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lily_pad"));
    requires(KineticsSurfaceSkate.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().skimTicksByLevel, level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    BlockRef below = p.world().blockAt(e.to()).relative(BlockFace.DOWN);
    boolean overWater = WATER.equals(p.world().blockAt(e.to()).type()) || WATER.equals(below.type());
    Skim skim = skimming.get(p.uuid());
    if (skim != null) {
      if (!overWater || !p.isSprinting() || System.currentTimeMillis() > skim.until()) {
        end(p.uuid(), skim);
        return;
      }
      hold(p, e.to());
      return;
    }
    if (overWater && p.isSprinting() && p.vehicle() == null && !p.isInWater() && getActiveLevel(p) > 0
        && KineticsKit.learned(KineticsSurfaceSkate.ID, p) > 0) {
      fire(p, null, p.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Skim skim = skimming.get(e.player().uuid());
    if (skim != null) {
      end(e.player().uuid(), skim);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    int ticks = byLevel(getConfig().skimTicksByLevel, use.level());
    FxAttach wake = Fx.attach(this, p, KineticsKit.cue(CUE_WAKE, this), FxKind.AESTHETIC, p);
    FxTimeline plain = wake.active() ? null : splashes(p, ticks);
    Skim skim = new Skim(System.currentTimeMillis() + (ticks * 50L), wake, plain);
    Skim before = skimming.put(p.uuid(), skim);
    if (before != null) {
      before.wake().end();
      if (before.plain() != null) {
        before.plain().cancel();
      }
    }
    AdaptApi.scheduler().runEntity(p, () -> end(p.uuid(), skim), ticks);
    SurfacePort.current().grant(p, new SurfaceSpec(getId(), SurfaceSpec.Medium.WATER, 1.5D, ticks));
    hold(p, p.location());
    return Outcome.lasting(p, ticks);
  }

  /** The plain tier's footfalls: splashes at the feet every stride, the first with the step's splash sound. */
  private FxTimeline splashes(PlayerRef p, int ticks) {
    FxTimeline timeline = timeline(p, FxKind.AESTHETIC, p).duration(ticks).priority(FxPriority.TRAIL)
        .frame((FxEmitter fx, int tick, double progress) -> {
          if (tick % STRIDE_TICKS != 0) {
            return;
          }
          fx.particle(Particles.SPLASH, 4, 0D, 0.05D, 0D, 0.2D, 0D).particle(Particles.BUBBLE_POP, 1, 0D, 0.05D, 0D, 0.1D, 0D);
          if (tick == 0) {
            fx.sound(Sounds.ENTITY_PLAYER_SPLASH, 0.4F, 1.3F);
          }
        });
    timeline.start();
    return timeline;
  }

  private void end(UUID player, Skim skim) {
    if (!skimming.remove(player, skim)) {
      return;
    }
    skim.wake().end();
    if (skim.plain() != null) {
      skim.plain().cancel();
    }
  }

  /** Carries the sprinter's own stride: the server-side velocity of a player never includes walking, so it would stall them. */
  private void hold(PlayerRef p, Loc feet) {
    Vec3 stride = p.movement();
    if (SurfacePort.current().of(p, getId()).isEmpty()) {
      MotionPush.velocity(p, new Vec3(stride.x() * getConfig().glide, rise(feet, stride.y()), stride.z() * getConfig().glide));
    }
  }

  /** The vertical speed that brings the feet to {@link #RIDE} over the water; a leap of the player's own passes through. */
  private static double rise(Loc feet, double own) {
    if (own > LIFT * 2D) {
      return own;
    }
    BlockRef at = feet.world().blockAt(feet);
    BlockRef water = WATER.equals(at.type()) ? at : at.relative(BlockFace.DOWN);
    return Math.max(-SETTLE, Math.min(LIFT, (SeaborneWater.surface(water) + RIDE - feet.y()) * EASE));
  }

  @ConfigDescription("Sprinting onto water with Surface Skate carries you across the surface for a short distance before you sink.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time you skim at levels 1, 2 and 3, in ticks.", impact = "Higher values carry you farther across.")
    int[] skimTicksByLevel = {80, 140, 200};
    @ConfigDoc(value = "Share of your speed kept each step while skimming.", impact = "Higher values skim farther.")
    double glide = 1.02D;

    public Config() {
      cooldownMillisByLevel = new long[]{13_000L, 10_000L, 7000L};
    }
  }
}
