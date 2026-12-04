package art.arcane.adapt.engine.mutation.upgrade;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConfiguredAmountTextTest {
  @TempDir
  Path data;

  private TestAdapt adapt;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of(SkillHunter.class, SkillUnarmed.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aFuelLineNamesTheConfiguredAmount() {
    Skill<?> hunter = skill(SkillHunter.ID);
    assertThat(C.stripColor(FuelLines.cost(hunter))).isEqualTo("2 hunger");

    reload(FuelLines.fuel(hunter), "hunger = 5\n");

    assertThat(C.stripColor(FuelLines.cost(hunter))).isEqualTo("5 hunger");
    assertThat(C.stripColor(FuelLines.fuel(hunter).getDescription())).isEqualTo("5 hunger");
  }

  @Test
  void aMasterworkPerkNamesTheConfiguredValue() {
    Skill<?> unarmed = skill(SkillUnarmed.ID);
    Skill<?> pickaxe = skill(SkillPickaxes.ID);

    reload(unarmed, "masterworkPerkMinStacks = 6\n");
    reload(pickaxe, "masterworkReach = 2.25\n");

    assertThat(C.stripColor(SkillHost.of(unarmed).masterworkPerk())).startsWith("Bare-handed with 6 or more Combo Chain stacks");
    assertThat(C.stripColor(SkillHost.of(pickaxe).masterworkPerk())).contains("2.25 blocks farther away");
  }

  private Skill<?> skill(Id id) {
    return adapt.core().getAdaptServer().getSkillRegistry().getSkill(id);
  }

  private void reload(ContentComponent component, String raw) {
    assertThat(ComponentHost.of(component).reloadConfigSnapshot(raw, data.resolve(component.getId().path().replace('/', '_') + ".toml").toFile(), false)).isTrue();
  }
}
