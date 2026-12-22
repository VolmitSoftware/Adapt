package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftDescent;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.mutation.signature.Waystones;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift-led abilities that only answer an original's action name that original, so the menu names its upgrade. */
class RiftPairRequirementsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillTaming.class, SkillPickaxes.class,
        SkillArchitect.class, SkillAgility.class, SkillHunter.class, SkillStealth.class, SkillSwords.class,
        SkillKinetics.class, SkillBlocking.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void onlyTheDedicatedSaveReactionRequiresVoidSkin() {
    assertRequires("taming", AbilitySlot.THIRD, PetAnchor.class, RiftVoidSkin.ID);
    assertThat(bench.handler("rift", "pickaxe", AbilitySlot.THIRD, PetrifiedEscape.class).getRequired()).doesNotContain(RiftVoidSkin.ID);
    assertThat(bench.handler("rift", "hunter", AbilitySlot.THIRD, CorneredVoid.class).getRequired()).doesNotContain(RiftVoidSkin.ID);
    assertThat(bench.handler("rift", "stealth", AbilitySlot.THIRD, VoidFade.class).getRequired()).doesNotContain(RiftVoidSkin.ID);
    assertThat(bench.handler("rift", "swords", AbilitySlot.SECOND, PartingCut.class).getRequired()).doesNotContain(RiftVoidSkin.ID);
  }

  @Test
  void blinkBulwarkRequiresRiftBlink() {
    assertRequires("blocking", AbilitySlot.FIRST, BlinkBulwark.class, RiftBlink.ID);
  }

  @Test
  void anchorRiftRequiresAntiLevitation() {
    assertRequires("kinetics", AbilitySlot.THIRD, AnchorRift.class, RiftDescent.ID);
  }

  @Test
  void waystonesRequirePocketRealm() {
    assertRequires("discovery", AbilitySlot.FIRST, Waystones.class, PocketRealm.ID);
  }

  private <S extends Signature<?>> void assertRequires(String partner, AbilitySlot slot, Class<S> type, Id required) {
    assertThat(bench.handler("rift", partner, slot, type).getRequired()).as(type.getSimpleName()).contains(required);
  }
}
