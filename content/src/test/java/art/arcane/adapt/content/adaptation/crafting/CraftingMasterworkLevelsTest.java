package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A masterworked Crafting lifts its adaptations past their max level, except those that would pay out more. */
class CraftingMasterworkLevelsTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Crafter", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class));
    profile = adapt.join(player);
    for (Id id : List.of(CraftingBulkArtisan.ID, CraftingXP.ID, CraftingProvisioner.ID, CraftingThriftyHands.ID)) {
      Adaptation<?> adaptation = adaptation(id);
      profile.getData().getSkillLine("crafting").setAdaptation(adaptation, adaptation.getMaxLevel());
    }
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theBulkArtisanBatchCapGrowsWithTheMasterworkBonus() {
    Adaptation<?> bulk = adaptation(CraftingBulkArtisan.ID);
    int before = bulk.getActiveLevel(player);

    profile.getData().addMasterwork(SkillCrafting.ID);

    assertThat(before).isEqualTo(bulk.getMaxLevel());
    assertThat(bulk.getActiveLevel(player)).isGreaterThan(before);
    assertThat(CraftingBulkArtisan.batchCap(1, 8D, bulk.getLevelPercent(bulk.getActiveLevel(player))))
        .isGreaterThan(CraftingBulkArtisan.batchCap(1, 8D, 1D));
  }

  @Test
  void xpPortionsAndRefundsHoldAtTheirMaxLevelWhenMasterworked() {
    profile.getData().addMasterwork(SkillCrafting.ID);

    for (Id id : List.of(CraftingXP.ID, CraftingProvisioner.ID, CraftingThriftyHands.ID)) {
      Adaptation<?> adaptation = adaptation(id);
      assertThat(adaptation.getActiveLevel(player)).as(id.toString()).isEqualTo(adaptation.getMaxLevel());
    }
  }

  private Adaptation<?> adaptation(Id id) {
    return adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(id);
  }
}
