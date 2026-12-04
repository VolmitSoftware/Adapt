package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.fx.ceremony.Motifs.Pillar;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeGameContent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The 24 built-in ceremonies as data: one per skill, within one rig, drawn from blocks and items every version has. */
class CeremonyScriptsTest {
  @Test
  void everyBuiltInSkillHasItsOwnCeremony() {
    for (BuiltinAddon.Entry skill : BuiltinAddon.skills()) {
      assertThat(CeremonyScripts.of(skill.id())).as(skill.id().toString()).isNotSameAs(CeremonyScripts.PLAIN);
    }
    assertThat(CeremonyScripts.all()).hasSize(BuiltinAddon.skills().size());
  }

  @Test
  void anAddonSkillGetsThePlainCeremony() {
    assertThat(CeremonyScripts.of(Id.of("alchemist", "agility"))).isSameAs(CeremonyScripts.PLAIN);
  }

  @Test
  void everyCeremonyFitsOneRigAndKeepsItsAccentsFew() {
    for (Map.Entry<String, CeremonyScript> entry : CeremonyScripts.all().entrySet()) {
      assertThat(entry.getValue().parts()).as(entry.getKey()).isBetween(8, Stage.MAX_PARTS);
      assertThat(entry.getValue().accents()).as(entry.getKey()).hasSizeLessThanOrEqualTo(CeremonyScript.MAX_ACCENTS);
    }
  }

  @Test
  void everyLookExistsOnEverySupportedVersion() {
    List<FakeGameContent> versions = List.of(FakeGameContent.v1_20_1(), FakeGameContent.v1_21_1(),
        FakeGameContent.v26_1_2(), FakeGameContent.v26_2(), FakeGameContent.v26_3());
    List<String> missing = new ArrayList<>();
    for (Map.Entry<String, CeremonyScript> entry : scripts().entrySet()) {
      for (Motif motif : entry.getValue().motifs()) {
        for (int part = 0; part < motif.parts(); part++) {
          RegistryKind kind = motif.item(part) ? RegistryKind.ITEM : RegistryKind.BLOCK;
          for (FakeGameContent version : versions) {
            if (!version.exists(kind, motif.look(part))) {
              missing.add(entry.getKey() + ": " + kind + " " + motif.look(part) + " on " + version.version());
            }
          }
        }
      }
    }
    assertThat(missing).isEmpty();
  }

  @Test
  void everyPoseIsFiniteThroughTheTimeline() {
    List<String> broken = new ArrayList<>();
    forEveryPart((String skill, Motif motif, int part) -> {
      for (int tick = 0; tick <= Stage.LENGTH; tick++) {
        if (!finite(motif.pose(part, tick))) {
          broken.add(skill + " " + motif.getClass().getSimpleName() + " part " + part + " tick " + tick);
        }
      }
    });
    assertThat(broken).isEmpty();
  }

  @Test
  void everyPartHasShrunkToNothingWhenTheBloomEnds() {
    List<String> lingering = new ArrayList<>();
    forEveryPart((String skill, Motif motif, int part) -> {
      Vec3 scale = motif.pose(part, Motifs.FADED).scale();
      if (Math.max(scale.x(), Math.max(scale.y(), scale.z())) > 0.01D) {
        lingering.add(skill + " " + motif.getClass().getSimpleName() + " part " + part + " " + scale);
      }
    });
    assertThat(lingering).isEmpty();
  }

  @Test
  void everyMotifIsSeenAroundTheStrike() {
    List<String> unseen = new ArrayList<>();
    for (Map.Entry<String, CeremonyScript> entry : scripts().entrySet()) {
      for (Motif motif : entry.getValue().motifs()) {
        double largest = 0D;
        for (int part = 0; part < motif.parts(); part++) {
          for (int tick = Stage.STRIKE - 6; tick <= Stage.STRIKE + 10; tick++) {
            Vec3 scale = motif.pose(part, tick).scale();
            largest = Math.max(largest, Math.min(scale.x(), Math.min(scale.y(), scale.z())));
          }
        }
        if (largest < 0.01D) {
          unseen.add(entry.getKey() + " " + motif.getClass().getSimpleName());
        }
      }
    }
    assertThat(unseen).isEmpty();
  }

  @Test
  void aScriptOverOneRigIsRefused() {
    List<Motif> motifs = new ArrayList<>(Collections.nCopies(Stage.MAX_PARTS + 1,
        new Pillar(Id.minecraft("stone"), 1D, 1D, Stage.STRIKE)));
    assertThatThrownBy(() -> new CeremonyScript(motifs, List.of())).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void anAccentOffTheTimelineIsRefused() {
    CeremonyScript script = CeremonyScript.of(new Pillar(Id.minecraft("stone"), 1D, 1D, Stage.STRIKE));
    assertThatThrownBy(() -> script.accent(Stage.LENGTH + 1, emitter -> { }))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static Map<String, CeremonyScript> scripts() {
    Map<String, CeremonyScript> scripts = new TreeMap<>(CeremonyScripts.all());
    scripts.put("plain", CeremonyScripts.PLAIN);
    return scripts;
  }

  private static void forEveryPart(PartCheck check) {
    for (Map.Entry<String, CeremonyScript> entry : scripts().entrySet()) {
      for (Motif motif : entry.getValue().motifs()) {
        for (int part = 0; part < motif.parts(); part++) {
          check.accept(entry.getKey(), motif, part);
        }
      }
    }
  }

  private static boolean finite(Transform pose) {
    return pose.translation().isFinite() && pose.scale().isFinite() && Float.isFinite(pose.leftRotation().x())
        && Float.isFinite(pose.leftRotation().y()) && Float.isFinite(pose.leftRotation().z())
        && Float.isFinite(pose.leftRotation().w());
  }

  private interface PartCheck {
    void accept(String skill, Motif motif, int part);
  }
}
