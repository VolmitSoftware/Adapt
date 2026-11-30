package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Rift, second ability: Rift Artisan can double rift crafts. */
class RiftArtisanTest {
  private static final Id EYE = Id.minecraft("ender_eye");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillRift.class, "rift");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void anEyeOfEnderCanComeOutAsAPair() {
    RiftArtisan artisan = craft.ability(AbilitySlot.SECOND, 1, RiftArtisan.class);
    artisan.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    craft.craft(CraftingBench.item("ender_eye"), EYE);

    assertThat(craft.bench.count(EYE)).isEqualTo(1);
  }

  @Test
  void otherCraftsAreNotDoubled() {
    RiftArtisan artisan = craft.ability(AbilitySlot.SECOND, 3, RiftArtisan.class);
    artisan.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    craft.craft(CraftingBench.item("chest"), Id.minecraft("chest"));

    assertThat(craft.bench.count(Id.minecraft("chest"))).isZero();
  }

  @Test
  void theLevelChanceGatesThePair() {
    RiftArtisan artisan = craft.ability(AbilitySlot.SECOND, 3, RiftArtisan.class);
    artisan.getConfig().chanceByLevel = new double[]{1D, 1D, 0D};

    craft.craft(CraftingBench.item("ender_eye"), EYE);

    assertThat(craft.bench.count(EYE)).isZero();
  }
}
