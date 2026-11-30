package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Stealth leading Architect, third ability: Safe House refills Ghost's Armor faster under your own roof. */
class SafeHouseTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void underARoofYouBuiltASecondLayerBuilds() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "architect", AbilitySlot.THIRD, SafeHouse.class)).isNotNull();
    bench.world.set(0, SignatureBench.Y + 3, 0, "oak_planks");
    double before = bench.player.attributeValue(Attributes.ARMOR);
    PairTests.meld(bench);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      PairTests.move(bench, 0D);
    }

    assertThat(bench.player.attributeValue(Attributes.ARMOR)).isGreaterThan(before);
  }

  @Test
  void forgettingTheAbilityTakesItsLayerOff() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 1);
    SafeHouse house = bench.handler("stealth", "architect", AbilitySlot.THIRD, SafeHouse.class);
    Id layer = AdaptAttributeService.get().modifierKey(house.getId().toString(), "armor");
    bench.world.set(0, SignatureBench.Y + 3, 0, "oak_planks");
    PairTests.meld(bench);
    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      PairTests.move(bench, 0D);
    }
    assertThat(bench.player.modifier(Attributes.ARMOR, layer)).isNotNull();

    bench.kit.learn("stealth", "architect", AbilitySlot.THIRD, 0);
    PairTests.move(bench, 0D);

    assertThat(bench.player.modifier(Attributes.ARMOR, layer)).isNull();
  }

  @Test
  void underANaturalRoofNothingMoreBuilds() {
    bench.ability("stealth", "architect", AbilitySlot.THIRD, 3);
    bench.world.set(0, SignatureBench.Y + 3, 0, "stone");
    double before = bench.player.attributeValue(Attributes.ARMOR);
    PairTests.meld(bench);

    PairTests.move(bench, 0D);

    assertThat(bench.player.attributeValue(Attributes.ARMOR)).isEqualTo(before);
  }
}
