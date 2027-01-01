package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Pickaxe, first ability: mining a trap Trap Sense shows you, sneaking with a pickaxe, takes it as an
 * item without setting it off: tripwires and pressure plates, then empty trapped chests, then sculk sensors and
 * shriekers.
 */
public final class BurglarsPick extends PairAbility<BurglarsPick.Config> {
  private static final long SCAN_MILLIS = 600L;
  private static final int SCAN_RADIUS = 6;
  private static final int MARK_TICKS = 16;
  private final Map<UUID, Long> nextScan = new ConcurrentHashMap<>();

  public BurglarsPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tripwire_hook"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= getConfig().sculkFromLevel ? 3 : level >= getConfig().chestsFromLevel ? 2 : 1, 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isSneaking() || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextScan.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextScan.put(player.uuid(), now + SCAN_MILLIS);
    TrapLift.outline(this, getId().toString(), player, SCAN_RADIUS, (BlockRef block) -> liftable(player, block, level),
        TrapLift.LIFTABLE, MARK_TICKS);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      MarkPort.current().clearViewer(getId().toString(), e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    nextScan.remove(e.player().uuid());
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.isCancelled() || e.protectionProbe() || level <= 0 || !player.isSneaking()
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || !liftable(player, e.block(), level)) {
      return;
    }
    if (fire(player, null, e.block().center(), false, e.block())) {
      e.setCancelled(true);
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND || e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.isUseDenied()
        || e.isCancelled() || e.clickedBlock() == null) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    BlockRef trap = e.clickedBlock();
    if (level > 0 && player.isSneaking() && ItemKinds.isPickaxe(player.inventory().mainHand())
        && liftable(player, trap, level) && canInteract(player, trap.location())
        && fire(player, null, trap.center(), false, trap)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    if (block == null || !liftable(use.player(), block, use.level())
        || !TrapLift.mayLift(this, use.player(), block)) {
      return Outcome.MISSED;
    }
    cue(block.center(), FxCue.of(StealthDeclarations.cue("pry")), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx.sound(Sounds.BLOCK_TRIPWIRE_DETACH, 0.28F, 0.9F));
    TrapLift.lift(use.player(), block);
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    nextScan.clear();
    MarkPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  private boolean liftable(PlayerRef player, BlockRef block, int level) {
    Id type = block.type();
    if (TrapLift.wireOrPlate(type)) {
      return true;
    }
    if (level >= getConfig().chestsFromLevel && TrapLift.CHESTS.contains(type.path())) {
      return TrapLift.empty(block);
    }
    return level >= getConfig().sculkFromLevel && TrapLift.sculk(type, player.inventory().mainHand());
  }

  @ConfigDescription("Lift wires and pressure plates without triggering them. Higher ranks also lift empty trapped chests and, with Silk Touch, sculk sensors and shriekers.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which empty trapped chests are lifted too.", impact = "Lower values unlock it sooner.")
    int chestsFromLevel = 2;
    @ConfigDoc(value = "Level from which sculk sensors and shriekers are lifted too, with a Silk Touch pickaxe.", impact = "Lower values unlock it sooner.")
    int sculkFromLevel = 3;
  }
}
