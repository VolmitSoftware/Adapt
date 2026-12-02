package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.Environment;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Seaborne leading Architect, first ability: slabs, stairs, fences, walls, panes and lanterns you place while wet come waterlogged. */
public final class WetMasonry extends PairAbility<WetMasonry.Config> {
  private static final String WATERLOGGED = "waterlogged";
  private static final List<String> SHAPES = List.of("_slab", "_stairs", "_fence", "_wall", "_pane", "lantern", "_trapdoor",
      "chain", "_sign", "iron_bars");

  private final Map<UUID, Wet> wetAt = playerState();

  public WetMasonry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_brick_slab"));
    setInterval(1000L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lingerMillisByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> {
          if (SeaborneKit.wet(player)) {
            wetAt.put(player.uuid(), new Wet(player.world().uid(), System.currentTimeMillis()));
          }
        });
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    BlockStateRef state = e.block().state();
    if (level <= 0 || !shaped(e.block().type()) || !"false".equals(state.property(WATERLOGGED))
        || e.block().world().environment() == Environment.NETHER) {
      return;
    }
    long now = System.currentTimeMillis();
    if (SeaborneKit.wet(player)) {
      wetAt.put(player.uuid(), new Wet(player.world().uid(), now));
    }
    Wet wet = wetAt.get(player.uuid());
    if (wet != null && wet.world().equals(e.block().world().uid()) && now - wet.at() <= byLevel(getConfig().lingerMillisByLevel, level)) {
      fire(player, null, e.block().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockPlaceEvent e = context(BlockPlaceEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    BlockRef block = e.block();
    block.setState(block.state().with(WATERLOGGED, "true"), true);
    cue(block.center(), new FxCue(SeaborneDeclarations.Cues.WET_SPLASH, FxArgs.EMPTY), FxPriority.AMBIENT,
        FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.SPLASH, 6, 0D, 0.2D, 0D, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  private static boolean shaped(Id type) {
    String path = type.path();
    for (String shape : SHAPES) {
      if (path.endsWith(shape)) {
        return true;
      }
    }
    return false;
  }

  /** When and in which world the player was last wet; the window closes in any other world. */
  private record Wet(UUID world, long at) {
  }

  @ConfigDescription("While you are wet, and for a while after, slabs, stairs, fences, walls, panes and lanterns you place come waterlogged.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after you dry off placements still come waterlogged at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to build after leaving the water.")
    long[] lingerMillisByLevel = {10_000L, 20_000L, 30_000L};
  }
}
