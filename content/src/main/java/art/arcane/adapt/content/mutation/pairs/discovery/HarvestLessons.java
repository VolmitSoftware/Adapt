package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Discovery leading Herbalism, second ability: ripe crops that grew on their own drop experience when you harvest
 * them, by hand, by Harvest and Replant or by a whole Harvest Moon sweep. Bone-mealed and Adapt-grown crops pay nothing.
 */
public final class HarvestLessons extends PairAbility<HarvestLessons.Config> {
  static final Id CUE = Id.adapt("discovery/harvest_lessons");
  private static final long MINUTE = 60_000L;

  private final Map<UUID, Bank> banks = playerState();
  private final Map<UUID, Click> clicks = playerState();
  private Subscription sweeps = Subscription.NONE;

  public HarvestLessons(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  protected void onRuntimeActivated() {
    sweeps = HarvestMoon.onSweep(this::swept);
  }

  @Override
  public void unregister() {
    sweeps.cancel();
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(cropsPerPoint(level), 0), 1);
  }

  /** A ripe crop broken by hand. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    BlockRef crop = e.block();
    if (getActiveLevel(e.player()) > 0 && natural(crop)) {
      pay(e.player(), List.of(crop.center()), 1);
    }
  }

  /** Notes a natural ripe crop a right click may harvest, before Harvest and Replant or Harvest Moon act on it. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    BlockRef block = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || block == null || getActiveLevel(e.player()) <= 0) {
      return;
    }
    clicks.put(e.player().uuid(), new Click(block, block.type(), natural(block), AdaptApi.clock().tick(), new HashSet<>()));
  }

  /** A right click that left the noted crop no longer ripe harvested it; a sweep already counted it. */
  @Handle(priority = EventPriority.MONITOR)
  @ReceiveCancelledEvents
  public void after(PlayerInteractEvent e) {
    Click click = clicks.remove(e.player().uuid());
    BlockRef block = e.clickedBlock();
    if (click == null || block == null || !click.natural() || click.tick() != AdaptApi.clock().tick()
        || !click.block().pos().equals(block.pos()) || click.swept().contains(block.pos())
        || (click.type().equals(block.type()) && HerbalismHarvest.isMature(block))) {
      return;
    }
    pay(e.player(), List.of(block.center()), 1);
  }

  /** A Harvest Moon sweep pays for each natural crop it picked, once. */
  void swept(PlayerRef player, List<HarvestMoon.Pick> picks) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    Click click = clicks.get(player.uuid());
    List<Loc> rows = new ArrayList<>();
    for (HarvestMoon.Pick pick : picks) {
      if (click != null) {
        click.swept().add(pick.crop().pos());
      }
      if (!pick.farmed()) {
        rows.add(pick.crop().center());
      }
    }
    if (!rows.isEmpty()) {
      pay(player, rows, rows.size());
    }
  }

  /** A ripe crop of a growing kind, not bone-mealed, grown by Adapt or placed. */
  static boolean natural(BlockRef crop) {
    return HerbalismGrowables.isCrop(crop.type()) && HerbalismHarvest.isMature(crop) && !Mutations.farmedHarvest(crop);
  }

  /** Banks {@code crops} toward points and drops the whole points as orbs across {@code rows}, within the minute cap. */
  void pay(PlayerRef player, List<Loc> rows, int crops) {
    int level = getActiveLevel(player);
    if (level <= 0 || rows.isEmpty()) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Bank bank = banks.computeIfAbsent(player.uuid(), (UUID ignored) -> new Bank());
    int points;
    synchronized (bank) {
      if (now - bank.windowStart >= MINUTE) {
        bank.windowStart = now;
        bank.paid = 0;
      }
      bank.fraction += crops / cropsPerPoint(level);
      int whole = (int) Math.floor(bank.fraction);
      bank.fraction -= whole;
      points = Math.min(whole, Math.max(0, getConfig().maxPointsPerMinute - bank.paid));
      bank.paid += points;
    }
    if (points > 0) {
      fire(player, null, rows.get(rows.size() - 1), false, new Payout(rows, points));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Payout payout = context(Payout.class);
    PlayerRef player = use.player();
    if (payout == null || payout.points() <= 0) {
      return Outcome.MISSED;
    }
    int orbSize = Math.max(1, getConfig().maxOrbPoints);
    int left = payout.points();
    int orbs = 0;
    while (left > 0) {
      Loc at = payout.rows().get(orbs % payout.rows().size());
      int amount = Math.min(orbSize, left);
      at.world().spawnExperience(at.add(0D, 0.3D, 0D).position(), amount);
      left -= amount;
      orbs++;
    }
    Loc end = payout.rows().get(payout.rows().size() - 1);
    int motes = Math.min(getConfig().maxMotes, orbs);
    cue(end, new FxCue(CUE, FxArgs.builder().integer("points", payout.points()).integer("orbs", orbs).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.HAPPY_VILLAGER, motes, 0D, 0.4D, 0D, 0.2D, 0D)
            .sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.35F, 1.3F));
    addStat(player, "discovery.herbalism.harvest-lessons.points", payout.points());
    return Outcome.QUIET;
  }

  double cropsPerPoint(int level) {
    return Math.max(1D, byLevel(getConfig().cropsPerPointByLevel, level));
  }

  /** Whole points still owed as orbs, and where they pop up. */
  record Payout(List<Loc> rows, int points) {
  }

  /** A right-clicked crop as it stood before the click, and the crops a sweep in the same click counted. */
  private record Click(BlockRef block, Id type, boolean natural, long tick, Set<BlockPos> swept) {
  }

  /** Fractions of a point carried over, and the points paid in the current minute. */
  private static final class Bank {
    private double fraction;
    private long windowStart = Long.MIN_VALUE / 2;
    private int paid;
  }

  @ConfigDescription("Ripe crops that grew on their own drop experience when you harvest them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ripe natural crops per experience point at levels 1, 2 and 3; fractions carry over.", impact = "Lower values pay more experience per harvest.")
    double[] cropsPerPointByLevel = {3D, 2D, 1D};
    @ConfigDoc(value = "Most experience points paid in one minute.", impact = "Higher values let big farms pay more.")
    int maxPointsPerMinute = 600;
    @ConfigDoc(value = "Most points in one experience orb.", impact = "Lower values drop more, smaller orbs.")
    int maxOrbPoints = 7;
    @ConfigDoc(value = "Most green motes the plain effect shows for one payout.", impact = "Higher values show a fuller sparkle.")
    int maxMotes = 6;
  }
}
