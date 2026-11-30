package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Rift, third ability: Ender Creel routes catches to the ender chest when you are full. */
class EnderCreelTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillRift.class, "rift");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aFishCaughtWithAFullInventoryGoesToTheEnderChest() {
    sea.ability(AbilitySlot.THIRD, 1, EnderCreel.class);
    fill();

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.player.enderChest().contains(Id.minecraft("cod"), 1)).isTrue();
    assertThat(sea.dropped("cod")).isZero();
  }

  @Test
  void emptyArmorAndOffHandSlotsAreNoRoomForTheCatch() {
    sea.ability(AbilitySlot.THIRD, 3, EnderCreel.class);
    for (int slot = 0; slot < 36; slot++) {
      sea.bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft("cobblestone"), 64));
    }

    sea.catchFish("enchanted_book", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.player.enderChest().contains(Id.minecraft("enchanted_book"), 1)).isTrue();
    assertThat(sea.dropped("enchanted_book")).isZero();
  }

  @Test
  void theFirstLevelLeavesJunkInTheWater() {
    sea.ability(AbilitySlot.THIRD, 1, EnderCreel.class);
    fill();

    sea.catchFish("bowl", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("bowl")).isEqualTo(1);
  }

  @Test
  void withRoomTheCatchStaysAsItIs() {
    sea.ability(AbilitySlot.THIRD, 3, EnderCreel.class);

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("cod")).isEqualTo(1);
  }

  private void fill() {
    for (int slot = 0; slot < sea.bench.player.inventory().size(); slot++) {
      sea.bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft("dirt"), 64));
    }
  }
}
