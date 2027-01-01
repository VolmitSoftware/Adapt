package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Blocking, first ability: a shield raised at a run keeps most of the run's speed and the sprint, and
 * Slipstream's ramp holds while the guard is up. The speed rides the held shield's 26.x use_effects component, or the
 * USE_STRIDE kernel on modded clients, so the client predicts it; older servers keep only the ramp.
 */
public final class RunningGuard extends PairAbility<RunningGuard.Config> {
  static final Id CUE = Id.adapt("agility/running_guard");
  /** Names the player whose run stamped this stack; a marked stack anywhere else is cleaned on sight. */
  static final DataKey<String> MARK = DataKey.adapt("use_speed", DataCodecs.STRING);
  private final Map<UUID, Long> sprintEnded = playerState();
  private final Map<UUID, Stamp> stamps = playerState();
  private final Map<UUID, FxAttach> guards = playerState();

  public RunningGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedShareByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().sprintGraceMillis, 1), 2);
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    syncKernel(player, level);
    if (level <= 0) {
      endGuard(player);
      disarm(player);
    }
  }

  @Override
  public void unregister() {
    for (Stamp stamp : List.copyOf(stamps.values())) {
      endGuard(stamp.player());
      disarm(stamp.player());
    }
    MotionGrant.of(AgilityMotionIds.KERNEL_USE_SPEED).clear(getId());
    super.unregister();
  }

  /** Before Slipstream hears a sprint stop: a raised guard keeps the run. */
  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSprintEvent e) {
    if (!e.isSprinting() && guards.containsKey(e.player().uuid())) {
      holdRun(e.player(), AdaptApi.clock().millis() + getConfig().guardHoldMillis);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    PlayerRef player = e.player();
    if (e.isSprinting()) {
      sprintEnded.remove(player.uuid());
      if (getActiveLevel(player) > 0) {
        arm(player);
      }
      return;
    }
    if (!stamps.containsKey(player.uuid())) {
      return;
    }
    sprintEnded.put(player.uuid(), AdaptApi.clock().millis());
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isSprinting() && !guards.containsKey(player.uuid())) {
        disarm(player);
      }
    }, Math.max(1L, getConfig().sprintGraceMillis / 50L));
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    ItemRef item = e.item();
    PlayerRef player = e.player();
    if (!e.startsItemUse() || item == null || !BlockingShields.isShield(item) || guards.containsKey(player.uuid())
        || !atRun(player) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    arm(player);
    holdRun(player, AdaptApi.clock().millis() + getConfig().guardHoldMillis);
    FxAttach wake = Fx.attach(this, player, AgilityMoves.cue(CUE, this), FxKind.AESTHETIC, player);
    guards.put(player.uuid(), wake);
    if (!wake.active()) {
      plainWake(player);
    }
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    if (guards.isEmpty()) {
      return;
    }
    PlayerRef player = e.player();
    FxAttach wake = guards.get(player.uuid());
    if (wake == null) {
      return;
    }
    if (!player.isBlocking() && !player.isHandRaised()) {
      endGuard(player);
      return;
    }
    holdRun(player, AdaptApi.clock().millis() + getConfig().guardHoldMillis);
    if (!wake.active() && AdaptApi.clock().tick() % getConfig().plainPuffTicks == 0L) {
      plainWake(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerStopUsingItemEvent e) {
    PlayerRef player = e.player();
    if (!guards.containsKey(player.uuid())) {
      return;
    }
    endGuard(player);
    if (!player.isSprinting()) {
      disarm(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    shift(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    shift(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    disarm(e.player());
    clean(e.itemDrop());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(InventoryClickEvent e) {
    disarm(e.player());
    for (ItemRef moved : new ItemRef[]{e.currentItem(), e.cursor()}) {
      if (marked(moved)) {
        clear(moved);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    endGuard(e.player());
    disarm(e.player());
    for (ItemRef drop : e.drops()) {
      if (marked(drop)) {
        clear(drop);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    endGuard(e.player());
    disarm(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    endGuard(e.player());
    disarm(e.player());
    sprintEnded.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    scrub(e.player().inventory(), null);
    syncKernel(e.player(), getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    scrub(e.player().inventory(), stamps.get(e.player().uuid()));
    if (e.inventory() != null) {
      scrub(e.inventory(), null);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPickupItemEvent e) {
    clean(e.item());
  }

  /** Whether the player runs now or stopped running within the grace window. */
  boolean atRun(PlayerRef player) {
    if (player.isSprinting()) {
      return true;
    }
    Long ended = sprintEnded.get(player.uuid());
    return ended != null && AdaptApi.clock().millis() - ended <= getConfig().sprintGraceMillis;
  }

  /** Whether the player's guard is up and carrying the run. */
  boolean guarding(PlayerRef player) {
    return guards.containsKey(player.uuid());
  }

  /** Stamps every shield in the player's hands with the level's speed share and arms the kernel; once per run. */
  void arm(PlayerRef player) {
    int level = getActiveLevel(player);
    PlayerInventoryRef inventory = player.inventory();
    boolean main = BlockingShields.isShield(inventory.mainHand());
    boolean off = BlockingShields.isShield(inventory.offHand());
    if (level <= 0 || (!main && !off) || stamps.containsKey(player.uuid())) {
      return;
    }
    double share = byLevel(getConfig().speedShareByLevel, level);
    int slot = inventory.heldSlot();
    if (main) {
      ItemRef shield = inventory.mainHand();
      main = stamp(player, shield, share);
      inventory.setItem(slot, shield);
    }
    if (off) {
      ItemRef shield = inventory.offHand();
      off = stamp(player, shield, share);
      inventory.setOffHand(shield);
    }
    stamps.put(player.uuid(), new Stamp(player, main, slot, off));
    MotionGrant.of(AgilityMotionIds.KERNEL_USE_SPEED).arm(player, true);
  }

  private boolean stamp(PlayerRef player, ItemRef shield, double share) {
    if (!UseTimePort.current().stampUseEffects(shield, share, true)) {
      return false;
    }
    shield.data().set(MARK, player.uuid().toString());
    return true;
  }

  /** Takes the player's stamps off the stacks they were written to and disarms the kernel. */
  void disarm(PlayerRef player) {
    Stamp stamp = stamps.remove(player.uuid());
    if (stamp == null) {
      return;
    }
    MotionGrant.of(AgilityMotionIds.KERNEL_USE_SPEED).arm(player, false);
    PlayerInventoryRef inventory = player.inventory();
    if (stamp.main()) {
      ItemRef shield = inventory.item(stamp.mainSlot());
      if (marked(shield)) {
        clear(shield);
        inventory.setItem(stamp.mainSlot(), shield);
      }
    }
    if (stamp.off()) {
      ItemRef shield = inventory.offHand();
      if (marked(shield)) {
        clear(shield);
        inventory.setOffHand(shield);
      }
    }
  }

  /** The held stacks change after these events: the stamps come off now and a running player is stamped again next tick. */
  private void shift(PlayerRef player) {
    endGuard(player);
    disarm(player);
    if (player.isSprinting() && getActiveLevel(player) > 0) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isSprinting()) {
          arm(player);
        }
      }, 1L);
    }
  }

  private void endGuard(PlayerRef player) {
    FxAttach wake = guards.remove(player.uuid());
    if (wake == null) {
      return;
    }
    wake.end();
    holdRun(player, 0L);
  }

  private static void holdRun(PlayerRef player, long untilMillis) {
    Slipstream stream = AgilityMoves.slipstream();
    if (stream != null) {
      stream.holdRun(player.uuid(), untilMillis);
    }
  }

  /** Cleans every marked stack in {@code inventory} except the ones {@code own} stamped. */
  private void scrub(InventoryRef inventory, Stamp own) {
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (!marked(item) || (own != null && own.main() && own.mainSlot() == slot)) {
        continue;
      }
      clear(item);
      inventory.setItem(slot, item);
    }
    if (inventory instanceof PlayerInventoryRef hands && marked(hands.offHand()) && (own == null || !own.off())) {
      ItemRef off = hands.offHand();
      clear(off);
      hands.setOffHand(off);
    }
  }

  private void clean(ItemEntityRef entity) {
    if (entity == null) {
      return;
    }
    ItemRef item = entity.item();
    if (marked(item)) {
      clear(item);
      entity.setItem(item);
    }
  }

  static boolean marked(ItemRef item) {
    return item != null && !item.isEmpty() && item.data().has(MARK);
  }

  private static void clear(ItemRef item) {
    UseTimePort.current().clearUseEffects(item);
    item.data().remove(MARK);
  }

  private void syncKernel(PlayerRef player, int level) {
    MotionTuning tuning = level <= 0 ? MotionTuning.ofLevel(0)
        : new MotionTuning(level, Map.of("share", byLevel(getConfig().speedShareByLevel, level), "sprint", 1D));
    MotionGrant.of(AgilityMotionIds.KERNEL_USE_SPEED).sync(player, getId(), tuning);
  }

  private void plainWake(PlayerRef player) {
    Fx.now(this, player, FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .particle(Particles.CLOUD, 2, 0D, 0.1D, 0D, 0.15D, 0.01D)
        .particle(Particles.dust(SkillMaterial.AGILITY_AIR, 0.6F), 3, 0D, 1.1D, 0D, 0.2D, 0D);
  }

  /** The hands a run stamped: the main hand's slot when it held the shield, and the off hand. */
  private record Stamp(PlayerRef player, boolean main, int mainSlot, boolean off) {
  }

  @ConfigDescription("A shield raised at a run keeps most of your speed and your sprint, and Slipstream's ramp holds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your run speed kept with the shield raised at levels 1, 2 and 3.", impact = "Higher values guard at closer to full speed.")
    double[] speedShareByLevel = {0.65D, 0.8D, 1.0D};
    @ConfigDoc(value = "How long after a sprint ends a raise still counts as at a run, in milliseconds.", impact = "Higher values forgive a late raise.")
    long sprintGraceMillis = 500L;
    @ConfigDoc(value = "How long each check of a raised guard keeps Slipstream's ramp, in milliseconds.", impact = "Higher values keep the ramp through short gaps in movement updates.")
    long guardHoldMillis = 750L;
    @ConfigDoc(value = "Ticks between the cloud puffs players without the Adapt client see while the guard runs.", impact = "Lower values puff more often.")
    long plainPuffTicks = 10L;
  }
}
