package art.arcane.adapt.engine.data;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.world.BlockSlice;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Per-block world data the framework reads and writes: diminishing XP earnings, placement provenance, block owners and
 * the block ledger (placement owner, grown crop, tool build cost). On Bukkit it is backed by the mantle-based
 * {@code WorldData}; the neutral fallback stores nothing, so every block reads as untouched and natural.
 */
public interface WorldDataPort {
  WorldDataPort NONE = new WorldDataPort() {
    @Override
    public double reportEarnings(BlockRef block) {
      return 1D;
    }

    @Override
    public double getEarningsMultiplier(BlockRef block) {
      return 1D;
    }

    @Override
    public Placement placement(BlockRef block) {
      return null;
    }

    @Override
    public void setPlacement(BlockRef block, Placement placement) {
    }

    @Override
    public void clearPlacement(BlockRef block) {
    }

    @Override
    public UUID blockOwner(BlockRef block) {
      return null;
    }

    @Override
    public void setBlockOwner(BlockRef block, UUID owner) {
    }

    @Override
    public BlockLedger ledger(BlockRef block) {
      return null;
    }

    @Override
    public void setLedger(BlockRef block, BlockLedger ledger) {
    }
  };

  /** Counts one more earning at the block and returns the multiplier for it ({@code 1 / earnings}). */
  double reportEarnings(BlockRef block);

  /** Current earnings multiplier at the block without counting a new earning. */
  double getEarningsMultiplier(BlockRef block);

  /** Stored placement stamp, or null when the block has none. */
  Placement placement(BlockRef block);

  void setPlacement(BlockRef block, Placement placement);

  void clearPlacement(BlockRef block);

  /** Player who owns the block (a brewing stand's brewer), or null. Bukkit keeps it as the BrewingStandOwner matter. */
  UUID blockOwner(BlockRef block);

  /** Stores the block's owner; null removes it. */
  void setBlockOwner(BlockRef block, UUID owner);

  /**
   * The block's ledger, or null. Kept in the world's per-chunk block store ({@link BlockStorePort}) so every platform
   * persists it without a format of its own.
   */
  default @Nullable BlockLedger ledger(BlockRef block) {
    return BlockStorePort.current().get(block.world(), block.x(), block.y(), block.z(), BlockLedger.SLICE);
  }

  /** Stores the block's ledger; null or an empty ledger removes it. */
  default void setLedger(BlockRef block, @Nullable BlockLedger ledger) {
    if (ledger == null || ledger.isEmpty()) {
      BlockStorePort.current().remove(block.world(), block.x(), block.y(), block.z(), BlockLedger.SLICE);
      return;
    }
    BlockStorePort.current().set(block.world(), block.x(), block.y(), block.z(), BlockLedger.SLICE, ledger);
  }

  /** Placement stamp in epoch seconds; zero means unset. Mirrors the Bukkit {@code PlacementStamp} unit. */
  record Placement(int placedAt, int brokenAt, int bonemealedAt) {
  }

  /**
   * Gameplay records of one block: who placed it, the type it had when an ability or bone meal ripened it, and what a
   * tool placement cost. Each part may be null.
   */
  record BlockLedger(@Nullable OwnedPlacements.Mark mark, @Nullable Id grown, @Nullable GrownLedger.Build build) {
    static final BlockSlice<BlockLedger> SLICE = new LedgerSlice();
    private static final int MARK = 1;
    private static final int GROWN = 2;
    private static final int BUILD = 4;

    public boolean isEmpty() {
      return mark == null && grown == null && build == null;
    }

    public BlockLedger withMark(@Nullable OwnedPlacements.Mark next) {
      return new BlockLedger(next, grown, build);
    }

    public BlockLedger withGrown(@Nullable Id next) {
      return new BlockLedger(mark, next, build);
    }

    public BlockLedger withBuild(@Nullable GrownLedger.Build next) {
      return new BlockLedger(mark, grown, next);
    }

    private static final class LedgerSlice implements BlockSlice<BlockLedger>, BlockSlice.Codec<BlockLedger> {
      private static final Id ID = Id.adapt("block_ledger");

      @Override
      public Id id() {
        return ID;
      }

      @Override
      public Class<BlockLedger> type() {
        return BlockLedger.class;
      }

      @Override
      public Codec<BlockLedger> codec() {
        return this;
      }

      @Override
      public void write(BlockLedger value, DataOutputStream out) throws IOException {
        int flags = (value.mark() == null ? 0 : MARK) | (value.grown() == null ? 0 : GROWN)
            | (value.build() == null ? 0 : BUILD);
        out.writeByte(flags);
        if (value.mark() != null) {
          OwnedPlacements.Mark mark = value.mark();
          out.writeLong(mark.owner().getMostSignificantBits());
          out.writeLong(mark.owner().getLeastSignificantBits());
          out.writeLong(mark.placedAtMillis());
          out.writeUTF(mark.type().toString());
          out.writeShort(mark.tag());
        }
        if (value.grown() != null) {
          out.writeUTF(value.grown().toString());
        }
        if (value.build() != null) {
          GrownLedger.Build build = value.build();
          out.writeLong(build.owner().getMostSignificantBits());
          out.writeLong(build.owner().getLeastSignificantBits());
          out.writeUTF(build.tool().toString());
          byte[] items = build.paid().isEmpty() ? new byte[0] : items().serializeItems(build.paid());
          out.writeInt(items.length);
          out.write(items);
        }
      }

      @Override
      public BlockLedger read(DataInputStream in) throws IOException {
        int flags = in.readUnsignedByte();
        OwnedPlacements.Mark mark = null;
        Id grown = null;
        GrownLedger.Build build = null;
        if ((flags & MARK) != 0) {
          UUID owner = new UUID(in.readLong(), in.readLong());
          long placedAt = in.readLong();
          Id type = Id.parse(in.readUTF());
          mark = new OwnedPlacements.Mark(owner, placedAt, type, in.readShort());
        }
        if ((flags & GROWN) != 0) {
          grown = Id.parse(in.readUTF());
        }
        if ((flags & BUILD) != 0) {
          UUID owner = new UUID(in.readLong(), in.readLong());
          Id tool = Id.parse(in.readUTF());
          byte[] items = new byte[in.readInt()];
          in.readFully(items);
          List<ItemRef> paid = items.length == 0 ? List.of() : items().deserializeItems(items);
          build = new GrownLedger.Build(owner, tool, paid);
        }
        return new BlockLedger(mark, grown, build);
      }

      private static ItemOps items() throws IOException {
        AdaptCore core = AdaptCore.current();
        if (core == null) {
          throw new IOException("Build costs need a running core to encode items");
        }
        return core.getPlatform().host().items();
      }
    }
  }
}
