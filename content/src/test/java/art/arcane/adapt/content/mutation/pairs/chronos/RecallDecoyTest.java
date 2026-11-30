package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Stealth, first ability: an Instant Recall leaves a Shadow Decoy where you stood. */
class RecallDecoyTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench recall;
  private StealthShadowDecoy decoys;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillStealth.class));
    recall = new RecallKitBench(bench);
    decoys = (StealthShadowDecoy) bench.registry.getAdaptation(StealthShadowDecoy.ID);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDecoyStaysWhereTheRecallBegan() {
    bench.ability("chronos", "stealth", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("chronos", "stealth", AbilitySlot.FIRST, RecallDecoy.class)).isNotNull();
    recall.mark();
    recall.walkTo(10.5D, 0.5D);

    recall.recall();

    EntityRef anchor = decoys.activeDecoyAnchor(bench.player.uuid());
    assertThat(anchor).isNotNull();
    assertThat(anchor.location().x()).isEqualTo(10.5D);
    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  @Test
  void withoutTheAbilityNoDecoyIsLeft() {
    bench.kit.mutate("chronos", "stealth");
    recall.mark();
    recall.walkTo(10.5D, 0.5D);

    recall.recall();

    assertThat(decoys.hasActiveDecoy(bench.player.uuid())).isFalse();
  }
}
