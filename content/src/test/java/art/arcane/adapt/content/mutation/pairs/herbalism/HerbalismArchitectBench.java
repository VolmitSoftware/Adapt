package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.OwnedPlacementsTest;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The bench the Herbalism and Architect abilities share: both skills mutated, Skyhook, Wrecking Hand and Master
 * Builder learned, and a block ledger so build records are kept.
 */
final class HerbalismArchitectBench implements AutoCloseable {
  static final int Y = SignatureBench.Y;
  final SignatureBench bench;
  final Skyhook skyhook;
  final WreckingHand wrecking;
  final MasterBuilder builder;

  HerbalismArchitectBench(Path data) {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillArchitect.class));
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new OwnedPlacementsTest.MemoryBlockStore());
    bench.kit.mutate("herbalism", "architect");
    skyhook = bench.upgrade("architect", Skyhook.class, 1);
    wrecking = bench.upgrade("architect", WreckingHand.class, 1);
    builder = bench.upgrade("architect", MasterBuilder.class, 1);
  }

  <S extends Signature<?>> S learn(AbilitySlot slot, int level, Class<S> type) {
    bench.kit.learn("herbalism", "architect", slot, level);
    return bench.handler("herbalism", "architect", slot, type);
  }

  BlockRef set(int x, int y, int z, String type) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
    return bench.world.blockAt(x, y, z);
  }

  BlockRef set(int x, int y, int z, String type, Map<String, String> properties) {
    bench.world.set(new BlockPos(x, y, z), new FakeBlockState(Id.minecraft(type), properties));
    return bench.world.blockAt(x, y, z);
  }

  BlockRef at(int x, int y, int z) {
    return bench.world.blockAt(x, y, z);
  }

  void give(int slot, String type, int amount) {
    bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft(type), amount));
  }

  int count(String type) {
    return bench.count(Id.minecraft(type));
  }

  @Override
  public void close() {
    bench.close();
  }

  /** Refuses every check from {@code fromX} east, as a claim there would. */
  static final class ClaimEastOf implements Protector {
    private final double fromX;

    ClaimEastOf(double fromX) {
      this.fromX = fromX;
    }

    @Override
    public String name() {
      return "claim-east";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                          @Nullable Id adaptation) {
      return location == null || location.x() < fromX;
    }
  }
}
