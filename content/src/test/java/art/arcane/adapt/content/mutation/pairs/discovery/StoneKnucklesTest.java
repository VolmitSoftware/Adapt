package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.adaptation.discovery.upgraded.UnityPrime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Unarmed, first ability: Stone Knuckles turns World Armor into punch damage. */
class StoneKnucklesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillUnarmed.class));
    bench.player.setModifier(Attributes.ARMOR, new AttributeMod(
        AdaptAttributeService.get().modifierKey(DiscoveryArmor.ID.toString(), "armor"), 8D, AttributeOperation.ADD_VALUE));
    zombie = DiscoveryMob.zombie(bench, 1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPunchInRockHitsHarder() {
    bench.ability("discovery", "unarmed", AbilitySlot.FIRST, 1);

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isCloseTo(3.2D, within(1.0E-6D));
  }

  @Test
  void theTopLevelIsCappedAtFive() {
    bench.ability("discovery", "unarmed", AbilitySlot.FIRST, 3);
    bench.player.setModifier(Attributes.ARMOR, new AttributeMod(
        AdaptAttributeService.get().modifierKey(DiscoveryArmor.ID.toString(), "armor"), 20D, AttributeOperation.ADD_VALUE));

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isCloseTo(7D, within(1.0E-6D));
  }

  @Test
  void aPunchHitsHarderWhileUnityPrimeRunsWorldArmor() {
    bench.ability("discovery", "unarmed", AbilitySlot.FIRST, 1);
    bench.player.removeModifier(Attributes.ARMOR, AdaptAttributeService.get().modifierKey(DiscoveryArmor.ID.toString(), "armor"));
    bench.player.setModifier(Attributes.ARMOR, new AttributeMod(
        AdaptAttributeService.get().modifierKey(UnityPrime.ID.toString(), "armor"), 8D, AttributeOperation.ADD_VALUE));

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isCloseTo(3.2D, within(1.0E-6D));
  }

  @Test
  void aSwordHitGetsNothing() {
    bench.ability("discovery", "unarmed", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isCloseTo(2D, within(1.0E-6D));
  }
}
