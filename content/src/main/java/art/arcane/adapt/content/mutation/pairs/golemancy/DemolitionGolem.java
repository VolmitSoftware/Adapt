package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.Aim;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Architect, second ability: sneak and right click your Breaker golem with an empty hand to have it
 * take down your build around it. It removes only blocks you placed, a few a second, and carries them home.
 */
public final class DemolitionGolem extends PairAbility<DemolitionGolem.Config> {
  private Subscription demolishKey = Subscription.NONE;

  private final Map<UUID, Job> jobs = new ConcurrentHashMap<>();

  public DemolitionGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().areaByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().blocksPerSecondByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return !jobs.isEmpty() || super.hasTickDemand();
  }

  @Override
  public void unregister() {
    demolishKey.cancel();
    jobs.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (Job job : List.copyOf(jobs.values())) {
      PlayerRef owner = AdaptApi.platform().host().player(job.owner());
      if (owner == null || now > job.until() || !Golems.awake(job.golem())) {
        jobs.remove(job.golem().id(), job);
        continue;
      }
      MobRef body = job.golem().entity();
      AdaptApi.scheduler().runEntity(body, () -> work(owner, job));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    if (e.hand() == Hand.MAIN_HAND && player.isSneaking() && (hand == null || hand.isEmpty())
        && e.clicked() instanceof MobRef body && BindingRoute.vanilla(player, GolemancyDeclarations.DEMOLITION)) {
      demolish(player, body);
    }
  }

  private void pressed(PlayerRef player) {
    if (Aim.entity(player) instanceof MobRef body) {
      demolish(player, body);
    }
  }

  private void demolish(PlayerRef player, MobRef body) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    GolemHandle golem = Golems.of(body).orElse(null);
    if (golem != null && player.uuid().equals(golem.owner()) && Golems.runs(golem, GolemCoreType.BREAKER)) {
      fire(player, body, body.location(), false, golem);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    demolishKey = BindingRoute.on(this, GolemancyDeclarations.DEMOLITION, this::pressed);
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    WorldRef world = golem == null ? null : golem.entity().world();
    if (world == null) {
      return Outcome.MISSED;
    }
    Deque<BlockRef> placed = placed(use.player(), world, golem.entity().location(), (int) Math.round(byLevel(getConfig().areaByLevel, use.level())));
    if (placed.isEmpty()) {
      jobs.remove(golem.id());
      return Outcome.MISSED;
    }
    jobs.put(golem.id(), new Job(golem, use.player().uuid(), placed, byLevel(getConfig().blocksPerSecondByLevel, use.level()),
        System.currentTimeMillis() + getConfig().maxJobMillis));
    return Outcome.INSTANT;
  }

  private void work(PlayerRef owner, Job job) {
    List<BlockRef> batch = new ArrayList<>();
    for (int i = 0; i < job.perSecond() && !job.left().isEmpty(); i++) {
      BlockRef block = job.left().poll();
      if (XpProvenance.isPlayerPlaced(block)) {
        batch.add(block);
      }
    }
    if (!GolemWork.breakWave(this, owner, batch, (BlockRef block) -> GolemWork.breakFor(this, owner, block, null),
        (List<ItemRef> hauled) -> GolemWork.deliver(job.golem(), hauled))) {
      List<ItemRef> haul = new ArrayList<>();
      for (BlockRef block : batch) {
        haul.addAll(GolemWork.breakFor(this, owner, block, null));
      }
      GolemWork.deliver(job.golem(), haul);
    }
    if (job.left().isEmpty()) {
      jobs.remove(job.golem().id(), job);
    }
  }

  /** Your placed blocks around the golem, top layer first, without block entities, at most a bounded count. */
  private Deque<BlockRef> placed(PlayerRef owner, WorldRef world, Loc at, int area) {
    Deque<BlockRef> placed = new ArrayDeque<>();
    int height = getConfig().height;
    for (int dy = height; dy >= -1 && placed.size() < getConfig().maxBlocks; dy--) {
      for (int dx = -area; dx <= area && placed.size() < getConfig().maxBlocks; dx++) {
        for (int dz = -area; dz <= area && placed.size() < getConfig().maxBlocks; dz++) {
          BlockRef block = world.blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          if (!block.isAir() && !block.isLiquid() && !AdaptApi.platform().host().items().hasBlockEntity(block.type())
              && XpProvenance.isPlayerPlaced(block) && canBlockBreak(owner, block.location())) {
            placed.add(block);
          }
        }
      }
    }
    return placed;
  }

  private record Job(GolemHandle golem, UUID owner, Deque<BlockRef> left, int perSecond, long until) {
  }

  @ConfigDescription("Sneak and right click your Breaker golem to have it take down the blocks you placed around it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks out from the golem it clears at levels 1, 2 and 3.", impact = "Higher values take down bigger builds.")
    double[] areaByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Placed blocks removed each second at levels 1, 2 and 3.", impact = "Higher values demolish faster.")
    int[] blocksPerSecondByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks above the golem's feet it reaches.", impact = "Higher values take down taller builds.")
    int height = 8;
    @ConfigDoc(value = "Most blocks one demolition queues.", impact = "Higher values take down more at once.")
    int maxBlocks = 512;
    @ConfigDoc(value = "Longest a demolition runs, in milliseconds.", impact = "Higher values let big jobs finish.")
    long maxJobMillis = 600_000L;
  }
}
