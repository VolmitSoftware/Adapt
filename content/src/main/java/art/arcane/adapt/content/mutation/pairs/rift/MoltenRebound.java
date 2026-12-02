package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.content.adaptation.chronos.ChronosServerSnap;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftPearlBounce;
import art.arcane.adapt.content.adaptation.rift.RiftPearlRebound;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Rift leading Nether, third ability: a pearl that lands in lava bounces back up off the surface; once its bounces
 * are spent, the next lava landing drops you on the nearest solid block instead.
 */
public final class MoltenRebound extends PairAbility<MoltenRebound.Config> {
  private static final Id CUE = Id.adapt("rift/molten_rebound");

  private static final DataKey<Integer> BOUNCES = RiftPearlRicochets.counter("rift_molten_pearl_bounces");
  private static final int SURFACE_SEARCH = 8;
  private static final int OUTLINE_TICKS = 60;
  private final ChronosServerSnap snap = new ChronosServerSnap(RiftDeclarations.KERNEL_SNAP, this::landed);

  public MoltenRebound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
    RiftPearlBounce.onLanding(getId(), this::boltLanding);
  }

  /** A pearl bolt that ends in lava puts the thrower on the nearest standable block instead, outlined as it lands. */
  private @Nullable Loc boltLanding(PlayerRef thrower, BoltHit hit, Loc destination) {
    BlockRef block = destination.world().blockAt(destination);
    if (getActiveLevel(thrower) <= 0 || !RiftPearlRicochets.isLava(block)) {
      return null;
    }
    Loc landing = RiftSaveReactions.nearestStandable(destination, getConfig().landingRadius, getConfig().landingRadius);
    if (landing != null) {
      RiftFidelity.outlineBlock(thrower, "molten-landing", landing.add(0D, -1D, 0D), RiftFidelity.TEAR, 20);
      cue(destination, FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, thrower, (FxEmitter cueFx) -> cueFx
          .particle(Particles.LAVA, 4, 0, 0.1D, 0, 0.2D, 0D));
    }
    return landing;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, bounces(level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = RiftPearlRicochets.pearlThrower(e);
    if (player != null && getActiveLevel(player) > 0
        && RiftPearlRicochets.inLava(e.projectile(), e.hitBlock(), e.hitFace())) {
      fire(player, null, e.projectile().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ProjectileRef pearl = e.projectile();
    PlayerRef player = use.player();
    if (RiftPearlRicochets.bounces(pearl.data(), BOUNCES) < bounces(use.level())) {
      Loc surface = surface(pearl.location());
      if (surface == null) {
        return Outcome.MISSED;
      }
      Vec3 incoming = pearl.velocity();
      Vec3 velocity = new Vec3(incoming.x(), Math.max(getConfig().minLift, Math.abs(incoming.y())), incoming.z());
      if (!RiftPearlRicochets.reboundInPlace(e, surface, velocity, BOUNCES)
          && RiftPearlRicochets.rebound(e, player, surface, velocity, BOUNCES) == null) {
        return Outcome.MISSED;
      }
      Loc safe = RiftSaveReactions.nearestStandable(surface, getConfig().landingRadius, getConfig().landingRadius);
      if (safe != null) {
        RiftFidelity.outlineBlock(player, "molten-landing", safe.add(0D, -1D, 0D), RiftFidelity.TEAR, OUTLINE_TICKS);
      }
      cue(surface, FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
          .particle(Particles.LAVA, 4, 0, 0.1D, 0, 0.2D, 0D));
      RiftPearlRebound.bounceFx(this, player, surface);
      return Outcome.INSTANT;
    }
    Loc landing = RiftSaveReactions.nearestStandable(pearl.location(), getConfig().landingRadius,
        getConfig().landingRadius);
    if (landing == null) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    pearl.remove();
    Loc origin = player.location();
    Loc arrival = landing.withRotation(origin.yaw(), origin.pitch());
    RiftFidelity.outlineBlock(player, "molten-landing", landing.add(0D, -1D, 0D), RiftFidelity.TEAR, 10);
    if (!snap.snap(player, arrival)) {
      player.teleport(arrival, TeleportCause.ENDER_PEARL);
    }
    return Outcome.INSTANT;
  }

  /** The predicted blink onto the safe block was reported: the fall that led to it no longer counts. */
  private void landed(PlayerRef player, MotionResult result) {
    AdaptApi.scheduler().runEntity(player, () -> player.setFallDistance(0F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    snap.forget(e.player().uuid());
  }

  /** Just above the top of the lava over {@code at}, or null when it runs deeper than the search. */
  private static Loc surface(Loc at) {
    BlockRef block = at.world().blockAt(at);
    for (int up = 0; up <= SURFACE_SEARCH; up++) {
      BlockRef above = block.relative(0, up, 0);
      if (!RiftPearlRicochets.isLava(above)) {
        return above.isPassable() ? new Loc(at.world(), at.x(), above.y() + 0.2D, at.z(), at.yaw(), at.pitch()) : null;
      }
    }
    return null;
  }

  private int bounces(int level) {
    return Math.max(0, byLevel(getConfig().bouncesByLevel, level));
  }

  @ConfigDescription("Ender pearls bounce off lava; when the bounces run out you land on the nearest solid block.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lava bounces per pearl at levels 1, 2 and 3.", impact = "Higher values let a pearl skip across more lava.")
    int[] bouncesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Least upward speed a pearl leaves the lava with.", impact = "Higher values throw bounced pearls higher.")
    double minLift = 0.6D;
    @ConfigDoc(value = "How far from a final lava landing the nearest solid block is looked for, in blocks.", impact = "Higher values save more lava landings but search more blocks.")
    int landingRadius = 4;
  }
}
