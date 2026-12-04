package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Architect, third ability: mobs standing on blocks you placed are on your ground; your hits on them
 * build Apex Predator's ramp, which stands in for Predator Focus, faster.
 */
public final class HomeGround extends PairAbility<HomeGround.Config> {
  private final Map<UUID, Map<Spot, Long>> placed = playerState();

  public HomeGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_bricks"));
    requires(ApexPredator.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraStacksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().memoryMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (e.isCancelled() || getActiveLevel(e.player()) <= 0) {
      return;
    }
    Map<Spot, Long> log = placed.computeIfAbsent(e.player().uuid(), (UUID ignored) -> new LinkedHashMap<>());
    synchronized (log) {
      log.remove(Spot.of(e.block().world().uid(), e.block().location().blockPos()));
      log.put(Spot.of(e.block().world().uid(), e.block().location().blockPos()), System.currentTimeMillis());
      while (log.size() > getConfig().maxBlocks) {
        log.remove(log.keySet().iterator().next());
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack != null && HunterKit.apex(attack.attacker()) != null && onHomeGround(attack.attacker(), attack.target())) {
      fire(attack.attacker(), null, null, false, attack.target());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef target = context(EntityRef.class);
    PlayerRef player = use.player();
    ApexPredator apex = HunterKit.apex(player);
    if (target == null || apex == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    int stacks = apex.ramps.stacks(player.uuid(), target.uuid(), apex.getDecayMillis(), now);
    int cap = apex.getRampCap(apex.getActiveLevel(player));
    if (stacks <= 0 || stacks >= cap) {
      return Outcome.MISSED;
    }
    int ramped = Math.min(cap, stacks + byLevel(getConfig().extraStacksByLevel, use.level()));
    apex.ramps.set(player.uuid(), target.uuid(), ramped, now);
    apex.reticle(player, target, ramped);
    return Outcome.INSTANT;
  }

  private boolean onHomeGround(PlayerRef player, EntityRef target) {
    Map<Spot, Long> log = placed.get(player.uuid());
    if (log == null || target.world() == null) {
      return false;
    }
    BlockPos under = target.location().add(0D, -0.5D, 0D).blockPos();
    Long at;
    synchronized (log) {
      at = log.get(Spot.of(target.world().uid(), under));
    }
    return at != null && System.currentTimeMillis() - at <= byLevel(getConfig().memoryMillisByLevel, getActiveLevel(player));
  }

  private record Spot(UUID world, BlockPos pos) {
    static Spot of(UUID world, BlockPos pos) {
      return new Spot(world, pos);
    }
  }

  @ConfigDescription("Hits on mobs standing on blocks you placed build Apex Predator's ramp faster.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra ramp stacks per hit at levels 1, 2 and 3.", impact = "Higher values ramp faster on your ground.")
    int[] extraStacksByLevel = {1, 1, 2};
    @ConfigDoc(value = "How long a placed block counts as your ground at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep older builds counting.")
    long[] memoryMillisByLevel = {600_000L, 1_200_000L, 1_800_000L};
    @ConfigDoc(value = "Placed blocks remembered per player.", impact = "Lower values bound memory; the oldest blocks past it stop counting.")
    int maxBlocks = 2048;
  }
}
