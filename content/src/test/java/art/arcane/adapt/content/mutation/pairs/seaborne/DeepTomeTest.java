package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Enchanting, first ability: Deep Tome reels up books from your rod's enchantments. */
class DeepTomeTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillEnchanting.class, "enchanting");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void theTopLevelBookHoldsOneLevelMore() {
    DeepTome ability = sea.ability(AbilitySlot.FIRST, 3, DeepTome.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    sea.bench.player.inventory().setMainHand(FakeItem.tool("fishing_rod", 64).enchant("lure", 2));

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.world.items()).anyMatch((FakeItemEntity item) -> item.item().type().equals(Id.minecraft("enchanted_book"))
        && item.item().storedEnchantments().get(Id.minecraft("lure")) == 3);
  }

  @Test
  void aPlainRodBringsNoBook() {
    DeepTome ability = sea.ability(AbilitySlot.FIRST, 3, DeepTome.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    sea.bench.player.inventory().setMainHand(FakeItem.tool("fishing_rod", 64));

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("enchanted_book")).isZero();
  }
}
