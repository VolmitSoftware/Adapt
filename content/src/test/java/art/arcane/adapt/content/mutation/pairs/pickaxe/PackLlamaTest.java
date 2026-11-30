package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;

import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Taming, second ability: Pack Llama carries what does not fit your inventory. */
class PackLlamaTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillTaming.class));
    bench.kit.mutate("pickaxe", "taming");
    PickaxeKit.pickaxe(bench);
    for (int slot = 1; slot < bench.player.inventory().size(); slot++) {
      bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft("dirt"), 64));
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anOverflowingDropIsCarriedToTheLlama() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 1);
    PickaxeMob llama = PickaxeMob.animal(bench.platform, Id.minecraft("llama"), 5.5D, 0.5D);
    llama.setTameOwner(bench.player.uuid());

    BlockDropItemEvent drops = dig();

    assertThat(drops.items()).isEmpty();
    assertThat(bench.world.items()).anyMatch((FakeItemEntity item) -> item.isValid()
        && item.location().distance(llama.location()) < 1.5D);
  }

  @Test
  void withoutALlamaTheDropStays() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 3);

    assertThat(dig().items()).hasSize(1);
  }

  private BlockDropItemEvent dig() {
    BlockRef ore = bench.world.set(3, 60, 3, "iron_ore").blockAt(3, 60, 3);
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(bench.world.createItemEntity(ore.center().position(), FakeItem.of("raw_iron")));
    return bench.adapt.post(new BlockDropItemEvent(bench.player, ore, FakeBlockState.of("iron_ore"), items));
  }
}
