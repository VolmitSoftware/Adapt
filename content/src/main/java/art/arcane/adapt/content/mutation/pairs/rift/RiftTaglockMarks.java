package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.ItemArt;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.rift.RiftEnderTaglock;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Taglock pearls for targets Ender Taglock does not tag itself: an ore, a log or your own golem. A plain pearl is
 * marked with a kind and a target, and throwing a marked pearl is caught before vanilla launches it.
 */
final class RiftTaglockMarks {
  static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final DataKey<String> MARK = DataKey.adapt("rift_taglock_mark", DataCodecs.STRING);
  private static final DataKey<String> TAGLOCK = DataKey.adapt(RiftEnderTaglock.TARGET_KEY_NAME, DataCodecs.STRING);
  private static final String SEPARATOR = "|";

  private RiftTaglockMarks() {
  }

  /** An ender pearl that carries no binding, no Ender Taglock target and no mark. */
  static boolean isPlainPearl(@Nullable ItemRef item) {
    return ItemKinds.isItem(item) && ENDER_PEARL.equals(item.type()) && !BoundEnderPearl.isBindableItem(item)
        && item.data().get(TAGLOCK) == null && item.data().get(MARK) == null;
  }

  /** A plain pearl, or one already marked as {@code kind}, which a new tag of that kind replaces. */
  static boolean isTaggable(@Nullable ItemRef item, String kind) {
    return isPlainPearl(item) || target(item, kind) != null;
  }

  /** Turns the marked pearls in {@code hand} back into plain pearls, for a mark whose target is gone. */
  static void clear(PlayerRef player, Hand hand, ItemRef stack) {
    player.inventory().setHand(hand, AdaptApi.platform().host().items().create(ENDER_PEARL, Math.max(1, stack.amount())));
  }

  /** The target a pearl marked as {@code kind} carries, or null for any other item. */
  static @Nullable String target(@Nullable ItemRef item, String kind) {
    if (!ItemKinds.isItem(item) || !RiftEnderTaglock.taglockKind(item)) {
      return null;
    }
    String mark = item.data().get(MARK);
    String prefix = kind + SEPARATOR;
    return mark != null && mark.startsWith(prefix) ? mark.substring(prefix.length()) : null;
  }

  /** The held pearl a right click throws, when the click is a throw. */
  static @Nullable ItemRef thrown(PlayerInteractEvent e) {
    InteractAction action = e.action();
    Hand hand = e.hand();
    if (hand == null || (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK)) {
      return null;
    }
    return e.player().inventory().hand(hand);
  }

  /** Swaps one plain pearl from the main hand for a pearl marked as {@code kind} with {@code target}. */
  static void tag(PlayerRef player, String kind, String target, String name, String targetName) {
    ItemRef pearl = RiftEnderTaglock.taglockBase();
    pearl.data().set(MARK, kind + SEPARATOR + target);
    pearl.setDisplayName(TextFormat.LIGHT_PURPLE + name);
    pearl.setLore(List.of(
        TextFormat.GRAY + Text.key("adapt.rift.ender_taglock.target").with("target", TextFormat.WHITE + targetName).resolve(),
        TextFormat.DARK_GRAY + Text.key("adapt.rift.ender_taglock.throw").resolve()));
    ItemArt.applyLook(pearl, "rift-ender-taglock");
    ItemRef hand = player.inventory().mainHand();
    if (hand.amount() <= 1) {
      player.inventory().setMainHand(pearl);
      return;
    }
    hand.setAmount(hand.amount() - 1);
    player.inventory().setMainHand(hand);
    give(player, pearl);
  }

  /** Uses up one pearl from the stack in {@code hand}. */
  static void spend(PlayerRef player, Hand hand, ItemRef stack) {
    if (stack.amount() <= 1) {
      player.inventory().setHand(hand, AdaptApi.platform().host().items().empty());
      return;
    }
    stack.setAmount(stack.amount() - 1);
    player.inventory().setHand(hand, stack);
  }

  /** Puts {@code item} in the inventory, dropping what does not fit at the player's feet. */
  static void give(PlayerRef player, ItemRef item) {
    for (ItemRef left : player.inventory().addItem(item)) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  /** A block as a mark target: its world and coordinates. */
  static String block(BlockRef block) {
    return block.world().uid() + SEPARATOR + block.x() + SEPARATOR + block.y() + SEPARATOR + block.z();
  }

  /** The block a mark target names, when it is in the player's world. */
  static @Nullable BlockRef block(PlayerRef player, String target) {
    String[] parts = target.split("\\Q" + SEPARATOR + "\\E");
    if (parts.length != 4 || !player.world().uid().toString().equals(parts[0])) {
      return null;
    }
    try {
      return player.world().blockAt(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
    } catch (NumberFormatException e) {
      return null;
    }
  }

  /** A block or entity type as the pearl's lore names it. */
  static String displayName(Id type) {
    return Format.capitalizeWords(type.path().replace('_', ' '));
  }
}
