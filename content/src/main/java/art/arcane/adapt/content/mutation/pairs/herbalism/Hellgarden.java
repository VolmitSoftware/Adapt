package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockChange;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Nether, first ability: Wildgrowth's reach grows crimson and warped fungus on matching nylium into
 * huge fungi, a few per half minute. Wildgrowth already ages nether wart and Harvest Moon already takes it.
 */
public final class Hellgarden extends PairAbility<Hellgarden.Config> {
  private static final Map<Id, Id> FUNGI = Map.of(
      Id.minecraft("crimson_fungus"), Id.minecraft("crimson_nylium"),
      Id.minecraft("warped_fungus"), Id.minecraft("warped_nylium"));
  private static final Map<Id, Id> FEATURES = Map.of(
      Id.minecraft("crimson_fungus"), Id.minecraft("crimson_fungus_planted"),
      Id.minecraft("warped_fungus"), Id.minecraft("warped_fungus_planted"));
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

  public Hellgarden(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
    requires(Wildgrowth.ID);
    setInterval(5000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().fungiPerWindowByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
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
        withPlayerThread(player, () -> tend(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    windows.remove(e.player().uuid());
  }

  private void tend(PlayerRef player) {
    int level = getActiveLevel(player);
    Wildgrowth wildgrowth = PairAbility.owned(Wildgrowth.ID, Wildgrowth.class);
    int growthLevel = wildgrowth == null || !wildgrowth.isEnabled() ? 0 : wildgrowth.getActiveLevel(player);
    if (level <= 0 || growthLevel <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Window window = windows.compute(player.uuid(), (UUID id, Window old) ->
        old == null || now - old.start() >= getConfig().windowMillis ? new Window(now, 0) : old);
    if (window.grown() >= byLevel(getConfig().fungiPerWindowByLevel, level)) {
      return;
    }
    BlockRef fungus = findFungus(player, wildgrowth.getRadius(growthLevel));
    if (fungus != null) {
      fire(player, null, fungus.center(), false, fungus);
    }
  }

  private @Nullable BlockRef findFungus(PlayerRef player, double radius) {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    Loc feet = player.location();
    for (int sample = 0; sample < getConfig().samplesPerPulse; sample++) {
      double angle = random.nextDouble(Math.PI * 2D);
      double distance = random.nextDouble(Math.max(0.5D, radius));
      BlockRef column = player.world().blockAt(feet.add(Math.sin(angle) * distance, 0D, Math.cos(angle) * distance));
      for (int dy = -3; dy <= 3; dy++) {
        BlockRef block = column.relative(0, dy, 0);
        Id ground = FUNGI.get(block.type());
        if (ground != null && ground.equals(block.relative(0, -1, 0).type())) {
          return block;
        }
      }
    }
    return null;
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef fungus = context(BlockRef.class);
    PlayerRef player = use.player();
    Id feature = fungus == null ? null : FEATURES.get(fungus.type());
    if (feature == null || !canBlockPlace(player, fungus.location())) {
      return Outcome.MISSED;
    }
    long seed = ThreadLocalRandom.current().nextLong();
    List<BlockChange> plan = fungus.world().planTree(feature, fungus.pos(), seed);
    if (plan.isEmpty() || !ProtectionProbes.attemptTreeGrow(player, fungus, feature, plan)
        || !fungus.world().growTree(feature, fungus.pos(), seed)) {
      return Outcome.MISSED;
    }
    windows.computeIfPresent(player.uuid(), (UUID id, Window old) -> new Window(old.start(), old.grown() + 1));
    HerbalismFidelity.cue(this, fungus.center(), "fungus_build", FxArgs.builder().integer("blocks", plan.size())
            .id("feature", feature).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIMSON_SPORE, 16, 0, 1D, 0, 1D, 0.02D)
            .sound(Sounds.BLOCK_FUNGUS_PLACE, 0.8F, 0.6F));
    return Outcome.INSTANT;
  }

  private record Window(long start, int grown) {
  }

  @ConfigDescription("Wildgrowth grows fungus on matching nylium into huge fungi, a few per half minute.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most huge fungi grown per window at levels 1, 2 and 3.", impact = "Higher values grow nether forests faster.")
    int[] fungiPerWindowByLevel = {1, 2, 3};
    @ConfigDoc(value = "Length of the window the fungus count resets after, in milliseconds.", impact = "Lower values let fungi grow more often.")
    long windowMillis = 30_000L;
    @ConfigDoc(value = "Spots looked at for a fungus each pulse, every five seconds.", impact = "Higher values find lone fungi sooner, at a little more work.")
    int samplesPerPulse = 48;
  }
}
