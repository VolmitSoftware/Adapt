package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Ranged, second ability: mobs Earth Mover throws hang at the top of the arc with Floaters'
 * levitation, so they make easy targets for your bow.
 */
public final class HangingLaunch extends PairAbility<HangingLaunch.Config> {
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final long WAVE_MILLIS = 1500L;
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id FALLING_DUST = Id.minecraft("falling_dust");
  /** Blocks of air under a hanging mob past which no column stands. */
  static final int COLUMN_GAP = 6;
  /** Space left between the column's top and the mob's feet. */
  static final double COLUMN_CLEARANCE = 0.1D;
  static final int COLUMN_SINK = 6;
  static final int GLINT_TICKS = 7;
  private final Launches launches = new Launches();
  private final Map<UUID, Wave> waves = new ConcurrentHashMap<>();

  private record Wave(long started, int hung) {
  }

  public HangingLaunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
    requires(ExcavationEarthMover.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hangTicksByLevel, level) * 50D, 1), 1);
    statLore(v, byLevel(getConfig().mobsByLevel, level), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      launches.watch(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = launches.launcher(e);
    if (player != null && getActiveLevel(player) > 0) {
      fire(player, e.entity(), e.entity().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    launches.forget(e.player().uuid());
    waves.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Wave wave = waves.get(use.player().uuid());
    if (wave == null || now - wave.started() > WAVE_MILLIS) {
      wave = new Wave(now, 0);
    }
    if (wave.hung() >= byLevel(getConfig().mobsByLevel, use.level())) {
      return Outcome.MISSED;
    }
    waves.put(use.player().uuid(), new Wave(wave.started(), wave.hung() + 1));
    int hang = byLevel(getConfig().hangTicksByLevel, use.level());
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead()) {
        boolean registered = Declarations.registered();
        target.addEffect(EffectInstance.of(registered ? AdaptIds.Effects.SUSPENDED : LEVITATION, hang, 0));
        if (registered) {
          hang(use.player(), target, hang);
        }
      }
    }, getConfig().apexTicks);
    return Outcome.INSTANT;
  }

  /**
   * The column of soil that holds {@code target} up for {@code ticks}, and the thrower's own glint on it. Plain viewers
   * get a block display column that shrinks away over the last ticks, with dust shaken off its top.
   */
  private void hang(PlayerRef player, LivingRef target, int ticks) {
    Loc feet = target.location();
    BlockRef floor = floorUnder(feet);
    Id block = floor == null ? DIRT : floor.type();
    double gap = floor == null ? 0D : feet.y() - (floor.y() + 1D);
    ExcavationFidelity.cue(this, target, "hanging_launch", FxArgs.builder().integer("ticks", ticks).id("block", block).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          if (floor == null || gap <= COLUMN_CLEARANCE) {
            return;
          }
          Loc base = new Loc(feet.world(), feet.x(), floor.y() + 1D, feet.z());
          column(player, base, block, gap - COLUMN_CLEARANCE, ticks);
          BlockStateRef state = floor.state();
          fx.particle(new ParticleSpec(FALLING_DUST, new ParticleData.Block(state)), 4, 0, -0.1D, 0, 0.2D, 0D);
        });
    ExcavationFidelity.playOwn(this, player, "hanging_glint", FxArgs.builder().entity("mob", target.uuid())
        .number("height", target.height()).build(), GLINT_TICKS);
  }

  /** A block display column {@code height} tall on {@code base}, sinking away over the hang's last ticks. */
  private void column(PlayerRef player, Loc base, Id block, double height, int ticks) {
    DisplayRig rig = DisplayRig.open(this, base, 32D, ticks + 2, FxKind.AESTHETIC, player, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    BlockDisplayRef part = rig.block(block, columnPose(height), null);
    if (part == null) {
      rig.close();
      return;
    }
    rig.reveal();
    int sink = Math.min(COLUMN_SINK, ticks);
    rig.later(Math.max(1, ticks - sink), () -> rig.pose(part, columnPose(0D), sink));
    rig.later(ticks + 1, rig::close);
  }

  /** A soil column 0.6 across and {@code height} tall standing on the rig's anchor. */
  static Transform columnPose(double height) {
    return new Transform(new Vec3(-0.3D, 0D, -0.3D), Quat.IDENTITY, new Vec3(0.6D, Math.max(0.001D, height), 0.6D),
        Quat.IDENTITY);
  }

  /** The first solid block under {@code feet}, at most {@link #COLUMN_GAP} blocks down; null past that. */
  static @Nullable BlockRef floorUnder(Loc feet) {
    if (feet.world() == null) {
      return null;
    }
    for (int down = 1; down <= COLUMN_GAP + 1; down++) {
      BlockRef block = feet.world().blockAt(feet.blockX(), feet.blockY() - down, feet.blockZ());
      if (block.isSolid()) {
        return block;
      }
    }
    return null;
  }

  @ConfigDescription("Mobs Earth Mover throws hang at the top of the arc, easy targets for your bow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a thrown mob hangs at levels 1, 2 and 3.", impact = "Higher values keep mobs in the air longer.")
    int[] hangTicksByLevel = {30, 45, 60};
    @ConfigDoc(value = "Most mobs of one wave that hang at levels 1, 2 and 3.", impact = "Higher values hang more of a crowd.")
    int[] mobsByLevel = {3, 5, 7};
    @ConfigDoc(value = "Ticks after the launch the hang starts, near the top of the arc.", impact = "Lower values hang mobs lower.")
    int apexTicks = 6;
  }
}
