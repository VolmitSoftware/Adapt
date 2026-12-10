package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxEmitter;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Seaborne, second ability: sprinting onto water with Surface Skate skims you across it for a moment. */
public final class WaterSkim extends PairAbility<WaterSkim.Config> {
  private static final Id CUE_WAKE = Id.adapt("kinetics/water_skim");
  private static final Id WATER = Id.minecraft("water");
  private final Map<UUID, Long> skimming = playerState();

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
    Long until = skimming.get(p.uuid());
    if (until != null) {
      if (!overWater || !p.isSprinting() || System.currentTimeMillis() > until) {
        skimming.remove(p.uuid());
        return;
      }
      hold(p);
      return;
    }
    if (overWater && p.isSprinting() && p.vehicle() == null && !p.isInWater() && getActiveLevel(p) > 0
        && KineticsKit.learned(KineticsSurfaceSkate.ID, p) > 0) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    int ticks = byLevel(getConfig().skimTicksByLevel, use.level());
    skimming.put(p.uuid(), System.currentTimeMillis() + (ticks * 50L));
    SurfacePort.current().grant(p, new SurfaceSpec(getId(), SurfaceSpec.Medium.WATER, 1.5D, ticks));
    hold(p);
    return Outcome.lasting(p, ticks);
  }

  /** Carries the sprinter's own stride: the server-side velocity of a player never includes walking, so it would stall them. */
  private void hold(PlayerRef p) {
    Vec3 stride = p.movement();
    if (SurfacePort.current().of(p, getId()).isEmpty()) {
      MotionPush.velocity(p, new Vec3(stride.x() * getConfig().glide, Math.max(0.02D, stride.y()), stride.z() * getConfig().glide));
    }
    cue(p.location(), KineticsKit.cue(CUE_WAKE, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.particle(Particles.SPLASH, 3, 0, 0, 0, 0.2D, 0D));
  }

  @ConfigDescription("Sprinting onto water with Surface Skate carries you across the surface for a short distance before you sink.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time you skim at levels 1, 2 and 3, in ticks.", impact = "Higher values carry you farther across.")
    int[] skimTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Share of your speed kept each step while skimming.", impact = "Higher values skim farther.")
    double glide = 1.02D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 8_000L};
    }
  }
}
