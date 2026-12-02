package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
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

/**
 * Architect leading Seaborne, second ability: a scaffold you sneak-place underwater holds a pocket of air, and
 * swimming beside one refills your air a little at a time until the pocket runs out.
 */
public final class BreathingScaffold extends PairAbility<BreathingScaffold.Config> {
  private static final Id SCAFFOLDING = Id.minecraft("scaffolding");
  private static final int TICKS_PER_BUBBLE = 30;
  private final PlacedBlocks pockets = new PlacedBlocks(4);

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
    if (level > 0 && (!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_SCAFFOLD) ? BindingRoute.down(player, ArchitectDeclarations.BIND_SCAFFOLD) : player.isSneaking()) && SCAFFOLDING.equals(e.block().type())
        && e.replacedState().type().path().equals("water")) {
      List<BlockRef> mine = pockets.recent(player.uuid(), Long.MAX_VALUE);
      if (mine.size() >= byLevel(getConfig().pocketsByLevel, level)) {
        pockets.forget(mine.getLast());
      }
      pockets.record(player, e.block());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    pockets.forget(e.player().uuid());
  }

  @Override
  public void onTick() {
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
    for (BlockRef pocket : pockets.recent(player.uuid(), getConfig().lastsMillis)) {
      if (pocket.world().equals(player.world()) && pocket.center().distanceSquared(player.location()) <= reach * reach) {
        int air = byLevel(getConfig().bubblesByLevel, use.level()) * TICKS_PER_BUBBLE;
        player.setRemainingAir(Math.min(player.maximumAir(), player.remainingAir() + air));
        cue(pocket.center(), FxCue.of(ArchitectDeclarations.Cues.BUBBLE_POCKET), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
            (FxEmitter fallback) -> fallback.burst(Particles.BUBBLE, 6, 0.4D));
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  @ConfigDescription("Sneak-placed scaffolds underwater hold air pockets that refill your air.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Air bubbles refilled each second at levels 1, 2 and 3.", impact = "Higher values refill air faster.")
    int[] bubblesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most air pockets at once at levels 1, 2 and 3.", impact = "Higher values keep more pockets.")
    int[] pocketsByLevel = {2, 3, 4};
    @ConfigDoc(value = "How long a pocket holds air, in milliseconds.", impact = "Higher values keep pockets longer.")
    long lastsMillis = 120_000L;
    @ConfigDoc(value = "How near a pocket you must swim, in blocks.", impact = "Higher values refill from farther away.")
    double reach = 2D;
  }
}
