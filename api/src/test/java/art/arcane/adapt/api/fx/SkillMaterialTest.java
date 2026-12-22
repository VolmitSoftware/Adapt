package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** One material per built-in skill, read from the campaign's binding colour list. */
class SkillMaterialTest {
  @Test
  void everyBuiltInSkillHasOneMaterial() {
    Set<Id> skills = new HashSet<>();
    for (SkillMaterial material : SkillMaterial.values()) {
      skills.add(material.skill());
      assertThat(SkillMaterial.find(material.skill())).contains(material);
    }

    assertThat(skills).hasSize(24).contains(Id.adapt("agility"), Id.adapt("tragoul"), Id.adapt("pickaxe"));
  }

  @Test
  void noTwoSkillsLeadWithTheSameColour() {
    Map<Rgb, SkillMaterial> owners = new HashMap<>();
    for (SkillMaterial material : SkillMaterial.values()) {
      SkillMaterial earlier = owners.putIfAbsent(material.primary(), material);
      assertThat(earlier).as(material + " shares its primary with " + earlier).isNull();
    }
  }

  @Test
  void theSkillsThatSharedAChatColourNowDiffer() {
    assertThat(SkillMaterial.CHRONOS.primary()).isNotEqualTo(SkillMaterial.TRAGOUL.primary());
    assertThat(Set.of(SkillMaterial.BLOCKING.primary(), SkillMaterial.STEALTH.primary(), SkillMaterial.NETHER.primary()))
        .hasSize(3);
    assertThat(Set.of(SkillMaterial.UNARMED.primary(), SkillMaterial.SWORDS.primary(), SkillMaterial.AXES.primary(),
        SkillMaterial.EXCAVATION.primary(), SkillMaterial.CRAFTING.primary())).hasSize(5);
  }

  @Test
  void hunterAndTragOulShareNoColour() {
    assertThat(SkillMaterial.HUNTER.colors()).doesNotContainAnyElementsOf(SkillMaterial.TRAGOUL.colors());
  }

  @Test
  void theColoursAreTheGuideValues() {
    assertThat(SkillMaterial.CHRONOS.colors()).containsExactly(Rgb.of(0xC9A24A), Rgb.of(0xE3CFA0), Rgb.of(0xA47BD6));
    assertThat(SkillMaterial.BLOCKING.colors()).containsExactly(Rgb.of(0x5A6470), Rgb.of(0x8FB8E0));
    assertThat(SkillMaterial.TRAGOUL.colors()).containsExactly(Rgb.of(0x8A1E1E), Rgb.of(0xE3DACA));
    assertThat(SkillMaterial.HUNTER_BLOOD).isEqualTo(Rgb.of(0x6E1A14));
    assertThat(SkillMaterial.BLOCKING_GLASS).isEqualTo(Rgb.of(0x8FB8E0));
    assertThat(SkillMaterial.GOLEMANCY_RUNE).isEqualTo(Rgb.of(0x40D8C8));
  }

  @Test
  void theNamedColoursBelongToTheirSkill() {
    assertThat(SkillMaterial.BLOCKING.primary()).isEqualTo(SkillMaterial.BLOCKING_SLATE);
    assertThat(SkillMaterial.BLOCKING.accent()).isEqualTo(SkillMaterial.BLOCKING_GLASS);
    assertThat(SkillMaterial.TAMING.accent()).isEqualTo(SkillMaterial.TAMING_GOLD);
    assertThat(SkillMaterial.DISCOVERY.accent()).isEqualTo(SkillMaterial.DISCOVERY_GLINT);
    assertThat(SkillMaterial.AXES.accent()).isEqualTo(SkillMaterial.AXES_AMBER);
    assertThat(SkillMaterial.CRAFTING.accent()).isEqualTo(SkillMaterial.CRAFTING_SPARK);
    assertThat(SkillMaterial.HERBALISM.secondary()).isEqualTo(SkillMaterial.HERBALISM_ROOT);
  }

  @Test
  void aSkillWithOneColourUsesItForEveryRole() {
    assertThat(List.of(SkillMaterial.PICKAXE.primary(), SkillMaterial.PICKAXE.secondary(), SkillMaterial.PICKAXE.accent()))
        .containsOnly(SkillMaterial.PICKAXE_STONE);
  }

  @Test
  void anUnknownSkillHasNoMaterial() {
    assertThat(SkillMaterial.find(Id.of("geology", "geology"))).isEmpty();
    assertThat(SkillMaterial.find(null)).isEmpty();
  }
}
