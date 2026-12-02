package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Blocking, first ability: a shield you craft can roll Masterwork, and a Masterwork shield widens
 * Perfect Guard's window by its Masterwork points.
 */
public final class TunedShield extends PairAbility<TunedShield.Config> {
  static final Id SHIELD = Id.minecraft("shield");
  private final BlockingParry parry = new BlockingParry(this, playerState());
  private final BatchRoll rolls = new BatchRoll((PlayerRef player, ItemRef shield) ->
      getActiveLevel(player) > 0 ? Forging.roll(player, shield, 1D, ThreadLocalRandom.current()::nextDouble) : shield);

  public TunedShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().ticksPerStepByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().maxTicksByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    if (BlockingShields.isShield(e.currentItem()) && getActiveLevel(e.player()) > 0) {
      rolls.craft(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareItemCraftEvent e) {
    rolls.prepare(e);
  }

  @Override
  protected void onRuntimeActivated() {
    parry.listen();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    parry.raise(e);
    announceWindow(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef player = e.player();
    AdaptApi.scheduler().runEntity(player, () -> announceWindow(player), 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    AdaptApi.scheduler().runEntity(player, () -> announceWindow(player), 1L);
  }

  /** Tells the client how wide Perfect Guard's window is for the next raise of the shield in hand. */
  private void announceWindow(PlayerRef player) {
    ClientStatePort client = ClientStatePort.current();
    int level = getActiveLevel(player);
    if (level <= 0 || !client.renders(player)) {
      return;
    }
    BlockingPerfectGuard guard = PairAbility.owned(BlockingPerfectGuard.ID, BlockingPerfectGuard.class);
    int guardLevel = guard == null ? 0 : Parents.level(player, BlockingPerfectGuard.ID);
    int extra = extraTicks(shield(player), level);
    if (guardLevel > 0 && extra > 0) {
      client.guardWindow(player, (int) (guard.getWindowMillis(guardLevel) / 50L) + extra);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef defender)) {
      return;
    }
    int level = getActiveLevel(defender);
    if (level <= 0 || extraTicks(shield(defender), level) <= 0) {
      return;
    }
    fire(defender, null, defender.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef defender = use.player();
    BlockingPerfectGuard guard = PairAbility.owned(BlockingPerfectGuard.ID, BlockingPerfectGuard.class);
    int guardLevel = guard == null ? 0 : Parents.level(defender, BlockingPerfectGuard.ID);
    int extra = extraTicks(shield(defender), use.level());
    if (e == null || guardLevel <= 0 || extra <= 0) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    long window = guard.getWindowMillis(guardLevel);
    if (parry.timed(defender, window, now) || !parry.timed(defender, window + (extra * 50L), now)
        || !BlockingParry.faces(defender, e.damager(), getConfig().minFacingAlignment)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    parry.consume(defender);
    BlockingPerfectGuard.parryFlash(this, defender);
    return Outcome.INSTANT;
  }

  /** The extra parry ticks a shield's Masterwork points give at {@code level}. */
  int extraTicks(ItemRef shield, int level) {
    int steps = Forging.points(shield) / Math.max(1, getConfig().pointsPerStep);
    return Math.min(byLevel(getConfig().maxTicksByLevel, level), steps * byLevel(getConfig().ticksPerStepByLevel, level));
  }

  private static ItemRef shield(PlayerRef player) {
    ItemRef off = player.inventory().offHand();
    return BlockingShields.isShield(off) ? off : player.inventory().mainHand();
  }

  @ConfigDescription("Shields you craft roll Masterwork, and a Masterwork shield widens Perfect Guard's timing window.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra parry ticks per step of Masterwork points at levels 1, 2 and 3.", impact = "Higher values widen the window faster.")
    int[] ticksPerStepByLevel = {1, 1, 2};
    @ConfigDoc(value = "Most extra parry ticks at levels 1, 2 and 3.", impact = "Higher values allow a wider window.")
    int[] maxTicksByLevel = {4, 6, 8};
    @ConfigDoc(value = "Masterwork points per step.", impact = "Lower values widen the window with smaller bonuses.")
    int pointsPerStep = 50;
    @ConfigDoc(value = "How squarely the attacker must face the shield, from -1 to 1, as Perfect Guard asks.", impact = "Higher values need the hit to come more from the front.")
    double minFacingAlignment = 0.15D;

    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_500L, 1_500L};
    }
  }
}
