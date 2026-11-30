package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftConduit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;

import java.util.UUID;

/** Rift Conduit links on a {@link SignatureBench}, written the way a finished conduit bind leaves them. */
final class RiftConduitLinks {
  private static final DataKey<String> PARTNER = DataKey.adapt("rift_conduit_partner", DataCodecs.STRING);
  private static final DataKey<String> LINK = DataKey.adapt("rift_conduit_link", DataCodecs.STRING);

  private RiftConduitLinks() {
  }

  static RiftConduit learnConduit(SignatureBench bench) {
    RiftConduit conduit = PairAbility.owned(RiftConduit.ID, RiftConduit.class);
    bench.profile.getData().getSkillLine("rift").setAdaptation(conduit, conduit.getMaxLevel());
    return conduit;
  }

  static BlockRef block(SignatureBench bench, String type, int x, int y, int z) {
    BlockPos pos = new BlockPos(x, y, z);
    bench.world.set(pos, FakeBlockState.of(type));
    bench.world.blockEntity(pos);
    return bench.world.blockAt(new Loc(bench.world, x, y, z));
  }

  static void link(SignatureBench bench, BlockRef near, BlockRef far, UUID owner) {
    String id = UUID.randomUUID().toString();
    write(near, far, id, owner);
    write(far, near, id, owner);
  }

  static void close(SignatureBench bench, BlockRef container) {
    bench.player.openContainer(container);
    bench.adapt.post(new InventoryCloseEvent(bench.player, InventoryKind.CHEST));
    bench.player.openContainer(null);
  }

  private static void write(BlockRef at, BlockRef partner, String id, UUID owner) {
    RiftConduit conduit = PairAbility.owned(RiftConduit.ID, RiftConduit.class);
    DataHolder data = at.blockEntityData();
    data.set(PARTNER, partner.world().key() + "|" + partner.x() + "|" + partner.y() + "|" + partner.z());
    data.set(LINK, id);
    data.set(conduit.ownerKey, owner.toString());
  }
}
