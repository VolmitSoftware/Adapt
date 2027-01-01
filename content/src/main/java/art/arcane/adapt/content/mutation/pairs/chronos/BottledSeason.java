package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

/**
 * Chronos leading Herbalism, second ability: a chrono bottle spends stored time on a composter, which fills, from
 * level 2 on a beehive, which comes up full of honey, and from level 3 on a sapling, which grows into a tree.
 */
public final class BottledSeason extends PairAbility<BottledSeason.Config> {
  private static final Id COMPOSTER = Id.minecraft("composter");
  private static final Id BEEHIVE = Id.minecraft("beehive");
  private static final Id BEE_NEST = Id.minecraft("bee_nest");

  public BottledSeason(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honeycomb"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(cost(level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.isCancelled() || e.action() != InteractAction.RIGHT_CLICK_BLOCK || clicked == null || e.hand() == null
        || AuraKit.stored(player, e.hand()) <= 0D || getActiveLevel(player) <= 0 || !AuraKit.bottles(player)
        || !ripens(clicked, getActiveLevel(player)) || !UseDebounce.mayUse(e)) {
      return;
    }
    if (fire(player, null, clicked.location(), Mutations.farmed(clicked), e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    BlockRef block = e == null ? null : e.clickedBlock();
    if (block == null || e.hand() == null || !ripens(block, use.level()) || !canBlockPlace(player, block.location())
        || !AuraKit.spend(player, e.hand(), cost(use.level()))) {
      return Outcome.MISSED;
    }
    Id type = block.type();
    BlockStateRef state = block.state();
    if (TimePort.current().blocksAvailable() && season(player, block, type)) {
      ChronosTimeInABottle.treeFlourishFx(this, block.location(), player);
      return Outcome.INSTANT;
    }
    if (COMPOSTER.equals(type)) {
      block.setState(state.with("level", "8"), true);
    } else if (BEEHIVE.equals(type) || BEE_NEST.equals(type)) {
      block.setState(state.with("honey_level", "5"), true);
    } else {
      for (int tries = 0; tries < getConfig().saplingTries && block.type().equals(type); tries++) {
        block.applyBoneMeal(BlockFace.UP);
      }
    }
    ChronosTimeInABottle.treeFlourishFx(this, block.location(), player);
    return Outcome.INSTANT;
  }

  /**
   * Where block time is real: a sapling runs real extra random ticks under a clock ring and only falls back to bone
   * meal if it is still a sapling when the time runs out; composters and hives step up one level at a time.
   */
  private boolean season(PlayerRef player, BlockRef block, Id type) {
    Loc at = block.location().add(0.5D, 0.5D, 0.5D);
    if (COMPOSTER.equals(type) || BEEHIVE.equals(type) || BEE_NEST.equals(type)) {
      String property = COMPOSTER.equals(type) ? "level" : "honey_level";
      int top = COMPOSTER.equals(type) ? 8 : 5;
      String current = block.state().property(property);
      int from = current == null ? 0 : Integer.parseInt(current);
      for (int value = from + 1; value <= top; value++) {
        int step = value;
        AdaptApi.scheduler().runAt(block.location(), () -> {
          if (block.type().equals(type)) {
            block.setState(block.state().with(property, String.valueOf(step)), true);
            ChronosFidelity.accent(this, at, ChronosCues.ACCEL, FxArgs.EMPTY, player);
          }
        }, Math.max(1, (step - from) * Math.max(1, 20 / Math.max(1, top - from))));
      }
      return true;
    }
    int ticks = Math.max(20, getConfig().saplingTicks);
    if (!ChronosFidelity.accelerate(block, getConfig().saplingFactor, ticks)) {
      return false;
    }
    ChronosFidelity.accent(this, at, ChronosCues.AURA, FxArgs.builder().number("radius", 1D).build(), player);
    AdaptApi.scheduler().runAt(block.location(), () -> {
      for (int tries = 0; tries < getConfig().saplingTries && block.type().equals(type); tries++) {
        block.applyBoneMeal(BlockFace.UP);
      }
    }, ticks + 1);
    return true;
  }

  private double cost(int level) {
    return getConfig().chargeSeconds / Math.max(1, byLevel(getConfig().usesPerChargeByLevel, level));
  }

  private boolean ripens(BlockRef block, int level) {
    Id type = block.type();
    if (COMPOSTER.equals(type)) {
      String fill = block.state().property("level");
      return fill != null && Integer.parseInt(fill) < 8;
    }
    if (BEEHIVE.equals(type) || BEE_NEST.equals(type)) {
      String honey = block.state().property("honey_level");
      return level >= getConfig().hiveLevel && honey != null && Integer.parseInt(honey) < 5;
    }
    return level >= getConfig().saplingLevel && type.path().endsWith("_sapling");
  }

  @ConfigDescription("A chrono bottle fills composters, beehives and grows saplings.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stored seconds that make one bottle charge.", impact = "Higher values make each use dearer.")
    double chargeSeconds = 60D;
    @ConfigDoc(value = "Uses one bottle charge pays for at levels 1, 2 and 3.", impact = "Higher values make each use cheaper.")
    int[] usesPerChargeByLevel = {3, 6, 9};
    @ConfigDoc(value = "Lowest level that works on beehives.", impact = "Lower values unlock hives sooner.")
    int hiveLevel = 2;
    @ConfigDoc(value = "Lowest level that works on saplings.", impact = "Lower values unlock saplings sooner.")
    int saplingLevel = 3;
    @ConfigDoc(value = "Bone meal tries spent growing one sapling.", impact = "Higher values grow stubborn saplings more surely.")
    int saplingTries = 12;
    @ConfigDoc(value = "Tick rate a sapling runs at while the bottle speeds it up, where block time can be sped up.", impact = "Higher values grow it sooner; the server cap still applies.")
    double saplingFactor = 64D;
    @ConfigDoc(value = "Ticks a sapling is sped up for before bone meal finishes the job, where block time can be sped up.", impact = "Higher values give real growth more time.")
    int saplingTicks = 40;
  }
}
