package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.rift.RiftPearlRebound;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Rift leading Nether, third ability: a pearl that lands in lava bounces back up off the surface; once its bounces
 * are spent, the next lava landing drops you on the nearest solid block instead.
 */
public final class MoltenRebound extends PairAbility<MoltenRebound.Config> {
  private static final DataKey<Integer> BOUNCES = RiftPearlRicochets.counter("rift_molten_pearl_bounces");
  private static final int SURFACE_SEARCH = 8;

  public MoltenRebound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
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
      if (RiftPearlRicochets.rebound(e, player, surface, velocity, BOUNCES) == null) {
        return Outcome.MISSED;
      }
      fx(surface, FxPriority.TRAIL, FxKind.AESTHETIC, player)
          .particle(Particles.LAVA, 4, 0, 0.1D, 0, 0.2D, 0D);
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
    player.teleport(landing.withRotation(origin.yaw(), origin.pitch()), TeleportCause.ENDER_PEARL);
    return Outcome.INSTANT;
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
