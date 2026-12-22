package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Seaborne, second ability: a scaffold you sneak-place underwater holds a pocket of air, and
 * swimming beside one refills your air a little at a time until the pocket runs out.
 */
public final class BreathingScaffold extends PairAbility<BreathingScaffold.Config> {
  private static final Id SCAFFOLDING = Id.minecraft("scaffolding");
  private static final Id STYLE = Id.adapt("architect/scaffold_pocket");
  private static final Id BUCKET_EMPTY = Id.minecraft("item.bucket.empty");
  private static final Id BUBBLE_POP = Id.minecraft("block.bubble_column.bubble_pop");
  private static final int TICKS_PER_BUBBLE = 30;
  private final PlacedBlocks pockets = new PlacedBlocks(4);
  private final Map<BlockRef, Field> fields = new ConcurrentHashMap<>();

  public BreathingScaffold(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bamboo"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bubblesByLevel, level), 1);
    statLore(v, byLevel(getConfig().pocketsByLevel, level), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (!e.isCancelled() && level > 0 && (!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_SCAFFOLD) ? BindingRoute.down(player, ArchitectDeclarations.BIND_SCAFFOLD) : player.isSneaking()) && SCAFFOLDING.equals(e.block().type())
        && e.replacedState().type().path().equals("water")) {
      List<BlockRef> mine = pockets.recent(player.uuid(), Long.MAX_VALUE);
      if (mine.size() >= byLevel(getConfig().pocketsByLevel, level)) {
        pockets.forget(mine.getLast());
      }
      pockets.record(player, e.block());
      sweep();
      pocket(player, e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled() && pockets.at(e.block()) != null) {
      pockets.forget(e.block());
      close(e.block());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    pockets.forget(e.player().uuid());
    sweep();
  }

  /** Opens the air pocket field under {@code block}'s top plate for the pocket's life, with the placement splash. */
  private void pocket(PlayerRef player, BlockRef block) {
    int ticks = (int) (getConfig().lastsMillis / 50L);
    close(block);
    FieldPort.current().open(block.center(), FieldSpec.builder(STYLE, 0.42D).shape(FieldSpec.Shape.DOME, 0.3D)
            .lifetimeTicks(ticks).owner(player)
            .args(FxArgs.builder().id("look", ArchitectDeclarations.Cues.SCAFFOLD_POCKET).integer("ticks", ticks).build()).build())
        .ifPresent((Field field) -> fields.put(block, field));
    fx(block.center(), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
        .particle(Particles.BUBBLE, 8, 0D, 0.45D, 0D, 0.3D, 0.05D)
        .sound(BUCKET_EMPTY, 0.5F, 1.3F);
  }

  /** Closes the field of every pocket that was evicted, outlived, broken or is no longer scaffolding. */
  private void sweep() {
    for (BlockRef block : List.copyOf(fields.keySet())) {
      Field field = fields.get(block);
      if (field == null || !field.active() || pockets.at(block) == null) {
        close(block);
      }
    }
  }

  private void close(BlockRef block) {
    Field field = fields.remove(block);
    if (field != null) {
      field.close();
    }
  }

  @Override
  public void onTick() {
    if (!fields.isEmpty()) {
      sweep();
    }
    if (pockets.isEmpty()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isInWater() && getActiveLevel(player) > 0) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (player.remainingAir() >= player.maximumAir()) {
      return Outcome.MISSED;
    }
    double reach = getConfig().reach;
    long now = System.currentTimeMillis();
    for (BlockRef pocket : pockets.recent(player.uuid(), getConfig().lastsMillis)) {
      if (pocket.world().equals(player.world()) && pocket.center().distanceSquared(player.location()) <= reach * reach) {
        if (!SCAFFOLDING.equals(pocket.type())) {
          pockets.forget(pocket);
          close(pocket);
          continue;
        }
        int air = byLevel(getConfig().bubblesByLevel, use.level()) * TICKS_PER_BUBBLE;
        player.setRemainingAir(Math.min(player.maximumAir(), player.remainingAir() + air));
        PlacedBlocks.Placement placed = pockets.at(pocket);
        double life = placed == null ? 1D
            : Math.max(0D, 1D - ((double) (now - placed.atMillis()) / Math.max(1L, getConfig().lastsMillis)));
        Vec3 chest = player.location().position().add(0D, 0.9D, 0D);
        Vec3 toward = chest.subtract(pocket.center().position());
        cue(pocket.center(), new FxCue(ArchitectDeclarations.Cues.BUBBLE_POCKET, FxArgs.builder().vector("to", chest)
                .number("life", life).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
            (FxEmitter fallback) -> fallback
                .trail(Particles.BUBBLE, toward.x(), toward.y(), toward.z(), Math.max(0.2D, toward.length() - 0.8D), 6)
                .sound(BUBBLE_POP, 0.4F, 1.3F));
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  @ConfigDescription("Sneak and place scaffolding underwater to make an air pocket. Keep up to eight pockets and refill your entire air bar in one pulse at top rank.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Air bubbles refilled each second at levels 1, 2 and 3.", impact = "Higher values refill air faster.")
    int[] bubblesByLevel = {3, 5, 10};
    @ConfigDoc(value = "Most air pockets at once at levels 1, 2 and 3.", impact = "Higher values keep more pockets.")
    int[] pocketsByLevel = {2, 4, 8};
    @ConfigDoc(value = "How long a pocket holds air, in milliseconds.", impact = "Higher values keep pockets longer.")
    long lastsMillis = 120_000L;
    @ConfigDoc(value = "How near a pocket you must swim, in blocks.", impact = "Higher values refill from farther away.")
    double reach = 2D;
  }
}
