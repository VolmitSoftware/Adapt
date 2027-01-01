package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BreakSoundPort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Stealth, second ability: shovel digs made while sneaking do not give you away. For a few digs
 * each time you crouch, a mob that would turn on you right after a dig does not, and where break sounds are routed
 * per player, nobody else hears those digs.
 */
public final class QuietDigging extends PairAbility<QuietDigging.Config> {
  private final Map<UUID, Integer> budget = new ConcurrentHashMap<>();
  private final Map<UUID, Long> quietUntil = new ConcurrentHashMap<>();

  public QuietDigging(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("black_wool"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().digsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    int level = getActiveLevel(e.player());
    if (e.isSneaking() && level > 0) {
      budget.put(e.player().uuid(), byLevel(getConfig().digsByLevel, level));
      BreakSoundPort.current().silence(e.player(), getConfig().silentTicks);
    } else if (!e.isSneaking()) {
      BreakSoundPort.current().restore(e.player());
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (player.isSneaking() && Digging.shovelDig(e) && budget.getOrDefault(player.uuid(), 0) > 0
        && getActiveLevel(player) > 0) {
      fire(player, null, e.block().location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player
        && quietUntil.getOrDefault(player.uuid(), 0L) >= System.currentTimeMillis()) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    budget.remove(e.player().uuid());
    quietUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    UUID id = use.player().uuid();
    budget.computeIfPresent(id, (UUID key, Integer left) -> left > 1 ? left - 1 : null);
    if (!budget.containsKey(id)) {
      BreakSoundPort.current().restore(use.player());
    }
    quietUntil.put(id, System.currentTimeMillis() + getConfig().quietMillis);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sneaking shovel digs do not draw mobs onto you, for a few digs per crouch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Quiet digs per crouch at levels 1, 2 and 3.", impact = "Higher values let you dig longer unnoticed.")
    int[] digsByLevel = {8, 16, 32};
    @ConfigDoc(value = "Most ticks one crouch keeps your digs silent to other players.", impact = "Higher values cover longer crouched digging.")
    int silentTicks = 600;
    @ConfigDoc(value = "Milliseconds after a quiet dig that mobs do not turn on you.", impact = "Higher values cover longer pauses.")
    long quietMillis = 2000L;
  }
}
