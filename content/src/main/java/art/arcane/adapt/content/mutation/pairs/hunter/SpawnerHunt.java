package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeSilkSpawner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Pickaxe, first ability: kill enough mobs from one spawner and your next pickaxe break on it drops
 * the spawner, as Silk-Spawner does, with no Silk Touch or sneak needed.
 */
public final class SpawnerHunt extends PairAbility<SpawnerHunt.Config> {
  /** Each tracked spawner mob's spawner, oldest first; past the limit the oldest is dropped. */
  private final Map<UUID, Spot> origins = Collections.synchronizedMap(new LinkedHashMap<UUID, Spot>() {
    @Override
    protected boolean removeEldestEntry(Map.Entry<UUID, Spot> eldest) {
      return size() > Math.max(1, getConfig().maxTracked);
    }
  });
  private final Map<UUID, Map<Spot, Integer>> kills = playerState();

  public SpawnerHunt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spawner"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().killsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CreatureSpawnEvent e) {
    if (e.isCancelled() || e.reason() != CreatureSpawnEvent.Reason.SPAWNER) {
      return;
    }
    Spot spawner = spawnerNear(e.location());
    if (spawner != null) {
      origins.put(e.entity().uuid(), spawner);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    Spot spawner = origins.remove(victim.uuid());
    PlayerRef killer = e.killer();
    if (spawner == null || killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    int counted = kills.computeIfAbsent(killer.uuid(), (UUID ignored) -> new ConcurrentHashMap<>()).merge(spawner, 1, Integer::sum);
    HudStatus.show(killer, TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot()) + ".progress")
        .with("kills", counted).with("needed", byLevel(getConfig().killsByLevel, getActiveLevel(killer))).resolve());
  }

  /** A mob that despawns, unloads or is cleared away without dying is forgotten; its death is read above. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (e.cause() != EntityRemoveEvent.Cause.DEATH) {
      origins.remove(e.entity().uuid());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (e.brokenSpawnerType() == null || getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    Map<Spot, Integer> counted = kills.get(player.uuid());
    Spot spot = Spot.of(e.block().world(), e.block().location().blockPos());
    if (counted != null && counted.getOrDefault(spot, 0) >= byLevel(getConfig().killsByLevel, getActiveLevel(player))) {
      fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    if (e == null || e.brokenSpawnerType() == null) {
      return Outcome.MISSED;
    }
    PickaxeSilkSpawner.dropSpawner(e, use.player(), PickaxeSilkSpawner.createSpawnerItem(e.brokenSpawnerType()));
    Map<Spot, Integer> counted = kills.get(use.player().uuid());
    if (counted != null) {
      counted.remove(Spot.of(e.block().world(), e.block().location().blockPos()));
    }
    cue(e.block().location().add(0.5D, 0.5D, 0.5D), FxCue.of(HunterPairCues.SPAWNER_HUNT), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  private @Nullable Spot spawnerNear(Loc at) {
    WorldRef world = at.world();
    if (world == null) {
      return null;
    }
    int reach = getConfig().spawnerReach;
    BlockPos center = at.blockPos();
    for (int dy = -2; dy <= 2; dy++) {
      for (int dx = -reach; dx <= reach; dx++) {
        for (int dz = -reach; dz <= reach; dz++) {
          BlockPos pos = new BlockPos(center.x() + dx, center.y() + dy, center.z() + dz);
          if (PickaxeSilkSpawner.SPAWNER.equals(world.blockAt(pos).type())) {
            return Spot.of(world, pos);
          }
        }
      }
    }
    return null;
  }

  @Override
  public void unregister() {
    origins.clear();
    super.unregister();
  }

  private record Spot(UUID world, BlockPos pos) {
    static Spot of(WorldRef world, BlockPos pos) {
      return new Spot(world.uid(), pos);
    }
  }

  @ConfigDescription("Kill enough mobs from one spawner and your next pickaxe break on it drops the spawner.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Kills from one spawner needed at levels 1, 2 and 3.", impact = "Lower values free spawners sooner.")
    int[] killsByLevel = {40, 30, 20};
    @ConfigDoc(value = "How far from a spawned mob its spawner is looked for, in blocks.", impact = "Higher values find spawners with a wider spawn range but read more blocks per spawn.")
    int spawnerReach = 4;
    @ConfigDoc(value = "Spawner mobs remembered at once.", impact = "Lower values bound memory; the oldest mobs past it are not counted.")
    int maxTracked = 4096;
  }
}
