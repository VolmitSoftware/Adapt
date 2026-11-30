package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.api.fx.Particles;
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
  void aSecondSprintInMasterworkLandsAgain() {
    learn(1);
    AdaptAttributeService.get().apply(bench.player, AgilityArmorUp.ID.toString(), "plating", Attributes.ARMOR, 4D,
        AttributeOperation.ADD_VALUE);
    bench.upgrade("crafting", GrandArtisan.class, 1);
    CraftingMasterwork masterwork = (CraftingMasterwork) bench.registry.getAdaptation(CraftingMasterwork.ID);
    ItemRef piece = masterwork.reforge(bench.player, FakeItem.tool(Id.minecraft("iron_pickaxe"), 250),
        CraftingMasterwork.ReforgeLock.NONE, () -> 0.99D);
    assertThat(CraftingMasterwork.bonus(piece)).isNotNull();
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, piece);
    bench.player.setSprinting(true);
    AgilityParents.move(bench);
    int first = wax();
    bench.player.setSprinting(false);
    AgilityParents.move(bench);
    bench.advance(20);

    bench.player.setSprinting(true);
    AgilityParents.move(bench);

    assertThat(first).isPositive();
    assertThat(wax()).isGreaterThan(first);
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

  private int wax() {
    int count = 0;
    for (RecordingFx.Particle particle : bench.platform.fx().particles()) {
      count += particle.spec().equals(Particles.WAX_ON) ? 1 : 0;
    }
    return count;
  }

  private void learn(int level) {
    bench.ability("agility", "crafting", AbilitySlot.FIRST, level);
  }
}
