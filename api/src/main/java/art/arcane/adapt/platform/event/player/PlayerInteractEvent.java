package art.arcane.adapt.platform.event.player;

import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.Cancellable;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;
import java.util.function.Predicate;

/**
 * Click on air or a block, or physical trigger. Cancellation follows Bukkit: the event counts as cancelled when
 * the block use is denied, and a platform posts air clicks with the block use denied, so an untouched air click
 * reports cancelled as on Bukkit, and handlers that ignore cancelled events skip it. {@link #isUseDenied()} is the
 * relevant use (the block use when a block was clicked, else the item use). {@code setCancelled(true)} denies
 * both; {@code setCancelled(false)} resets denied uses to DEFAULT. Mutable: block use, item use.
 */
@ApiStatus.AvailableSince("1.0.0")
public class PlayerInteractEvent extends AdaptEvent implements Cancellable {
  private final PlayerRef player;
  private final InteractAction action;
  private final Hand hand;
  private final ItemRef item;
  private final BlockRef clickedBlock;
  private final BlockFace clickedFace;
  private final Vec3 clickedPosition;
  private final boolean blockWithheld;
  private Boolean withheldOnArrival;
  private UseResult useBlock;
  private UseResult useItem;

  public PlayerInteractEvent(PlayerRef player, InteractAction action, Hand hand, ItemRef item, BlockRef clickedBlock,
                             BlockFace clickedFace, Vec3 clickedPosition, UseResult useBlock, UseResult useItem) {
    this(player, action, hand, item, clickedBlock, clickedFace, clickedPosition, useBlock, useItem, false);
  }

  private PlayerInteractEvent(PlayerRef player, InteractAction action, Hand hand, ItemRef item, BlockRef clickedBlock,
                              BlockFace clickedFace, Vec3 clickedPosition, UseResult useBlock, UseResult useItem,
                              boolean blockWithheld) {
    this.player = Objects.requireNonNull(player, "player");
    this.action = Objects.requireNonNull(action, "action");
    this.hand = hand;
    this.item = item;
    this.clickedBlock = clickedBlock;
    this.clickedFace = clickedFace;
    this.clickedPosition = clickedPosition;
    this.blockWithheld = blockWithheld;
    this.useBlock = useBlock == null ? UseResult.DEFAULT : useBlock;
    this.useItem = useItem == null ? UseResult.DEFAULT : useItem;
  }

  /** The player who clicked. */
  public PlayerRef player() {
    return player;
  }

  /** What kind of click this is. */
  public InteractAction action() {
    return action;
  }

  /** Hand used, or null for physical actions. */
  public Hand hand() {
    return hand;
  }

  /** Item in that hand; empty or null when none. */
  public ItemRef item() {
    return item;
  }

  /** The block clicked or stepped on, or null for a click on air. */
  public BlockRef clickedBlock() {
    return clickedBlock;
  }

  /** Face of the clicked block, or null when no face applies. */
  public BlockFace clickedFace() {
    return clickedFace;
  }

  /** Exact hit position on the block, or null. */
  public Vec3 clickedPosition() {
    return clickedPosition;
  }

  /** True when a block was clicked or stepped on. */
  public boolean hasBlock() {
    return clickedBlock != null;
  }

  /**
   * True for a click on air that stands in for one on a block whose use was denied, such as the block behind a clicked
   * creature. The block in sight is not what the player clicked, so a handler must not act on it.
   */
  public boolean blockWithheld() {
    return blockWithheld;
  }

  /** Resolve the arrival verdict once for this copy of the click, before a handler can change either use. */
  @ApiStatus.Internal
  public final boolean withheldOnArrival(Predicate<PlayerInteractEvent> resolve) {
    if (withheldOnArrival == null) {
      withheldOnArrival = resolve.test(this);
    }
    return withheldOnArrival;
  }

  /** True when the hand holds a non-empty item. */
  public boolean hasItem() {
    return item != null && !item.isEmpty();
  }

  /** Whether the clicked block reacts, such as a door opening or a chest showing its inventory. */
  public UseResult useBlock() {
    return useBlock;
  }

  /** Sets the block use; {@link UseResult#DENY} stops it. */
  public void setUseBlock(UseResult result) {
    this.useBlock = Objects.requireNonNull(result, "result");
  }

  /** Whether the held item is used, such as placing a block or throwing a pearl. */
  public UseResult useItem() {
    return useItem;
  }

  /** Sets the item use; {@link UseResult#DENY} stops it. */
  public void setUseItem(UseResult result) {
    this.useItem = Objects.requireNonNull(result, "result");
  }

  /** True when the block use is denied. */
  @Override
  public boolean isCancelled() {
    return useBlock == UseResult.DENY;
  }

  /** The use this click is about is denied: the block use when a block was clicked, else the item use. */
  public boolean isUseDenied() {
    return clickedBlock != null ? useBlock == UseResult.DENY : useItem == UseResult.DENY;
  }

  /**
   * True when this click starts a use of the held item, such as drawing a bow or raising a shield: a right click on
   * air or a block whose item use is not denied. The block use and {@link #isCancelled()} do not matter, so a right
   * click on a block whose use was denied still starts it. A handler reading this needs {@code ReceiveCancelledEvents}.
   */
  public boolean startsItemUse() {
    return action.isRightClick() && useItem != UseResult.DENY;
  }

  /**
   * {@link #startsItemUse()} for a click no block took: a right click on air, or on a block whose use was denied.
   * Paper posts a right click at the air as a click on the block its own ray ends on, with the block use denied, so a
   * use meant only for the air reads this. A handler reading this needs {@code ReceiveCancelledEvents}.
   */
  public boolean startsAirItemUse() {
    return startsItemUse() && (clickedBlock == null || useBlock == UseResult.DENY);
  }

  /** This right click on a block as a click on air, for handlers that may use the item but not the block. */
  @ApiStatus.Internal
  public PlayerInteractEvent withoutBlock() {
    PlayerInteractEvent air = new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, hand, item, null, null, null,
        UseResult.DENY, useItem, true);
    air.setDispatchId(dispatchId());
    air.setDispatchCancelled(this::dispatchCancelled);
    return air;
  }

  /** {@code true} denies both uses; {@code false} resets each denied use to {@link UseResult#DEFAULT}. */
  @Override
  public void setCancelled(boolean cancelled) {
    if (cancelled) {
      useBlock = UseResult.DENY;
      useItem = UseResult.DENY;
      return;
    }
    if (useBlock == UseResult.DENY) {
      useBlock = UseResult.DEFAULT;
    }
    if (useItem == UseResult.DENY) {
      useItem = UseResult.DEFAULT;
    }
  }
}
