package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Stealth, second ability: Jet Decoy leaves a Shadow Decoy at the jet's start. */
class JetDecoyTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillStealth.class, "stealth");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aJetLandsTheEffect() {
    sea.ability(AbilitySlot.SECOND, 1, JetDecoy.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);

    sea.jet();
    sea.bench.advance(3);

    assertThat(sea.bench.world.entities()).anyMatch((EntityRef entity) -> entity.type().equals(Id.minecraft("armor_stand")));
  }

  @Test
  void withoutMaelstromThereIsNoJet() {
    sea.ability(AbilitySlot.SECOND, 3, JetDecoy.class);

    sea.jet();
    sea.bench.advance(3);

    assertThat(sea.bench.world.entities()).noneMatch((EntityRef entity) -> entity.type().equals(Id.minecraft("armor_stand")));
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNothing() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);

    sea.jet();
    sea.bench.advance(3);

    assertThat(sea.bench.world.entities()).noneMatch((EntityRef entity) -> entity.type().equals(Id.minecraft("armor_stand")));
  }
}
