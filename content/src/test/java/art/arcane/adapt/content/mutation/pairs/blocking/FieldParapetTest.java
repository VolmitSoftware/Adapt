package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Architect, first ability: Field Parapet raises a wall of your blocks in the stance. */
class FieldParapetTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "architect", SkillArchitect.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private static final Id STONE = Id.minecraft("stone");

  @Test
  void theStanceRaisesATwoByTwoWallFromTheStackAndFoldsItBack() {
    FieldParapet parapet = shield.ability(AbilitySlot.FIRST, 1, FieldParapet.class);
    stance(10);

    parapet.onTick();
    shield.bench.advance(1);
    assertThat(wallBlocks()).isEqualTo(4);
    assertThat(shield.bench.player.inventory().mainHand().amount()).isEqualTo(6);

    shield.bench.player.setSneaking(false);
    parapet.onTick();
    shield.bench.advance(1);

    assertThat(wallBlocks()).isZero();
    assertThat(shield.bench.count(STONE)).isEqualTo(10);
  }

  @Test
  void theTopLevelRaisesThreeByThree() {
    FieldParapet parapet = shield.ability(AbilitySlot.FIRST, 3, FieldParapet.class);
    stance(64);

    parapet.onTick();
    shield.bench.advance(1);

    assertThat(wallBlocks()).isEqualTo(9);
  }

  @Test
  void anEmptyHandRaisesNothing() {
    FieldParapet parapet = shield.ability(AbilitySlot.FIRST, 3, FieldParapet.class);
    stance(0);

    parapet.onTick();
    shield.bench.advance(1);

    assertThat(wallBlocks()).isZero();
  }

  @Test
  void aShulkerBoxWithItemsIsNeverRaised() {
    FieldParapet parapet = shield.ability(AbilitySlot.FIRST, 3, FieldParapet.class);
    stance(0);
    FakeItem box = new FakeItem(Id.minecraft("shulker_box"), 1);
    box.store(FakeItem.of("diamond"));
    shield.bench.player.holding(box);

    parapet.onTick();
    shield.bench.advance(1);

    assertThat(shield.bench.player.inventory().mainHand()).isSameAs(box);
    assertThat(shield.bench.world.blockAt(0, SignatureBench.Y, 2).isAir()).isTrue();
  }

  @Test
  void aWallFoldingAfterItsOwnerLeftDropsWhereItStood() {
    FieldParapet parapet = shield.ability(AbilitySlot.FIRST, 1, FieldParapet.class);
    stance(10);
    parapet.onTick();
    shield.bench.advance(1);

    shield.bench.player.setOnline(false);
    shield.bench.adapt.post(new PlayerQuitEvent(shield.bench.player));
    shield.bench.advance(2);

    assertThat(wallBlocks()).isZero();
    assertThat(shield.bench.player.inventory().contains(STONE, 7)).isFalse();
    assertThat(shield.bench.world.entities()).filteredOn((EntityRef entity) -> entity instanceof ItemEntityRef drop
        && drop.item().type().equals(STONE) && drop.item().amount() == 4).hasSize(1);
  }

  private void stance(int stone) {
    shield.shield();
    shield.bench.player.holding(stone > 0 ? new FakeItem(STONE, stone) : FakeItem.empty());
    shield.bench.player.setSneaking(true);
    shield.bench.player.setBlocking(true);
  }

  private int wallBlocks() {
    int count = 0;
    for (int x = -1; x <= 1; x++) {
      for (int y = 0; y <= 2; y++) {
        BlockRef block = shield.bench.world.blockAt(x, SignatureBench.Y + y, 2);
        count += block.type().equals(STONE) ? 1 : 0;
      }
    }
    return count;
  }
}
