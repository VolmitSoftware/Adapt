package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Herbalism, second ability: Scarecrow Decoy stands longer on farmland. */
class ScarecrowDecoyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDecoyLeftOnFarmlandIsLeftAgainLonger() {
    bench.ability("stealth", "herbalism", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "herbalism", AbilitySlot.SECOND, ScarecrowDecoy.class)).isNotNull();
    bench.world.set(0, SignatureBench.Y - 1, 0, "farmland");

    EntityRef first = PairTests.decoy(bench);

    assertThat(standing().uuid()).isNotEqualTo(first.uuid());
  }

  @Test
  void aDecoyLeftOnStoneStaysAsItIs() {
    bench.ability("stealth", "herbalism", AbilitySlot.SECOND, 3);
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");

    EntityRef first = PairTests.decoy(bench);

    assertThat(standing().uuid()).isEqualTo(first.uuid());
  }

  private EntityRef standing() {
    return StealthShadowDecoy.of(bench.registry.getSkill("stealth")).activeDecoyAnchor(bench.player.uuid());
  }
}
