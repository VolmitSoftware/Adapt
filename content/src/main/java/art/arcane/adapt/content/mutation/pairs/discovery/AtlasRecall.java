package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Rift, third ability: when Void Skin finds no safe spot nearby and falls back to world spawn, it
 * blinks you to the nearest structure in your Omniscience Atlas instead.
 */
public final class AtlasRecall extends PairAbility<AtlasRecall.Config> {
  private final Map<UUID, Long> lethal = playerState();

  public AtlasRecall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("respawn_anchor"));
    requires(Omniscience.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && e.finalDamage() >= player.health() && getActiveLevel(player) > 0) {
      lethal.put(player.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    Long at = lethal.remove(player.uuid());
    Loc to = e.to();
    if (at == null || to == null || e.cause() != TeleportCause.PLUGIN || System.currentTimeMillis() - at > getConfig().windowMillis
        || to.world() == null || !nearSpawn(to)) {
      return;
    }
    fire(player, null, e.from(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    Loc refuge = e == null ? null : nearestFound(use.player(), e.from(), reach(use.level()));
    if (refuge == null) {
      return Outcome.MISSED;
    }
    e.setTo(refuge.withRotation(e.to().yaw(), e.to().pitch()));
    cue(e.from(), FxCue.of(DiscoveryDeclarations.CUE_FOLD_OUT), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter ignored) -> {
    });
    cue(refuge, FxCue.of(DiscoveryDeclarations.CUE_PAGE_FLUTTER), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter ignored) -> {
    });
    return Outcome.INSTANT;
  }

  private static boolean nearSpawn(Loc to) {
    Loc spawn = to.world().spawnLocation();
    return spawn != null && spawn.sameWorld(to) && spawn.distanceSquared(to) <= 4D;
  }

  /** The standing spot on top of the nearest structure the player's Atlas recorded within {@code reach} of {@code from}. */
  static @Nullable Loc nearestFound(PlayerRef player, Loc from, int reach) {
    Omniscience omniscience = PairAbility.owned(Omniscience.ID, Omniscience.class);
    WorldRef world = from.world();
    if (omniscience == null || world == null) {
      return null;
    }
    Omniscience.Structure best = null;
    double bestSquared = (double) reach * reach;
    for (Omniscience.Structure structure : omniscience.structures(player)) {
      double dx = structure.x() - from.x();
      double dz = structure.z() - from.z();
      double squared = (dx * dx) + (dz * dz);
      if (structure.worldId().equals(world.uid()) && squared <= bestSquared) {
        best = structure;
        bestSquared = squared;
      }
    }
    if (best == null) {
      return null;
    }
    int x = (int) Math.floor(best.x());
    int z = (int) Math.floor(best.z());
    return new Loc(world, x + 0.5D, world.highestBlockY(x, z) + 1D, z + 0.5D);
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  @ConfigDescription("When Void Skin falls back to world spawn, it blinks you to the nearest structure in your Atlas instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest Atlas structure used at levels 1, 2 and 3, in blocks.", impact = "Higher values reach structures farther away.")
    int[] reachByLevel = {300, 600, 1000};
    @ConfigDoc(value = "How soon after the lethal hit the spawn blink is caught, in milliseconds.", impact = "Higher values tolerate slower teleports.")
    long windowMillis = 1000L;
  }
}
