package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Enchanting, second ability: Distilled Levels bottles your experience. */
class DistilledLevelsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillEnchanting.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private BlockRef stand() {
    return bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
  }

  private void complete(BlockRef stand, BrewingRecipe recipe) {
    bench.adapt.post(new AdaptBrewCompleteEvent(stand, recipe.id().toString(), bench.player.uuid(), 1));
  }

  @Test
  void aBottleCostsTenExperienceAtTheFirstLevel() {
    bench.ability("brewing", "enchanting", AbilitySlot.SECOND, 1);
    DistilledLevels ability = bench.handler("brewing", "enchanting", AbilitySlot.SECOND, DistilledLevels.class);
    bench.player.giveExp(25);

    ItemRef bottle = distill(ability);

    assertThat(bottle.type()).isEqualTo(Id.minecraft("experience_bottle"));
    assertThat(bench.player.totalExperience()).isEqualTo(15);
  }

  @Test
  void theTopLevelLosesLess() {
    bench.ability("brewing", "enchanting", AbilitySlot.SECOND, 3);
    DistilledLevels ability = bench.handler("brewing", "enchanting", AbilitySlot.SECOND, DistilledLevels.class);
    bench.player.giveExp(25);

    distill(ability);

    assertThat(bench.player.totalExperience()).isEqualTo(17);
  }

  @Test
  void withoutExperienceTheBottleStaysGlass() {
    bench.ability("brewing", "enchanting", AbilitySlot.SECOND, 3);
    DistilledLevels ability = bench.handler("brewing", "enchanting", AbilitySlot.SECOND, DistilledLevels.class);

    ItemRef bottle = distill(ability);

    assertThat(bottle.type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void aBrewThatFinishesAfterTheBrewerDiedLeavesGlassAndTakesNothing() {
    bench.ability("brewing", "enchanting", AbilitySlot.SECOND, 3);
    DistilledLevels ability = bench.handler("brewing", "enchanting", AbilitySlot.SECOND, DistilledLevels.class);
    bench.player.giveExp(25);
    bench.player.setHealth(0D);

    ItemRef bottle = distill(ability);

    assertThat(bottle.type()).isEqualTo(Id.minecraft("glass_bottle"));
    assertThat(bench.player.totalExperience()).isEqualTo(25);
  }

  private ItemRef distill(DistilledLevels ability) {
    BrewingRecipe recipe = ability.getBrewingRecipes().get(0);
    BlockRef stand = stand();
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBottle(0, recipe.result().copy());
    complete(stand, recipe);
    return inside.bottle(0);
  }
}
