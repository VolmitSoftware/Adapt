package art.arcane.adapt.client.view;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.skill.LegacyContentNames;


import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.util.common.misc.ItemLooks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ToolViewsTest {
  @TempDir
  Path dataFolder;

  @Test
  void everyToolSitsOnAnAdaptationPageWithItsLookAndItsRecipeDrawnThere() {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
      List<ToolView> tools = ToolViews.build(registry, UUID.randomUUID());
      assertThat(tools).hasSize(ItemLooks.LOOKS.stream().filter((ItemLook look) -> look.id().path().startsWith("tool-")).toList().size());
      Set<String> pages = new HashSet<>();
      for (Skill<?> skill : registry.getSkills()) {
        for (Adaptation<?> upgrade : SkillHost.of(skill).getUpgrades()) {
          pages.add(upgrade.getId().toString());
        }
      }
      List<RecipeView> recipes = RecipeViews.build(registry, UUID.randomUUID());
      for (ToolView tool : tools) {
        assertThat(tool.name()).as(tool.toolId()).isNotBlank().doesNotContain("§");
        assertThat(recipes).as("recipe drawn on the page of " + tool.toolId())
            .anyMatch((RecipeView recipe) -> recipe.adaptationId().equals(tool.adaptationId())
                && recipe.result().icon().customModelData() == tool.icon().customModelData());
        assertThat(tool.icon().customModelData()).isEqualTo(ItemLooks.number(LegacyContentNames.of(tool.toolId())));
        assertThat(tool.icon().spriteId()).isEqualTo(IconSprites.texture("tool", LegacyContentNames.of(tool.toolId())));
      }
      assertThat(tools).filteredOn((ToolView tool) -> tool.toolId().equals("adapt:mutated/enchanting/adapt/crafting/tool/runed_book"))
          .extracting(ToolView::adaptationId).containsExactly("adapt:mutated/enchanting/adapt/crafting/first");
      assertThat(tools).filteredOn((ToolView tool) -> tool.toolId().startsWith("adapt:swords/tool/whetstone"))
          .extracting(ToolView::adaptationId).allMatch((String page) -> page.startsWith("adapt:swords/upgrade/"));
      assertThat(tools).extracting(ToolView::adaptationId)
          .allMatch((String page) -> pages.contains(page) || page.startsWith("adapt:mutated/"));
    }
  }
}
