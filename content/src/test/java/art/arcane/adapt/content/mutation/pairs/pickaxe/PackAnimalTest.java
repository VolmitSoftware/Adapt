package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Taming, second ability: Pack Animal holds what does not fit your inventory beside a parked pet. */
class PackAnimalTest {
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
  void aSittingWolfHoldsOverflowDrops() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 1);
    PickaxeMob wolf = sittingWolf(5.5D);

    BlockDropItemEvent drops = dig("iron_ore", "raw_iron");

    assertThat(drops.items()).isEmpty();
    assertThat(heldBeside(wolf)).hasSize(1);
  }

  @Test
  void aFollowingWolfHoldsNothing() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 3);
    PickaxeMob.pet(bench.platform, bench.player, 5.5D, 0.5D);

    assertThat(dig("iron_ore", "raw_iron").items()).hasSize(1);
  }

  @Test
  void aParkedLlamaStillHoldsOverflowDrops() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 1);
    PickaxeMob llama = PickaxeMob.animal(bench.platform, Id.minecraft("llama"), 5.5D, 0.5D);
    llama.setTameOwner(bench.player.uuid());

    assertThat(dig("iron_ore", "raw_iron").items()).isEmpty();
    assertThat(heldBeside(llama)).hasSize(1);
  }

  @Test
  void aRiddenHorseHoldsNothing() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 3);
    PickaxeMob horse = PickaxeMob.animal(bench.platform, Id.minecraft("horse"), 5.5D, 0.5D);
    horse.setTameOwner(bench.player.uuid());
    horse.addPassenger(PickaxeMob.animal(bench.platform, Id.minecraft("villager"), 5.5D, 0.5D));

    assertThat(dig("iron_ore", "raw_iron").items()).hasSize(1);
  }

  @Test
  void someoneElsesWolfHoldsNothing() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 3);
    PickaxeMob wolf = PickaxeMob.animal(bench.platform, Id.minecraft("wolf"), 5.5D, 0.5D);
    wolf.setTameOwner(UUID.randomUUID());
    bench.platform.host().animals().setSitting(wolf, true);

    assertThat(dig("iron_ore", "raw_iron").items()).hasSize(1);
  }

  @Test
  void dropsThatFitStayPut() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 3);
    PickaxeMob wolf = sittingWolf(5.5D);
    bench.player.inventory().clear(5);

    dig("iron_ore", "raw_iron");

    assertThat(heldBeside(wolf)).isEmpty();
  }

  @Test
  void cobblestoneOverflowFallsAsVanilla() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 3);
    sittingWolf(5.5D);

    assertThat(dig("stone", "cobblestone").items()).hasSize(1);
  }

  @Test
  void aSecondCoalMergesIntoTheHeldStack() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 1);
    PickaxeMob wolf = sittingWolf(5.5D);

    dig("coal_ore", "coal");
    dig("coal_ore", "coal");

    List<FakeItemEntity> held = heldBeside(wolf);
    assertThat(held).hasSize(1);
    assertThat(held.getFirst().item().amount()).isEqualTo(2);
  }

  @Test
  void pastTheCapDropsFallAsVanilla() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 1);
    bench.handler("pickaxe", "taming", AbilitySlot.SECOND, PackAnimal.class).getConfig().maxHeldStacks = 1;
    sittingWolf(5.5D);

    dig("iron_ore", "raw_iron");

    assertThat(dig("gold_ore", "raw_gold").items()).hasSize(1);
  }

  @Test
  void theCapCountsHeldStacksStillInTheWorldAfterARelog() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 1);
    bench.handler("pickaxe", "taming", AbilitySlot.SECOND, PackAnimal.class).getConfig().maxHeldStacks = 1;
    sittingWolf(5.5D);
    dig("iron_ore", "raw_iron");

    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(2);
    bench.profile = bench.adapt.join(bench.player);
    bench.handler("pickaxe", "taming", AbilitySlot.SECOND, PackAnimal.class).getConfig().maxHeldStacks = 1;

    assertThat(dig("gold_ore", "raw_gold").items()).hasSize(1);
  }

  @Test
  void aPetOutOfRangeHoldsNothing() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.SECOND, 1);
    sittingWolf(14.5D);

    assertThat(dig("iron_ore", "raw_iron").items()).hasSize(1);
  }

  private PickaxeMob sittingWolf(double x) {
    PickaxeMob wolf = PickaxeMob.pet(bench.platform, bench.player, x, 0.5D);
    bench.platform.host().animals().setSitting(wolf, true);
    return wolf;
  }

  private List<FakeItemEntity> heldBeside(PickaxeMob pet) {
    return bench.world.items().stream().filter((FakeItemEntity item) -> item.isValid()
        && item.location().distance(pet.location()) < 1.5D).toList();
  }

  private BlockDropItemEvent dig(String block, String drop) {
    BlockRef broken = bench.world.set(3, 60, 3, block).blockAt(3, 60, 3);
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(bench.world.createItemEntity(broken.center().position(), FakeItem.of(drop)));
    return bench.adapt.post(new BlockDropItemEvent(bench.player, broken, FakeBlockState.of(block), items));
  }
}
