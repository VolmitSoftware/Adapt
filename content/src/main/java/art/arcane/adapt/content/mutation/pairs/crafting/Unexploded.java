package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.ItemMergeEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Chronos, third ability: a sneaking right-click on a block with a clock soon after an explosion or a
 * fire rewinds the blocks it took nearby, paying stored time per block. Losses and drops come from {@link BlastJournal}.
 */
public final class Unexploded extends PairAbility<Unexploded.Config> {
  private static final Id CLOCK = Id.minecraft("clock");
  private static final Set<Id> EMPTY = Set.of(Id.minecraft("air"), Id.minecraft("cave_air"), Id.minecraft("fire"),
      Id.minecraft("soul_fire"));
  private final BlastJournal journal = new BlastJournal();

  public Unexploded(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level)), 2);
    statLore(v, Format.f(getConfig().blocksPerSecond), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  @Override
  public void unregister() {
    journal.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    record(e.blocks(), e.yield());
    e.setYield(0F);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    record(e.blocks(), e.yield());
    e.setYield(0F);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBurnEvent e) {
    if (!BlastJournal.excluded(e.block(), new HashSet<>(getConfig().neverRestored))) {
      journal.burned(e.block(), keepMillis(), getConfig().maxPerChunk);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ItemMergeEvent e) {
    if (BlastJournal.held(e.item()) || BlastJournal.held(e.target())) {
      e.setCancelled(true);
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.clickedBlock() == null
        || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    PlayerRef player = e.player();
    if (!player.isSneaking() || !CLOCK.equals(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0
        || !readyToFire(player)) {
      return;
    }
    if (fire(player, null, e.clickedBlock().center(), false, new Rewind(e.clickedBlock()))) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Rewind rewind = context(Rewind.class);
    if (rewind == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config c = getConfig();
    WorldRef world = rewind.clicked().world();
    Loc center = rewind.clicked().center();
    double radius = byLevel(c.radiusByLevel, use.level());
    List<BlastJournal.Loss> claimed = journal.claim(world, center, radius, byLevel(c.windowMillisByLevel, use.level()));
    List<BlastJournal.Loss> restorable = new ArrayList<>();
    for (BlastJournal.Loss loss : claimed) {
      if (fits(player, world, loss)) {
        restorable.add(loss);
      }
    }
    int paid = pay(player, restorable.size());
    List<BlastJournal.Loss> placing = restorable.subList(0, Math.min(restorable.size(), paid * c.blocksPerSecond));
    journal.unclaim(world, restorable.subList(placing.size(), restorable.size()), c.maxPerChunk);
    if (placing.isEmpty()) {
      return Outcome.MISSED;
    }
    int perTick = Math.max(1, Math.min(c.maxPerTick, (int) Math.ceil(placing.size() / (double) c.spreadTicks)));
    for (int start = 0; start < placing.size(); start += perTick) {
      List<BlastJournal.Loss> batch = List.copyOf(placing.subList(start, Math.min(placing.size(), start + perTick)));
      int delay = start / perTick;
      if (delay == 0) {
        place(player, world, batch);
      } else {
        AdaptApi.scheduler().runAt(center, () -> place(player, world, batch), delay);
      }
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(center.add(0D, 0.5D, 0D), new FxCue(CraftingPairCues.UNEXPLODED, FxArgs.builder().number("radius", radius)
            .integer("count", placing.size()).integer("ticks", c.spreadTicks).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.REVERSE_PORTAL, 12, 0D, 0.5D, 0D, Math.min(radius, 4D) * 0.5D, 0.05D)
            .chord(Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.5F, 1.4F, Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.4F, 1.1F,
                Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.3F, 0.8F));
    return Outcome.QUIET;
  }

  /** Whether {@code loss} can come back now: an empty spot, every drop intact, and placing allowed there. */
  private boolean fits(PlayerRef player, WorldRef world, BlastJournal.Loss loss) {
    BlockRef block = world.blockAt(loss.pos());
    return EMPTY.contains(block.type()) && loss.dropsIntact() && canBlockPlace(player, block.location());
  }

  private void place(PlayerRef player, WorldRef world, List<BlastJournal.Loss> batch) {
    for (BlastJournal.Loss loss : batch) {
      if (!fits(player, world, loss)) {
        continue;
      }
      loss.takeDrops();
      world.blockAt(loss.pos()).setState(loss.state(), false);
    }
  }

  /** Pays one stored second per block-share for as many of {@code blocks} as the bottles cover; the seconds paid. */
  private int pay(PlayerRef player, int blocks) {
    int cost = (int) Math.ceil(blocks / (double) Math.max(1, getConfig().blocksPerSecond));
    for (int seconds = cost; seconds > 0; seconds--) {
      if (ChronoTimeBottle.spendCarried(player, seconds)) {
        return seconds;
      }
    }
    return 0;
  }

  private void record(List<BlockRef> blocks, float yield) {
    Set<String> never = new HashSet<>(getConfig().neverRestored);
    Set<String> dropless = new HashSet<>(getConfig().droplessInBlasts);
    journal.exploded(blocks, yield, (BlockRef block) -> !BlastJournal.excluded(block, never),
        (BlockRef block) -> dropless.contains(block.type().toString()), keepMillis(), getConfig().maxPerChunk,
        () -> ThreadLocalRandom.current().nextDouble());
  }

  /** How long a loss is kept: the longest window. */
  private long keepMillis() {
    long longest = 0L;
    for (long window : getConfig().windowMillisByLevel) {
      longest = Math.max(longest, window);
    }
    return longest;
  }

  private record Rewind(BlockRef clicked) {
  }

  @ConfigDescription("A sneaking right-click with a clock soon after an explosion or fire rewinds the blocks it destroyed nearby, paying stored time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after the loss a block can be rewound at levels 1, 2 and 3, in milliseconds.", impact = "Higher values let you undo older damage.")
    long[] windowMillisByLevel = {120_000L, 300_000L, 600_000L};
    @ConfigDoc(value = "Blocks from the clicked block within which losses are rewound at levels 1, 2 and 3.", impact = "Higher values rewind wider craters.")
    double[] radiusByLevel = {12D, 16D, 24D};
    @ConfigDoc(value = "Blocks rewound per stored second paid.", impact = "Higher values make rewinding cheaper.")
    int blocksPerSecond = 16;
    @ConfigDoc(value = "Ticks the rewind is spread over.", impact = "Higher values rebuild more slowly.")
    int spreadTicks = 40;
    @ConfigDoc(value = "Most blocks placed in one tick.", impact = "Higher values rebuild big craters faster at more cost per tick.")
    int maxPerTick = 64;
    @ConfigDoc(value = "Most lost blocks remembered per chunk.", impact = "Higher values remember more of a big blast.")
    int maxPerChunk = 4096;
    @ConfigDoc(value = "Blocks never rewound, besides anything that holds items and beds.", impact = "Add blocks that must not come back.")
    List<String> neverRestored = new ArrayList<>(List.of("minecraft:tnt", "minecraft:respawn_anchor"));
    @ConfigDoc(value = "Blocks that drop nothing when a blast takes them, as primed TNT.", impact = "Add blocks the blast consumes.")
    List<String> droplessInBlasts = new ArrayList<>(List.of("minecraft:tnt"));

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
