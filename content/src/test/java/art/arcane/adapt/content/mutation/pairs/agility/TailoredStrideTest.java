package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillCrafting;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Crafting, first ability: Tailored Stride thickens plating per Masterwork piece. */
class TailoredStrideTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void withoutMasterworkGearNothingIsAdded() {
    learn(3);
    AdaptAttributeService.get().apply(bench.player, AgilityArmorUp.ID.toString(), "plating", Attributes.ARMOR, 4D,
        AttributeOperation.ADD_VALUE);
    bench.player.setSprinting(true);

    AgilityParents.move(bench);

    TailoredStride stride = bench.handler("agility", "crafting", AbilitySlot.FIRST, TailoredStride.class);
    AttributeMod mod = bench.player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(stride.getId().toString(), "tailored-stride"));
    assertThat(mod).isNull();
  }

  private void learn(int level) {
    bench.ability("agility", "crafting", AbilitySlot.FIRST, level);
  }
}
