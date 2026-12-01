package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.adaptation.discovery.upgraded.UnityPrime;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Pickaxe, third ability: Stone Bound raises World Armor per Stone Skin stack. */
class StoneBoundTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillPickaxes.class));
    bench.player.setModifier(Attributes.ARMOR, new AttributeMod(
        AdaptAttributeService.get().modifierKey(DiscoveryArmor.ID.toString(), "armor"), 4D, AttributeOperation.ADD_VALUE));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void stacksRaiseWorldArmor() {
    stacks(2);

    assertThat(armor(1)).isCloseTo(0.8D, within(1.0E-6D));
  }

  @Test
  void theTopLevelRaisesItMorePerStack() {
    stacks(2);

    assertThat(armor(3)).isCloseTo(1.6D, within(1.0E-6D));
  }

  @Test
  void stacksRaiseTheArmorUnityPrimeRuns() {
    bench.player.removeModifier(Attributes.ARMOR, AdaptAttributeService.get().modifierKey(DiscoveryArmor.ID.toString(), "armor"));
    bench.player.setModifier(Attributes.ARMOR, new AttributeMod(
        AdaptAttributeService.get().modifierKey(UnityPrime.ID.toString(), "armor"), 4D, AttributeOperation.ADD_VALUE));
    stacks(2);

    assertThat(armor(1)).isCloseTo(0.8D, within(1.0E-6D));
  }

  @Test
  void noStacksNoArmor() {
    assertThat(armor(3)).isZero();
  }

  private void stacks(int count) {
    EternalPick pick = (EternalPick) bench.registry.getAdaptation(EternalPick.ID);
    pick.hardening.stacks.put(bench.player.uuid(), new PickaxeHardening.StackState(count, System.currentTimeMillis() + 60_000L));
  }

  private double armor(int level) {
    bench.ability("discovery", "pickaxe", AbilitySlot.THIRD, level);
    StoneBound bound = bench.handler("discovery", "pickaxe", AbilitySlot.THIRD, StoneBound.class);
    bound.update(bench.player);
    bench.advance(1);
    AttributeMod mod = bench.player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(bound.getId().toString(), "armor"));
    return mod == null ? 0D : mod.amount();
  }
}
