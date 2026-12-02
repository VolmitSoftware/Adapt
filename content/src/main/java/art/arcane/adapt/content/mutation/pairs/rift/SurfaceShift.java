package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.fx.SigilRig;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.chronos.ChronosServerSnap;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/** Rift leading Seaborne, third ability: running out of air blinks you straight up to the nearest air instead. */
public final class SurfaceShift extends PairAbility<SurfaceShift.Config> {
  private static final Id RISING_WATER = Id.minecraft("light_blue_stained_glass");
  private static final Id CUE = Id.adapt("rift/surface_shift");
  private static final Id BREACH = Id.adapt("rift/surface_shift_breach");

  private final ChronosServerSnap snap = new ChronosServerSnap(RiftDeclarations.KERNEL_SNAP, this::moved);

  public SurfaceShift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_crystals"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxRiseByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.DROWNING || !(e.entity() instanceof PlayerRef player)
        || player.remainingAir() > 0 || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    Loc origin = player.location();
    Loc surface = e == null ? null : surface(player, origin, byLevel(getConfig().maxRiseByLevel, use.level()));
    if (surface == null || !canInteract(player, surface) || !checkRegion(player, surface)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    cue(origin.add(0D, 1D, 0D), new FxCue(CUE, RiftCues.path(origin, surface)), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> {
          cueFx.particle(Particles.BUBBLE, 6, 0.2D, 0.3D, 0.2D, 0.05D, 0D);
          SigilRig.beam(this, origin.add(0D, 1D, 0D), surface.add(0D, 1D, 0D), FxKind.AESTHETIC, player, RISING_WATER,
              0.14D, 10);
        });
    if (!snap.snap(player, surface.withRotation(origin.yaw(), origin.pitch()))) {
      player.teleport(surface.withRotation(origin.yaw(), origin.pitch()), TeleportCause.PLUGIN);
    }
    player.setFallDistance(0F);
    RiftFidelity.tear(this, surface.add(0D, 0.5D, 0D), player);
    cue(surface, FxCue.of(BREACH), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .burst(Particles.SPLASH, 10, 0.5D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 1.4F));
    return Outcome.INSTANT;
  }

  /** The predicted move reached its spot: confirm it in place. */
  private void moved(PlayerRef player, MotionResult result) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && !player.isDead()) {
        player.setFallDistance(0F);
        player.teleport(player.location(), TeleportCause.PLUGIN);
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    snap.forget(e.player().uuid());
  }

  /** The first spot above the player, at most {@code maxRise} blocks up, where both body blocks hold neither water nor any other liquid. */
  private static @Nullable Loc surface(PlayerRef player, Loc origin, int maxRise) {
    BlockRef feet = origin.world().blockAt(origin);
    for (int rise = 1; rise <= Math.max(1, maxRise); rise++) {
      BlockRef candidate = feet.relative(0, rise, 0);
      if (candidate.isLiquid() || candidate.relative(0, 1, 0).isLiquid()) {
        continue;
      }
      Loc spot = new Loc(origin.world(), origin.x(), candidate.y(), origin.z());
      if (RiftBlinkPath.isSafeDestination(spot, player.height())) {
        return spot;
      }
    }
    return null;
  }

  @ConfigDescription("Running out of air blinks you straight up to the nearest air above you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks searched upward for air at levels 1, 2 and 3.", impact = "Higher values save you from deeper water.")
    int[] maxRiseByLevel = {8, 16, 24};

    public Config() {
      cooldownMillisByLevel = new long[]{90_000L, 60_000L, 45_000L};
    }
  }
}
