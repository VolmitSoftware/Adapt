package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.adaptation.discovery.upgraded.UnityPrime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Hunter, second ability: Cornered in Stone raises World Armor after a hit. */
class CorneredInStoneTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitInStoneAddsArmor() {
    CorneredInStone ability = learn(1);
    worldArmor();

    struck();

    assertThat(extra(ability)).isEqualTo(1D);
  }

  @Test
  void theTopLevelAddsThree() {
    CorneredInStone ability = learn(3);
    worldArmor();

    struck();

    assertThat(extra(ability)).isEqualTo(3D);
  }

  @Test
  void aHitAddsArmorWhileUnityPrimeRunsWorldArmor() {
    CorneredInStone ability = learn(1);
    bench.player.setModifier(Attributes.ARMOR, new AttributeMod(
        AdaptAttributeService.get().modifierKey(UnityPrime.ID.toString(), "armor"), 4D, AttributeOperation.ADD_VALUE));

    struck();

    assertThat(extra(ability)).isEqualTo(1D);
  }

  @Test
  void withoutWorldArmorAHitAddsNothing() {
    CorneredInStone ability = learn(3);

    struck();

    assertThat(extra(ability)).isZero();
  }

  private CorneredInStone learn(int level) {
    bench.ability("discovery", "hunter", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "hunter", AbilitySlot.SECOND, CorneredInStone.class);
  }

  private void worldArmor() {
    bench.player.setModifier(Attributes.ARMOR, new AttributeMod(
        AdaptAttributeService.get().modifierKey(DiscoveryArmor.ID.toString(), "armor"), 4D, AttributeOperation.ADD_VALUE));
  }

  private void struck() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    bench.advance(1);
  }

  private double extra(CorneredInStone ability) {
    AttributeMod mod = bench.player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "armor"));
    return mod == null ? 0D : mod.amount();
  }
}
