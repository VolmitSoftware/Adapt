package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A lasting look on single blocks: an anchor per block where anchors exist, else a timed cue per block keyed by its
 * position, ended early with a clear. Each owner keeps at most {@code perOwner}; the oldest look goes first.
 */
final class BlockOverlays {
  private static final AtomicInteger STAMPS = new AtomicInteger();
  private final ContentComponent owner;
  private final Id channel;
  private final Id cue;
  private final int perOwner;
  private final Map<BlockRef, Shown> shown = new ConcurrentHashMap<>();
  private final Map<UUID, Deque<BlockRef>> order = new ConcurrentHashMap<>();

  /** One block's look: its anchor, or null for a timed cue, and who it belongs to. */
  private record Shown(@Nullable Anchor anchor, @Nullable PlayerRef cause, UUID player) {
  }

  BlockOverlays(ContentComponent owner, Id channel, Id cue, int perOwner) {
    this.owner = owner;
    this.channel = channel;
    this.cue = cue;
    this.perOwner = perOwner;
  }

  /** Shows the look with {@code args} on {@code block} for {@code ticks}, replacing any it had. */
  synchronized void show(PlayerRef player, BlockRef block, FxArgs args, int ticks) {
    remove(block);
    FxArgs timed = FxArgs.builder(args).integer("ticks", ticks).build();
    AnchorPort anchors = AnchorPort.current();
    Anchor anchor = null;
    if (anchors.available()) {
      anchor = anchors.place(block.center(), new AnchorSpec(channel, key(block), new FxCue(cue, timed), ticks, false))
          .orElse(null);
      if (anchor == null) {
        return;
      }
    } else {
      Fx.cue(owner, block.center(), new FxCue(cue, FxArgs.builder(timed).text("key", key(block))
          .integer("stamp", STAMPS.incrementAndGet()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> {
          });
    }
    shown.put(block, new Shown(anchor, player, player.uuid()));
    Deque<BlockRef> blocks = order.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>());
    blocks.addLast(block);
    while (blocks.size() > perOwner) {
      remove(blocks.peekFirst());
    }
  }

  /** Ends the look on {@code block}, when it has one. */
  synchronized void remove(@Nullable BlockRef block) {
    Shown look = block == null ? null : shown.remove(block);
    if (look == null) {
      return;
    }
    Deque<BlockRef> blocks = order.get(look.player());
    if (blocks != null) {
      blocks.remove(block);
      if (blocks.isEmpty()) {
        order.remove(look.player());
      }
    }
    if (look.anchor() != null) {
      look.anchor().remove();
      return;
    }
    Fx.cue(owner, block.center(), new FxCue(cue, FxArgs.builder().text("key", key(block))
            .integer("stamp", STAMPS.incrementAndGet()).flag("clear", true).build()), FxPriority.AMBIENT, FxKind.AESTHETIC,
        look.cause(), (FxEmitter fallback) -> {
        });
  }

  /** Forgets {@code block}'s look once it ran out by itself. */
  synchronized void expire(BlockRef block) {
    Shown look = shown.remove(block);
    if (look != null) {
      Deque<BlockRef> blocks = order.get(look.player());
      if (blocks != null) {
        blocks.remove(block);
      }
    }
  }

  boolean has(BlockRef block) {
    return shown.containsKey(block);
  }

  int count(UUID player) {
    Deque<BlockRef> blocks = order.get(player);
    return blocks == null ? 0 : blocks.size();
  }

  static String key(BlockRef block) {
    return block.x() + ":" + block.y() + ":" + block.z();
  }
}
