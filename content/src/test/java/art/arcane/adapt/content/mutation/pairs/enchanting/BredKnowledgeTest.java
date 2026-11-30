package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.EntityBreedEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Taming, third ability: Bred Knowledge charges the held book from breeding experience. */
class BredKnowledgeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void breedingExperienceChargesTheHeldBookAtTheFirstLevel() {
    bench.ability("enchanting", "taming", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "taming", AbilitySlot.THIRD, BredKnowledge.class)).isNotNull();
    bench.player.holding(Moves.book("sharpness", 1));

    breed(5, 6);

    assertThat(bench.player.inventory().mainHand().storedEnchantments().get(SHARPNESS)).isEqualTo(2);
  }

  @Test
  void theTopLevelFillsTheBookInHalfTheBreeding() {
    bench.ability("enchanting", "taming", AbilitySlot.THIRD, 3);
    bench.player.holding(Moves.book("sharpness", 1));

    breed(5, 3);

    assertThat(bench.player.inventory().mainHand().storedEnchantments().get(SHARPNESS)).isEqualTo(2);
  }

  @Test
  void breedingWithoutABookChangesNothing() {
    bench.ability("enchanting", "taming", AbilitySlot.THIRD, 3);
    bench.player.holding(FakeItem.of("wheat"));

    breed(5, 3);

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("wheat"));
  }

  private void breed(int experience, int times) {
    for (int i = 0; i < times; i++) {
      TestMob mother = TestMob.spawn(bench.platform, "cow", 2D, 0D);
      TestMob child = TestMob.spawn(bench.platform, "cow", 2D, 1D);
      bench.adapt.post(new EntityBreedEvent(child, mother, mother, bench.player, FakeItem.of("wheat"), experience));
    }
  }
}
