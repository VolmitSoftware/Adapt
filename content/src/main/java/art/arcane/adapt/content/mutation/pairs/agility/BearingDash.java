package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Discovery, first ability: an air dash aimed close to the nearest structure Omniscience senses bends
 * onto its bearing and carries farther.
 */
public final class BearingDash extends PairAbility<BearingDash.Config> {
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter();
  private final Map<UUID, Bearing> bearings = playerState();

  public BearingDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().degreesByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().extraByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      dashes.before(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (dashes.dashed(e) && AgilityMoves.level(PairAbility.owned(Omniscience.ID, Omniscience.class), player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 thrown = player.velocity().withY(0D);
    Vec3 target = structure(player);
    if (target == null || thrown.lengthSquared() <= 1.0E-6D) {
      return Outcome.MISSED;
    }
    Vec3 bearing = target.subtract(player.location().position()).withY(0D);
    if (bearing.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    bearing = bearing.normalize();
    double cos = thrown.normalize().dot(bearing);
    if (cos < Math.cos(Math.toRadians(byLevel(getConfig().degreesByLevel, use.level())))) {
      return Outcome.MISSED;
    }
    double speed = thrown.length() * (1D + byLevel(getConfig().extraByLevel, use.level()));
    player.setVelocity(new Vec3(bearing.x() * speed, player.velocity().y(), bearing.z() * speed));
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .trail(Particles.END_ROD, bearing.x(), 0.05D, bearing.z(), 1.5D, 8)
        .sound(Sounds.ITEM_LODESTONE_COMPASS_LOCK, 0.6F, 1.4F);
    return Outcome.INSTANT;
  }

  /** The centre of the nearest structure within the scan radius, cached for a few seconds per player. */
  private @Nullable Vec3 structure(PlayerRef player) {
    Loc at = player.location();
    long now = AgilityMoves.now();
    Bearing cached = bearings.get(player.uuid());
    if (cached != null && now - cached.at() < getConfig().cacheTicks && cached.chunkX() == at.chunkX()
        && cached.chunkZ() == at.chunkZ()) {
      return cached.target();
    }
    Vec3 nearest = null;
    double best = Double.MAX_VALUE;
    int radius = Math.max(0, getConfig().scanChunks);
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        if (!at.world().isChunkLoaded(at.chunkX() + dx, at.chunkZ() + dz)) {
          continue;
        }
        for (GeneratedStructure found : at.world().structuresAt(at.chunkX() + dx, at.chunkZ() + dz)) {
          Box box = found.bounds();
          Vec3 center = new Vec3((box.minX() + box.maxX()) / 2D, (box.minY() + box.maxY()) / 2D,
              (box.minZ() + box.maxZ()) / 2D);
          double distance = center.distanceSquared(at.position());
          if (distance < best) {
            best = distance;
            nearest = center;
          }
        }
      }
    }
    bearings.put(player.uuid(), new Bearing(nearest, now, at.chunkX(), at.chunkZ()));
    return nearest;
  }

  private record Bearing(@Nullable Vec3 target, long at, int chunkX, int chunkZ) {
  }

  @ConfigDescription("An air dash aimed near the nearest sensed structure bends onto its bearing and carries farther.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Widest angle off the structure's bearing a dash still bends, in degrees, at levels 1, 2 and 3.", impact = "Higher values bend sloppier aims.")
    double[] degreesByLevel = {15D, 20D, 30D};
    @ConfigDoc(value = "Extra dash speed along the bearing at levels 1, 2 and 3, as a share.", impact = "Higher values carry the dash farther toward the find.")
    double[] extraByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Chunks around you searched for structures, in each direction.", impact = "Higher values find farther structures but cost more per scan.")
    int scanChunks = 3;
    @ConfigDoc(value = "Ticks a structure search is reused while you stay in the same chunk.", impact = "Higher values search less often.")
    long cacheTicks = 100L;
  }
}
