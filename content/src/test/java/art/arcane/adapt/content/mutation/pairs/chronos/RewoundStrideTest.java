package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityRunRamp;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Agility, second ability: an Instant Recall puts back the Wind Up you had at the mark. */
class RewoundStrideTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench recall;
  private Slipstream windUp;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAgility.class));
    recall = new RecallKitBench(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSprintingArrivalResumesHalfTheMarkedWindUp() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("chronos", "agility", AbilitySlot.SECOND, RewoundStride.class)).isNotNull();
    double marked = windUpAtMark();

    recall.recall();

    assertThat(runningTicks()).isCloseTo(marked * 0.5D, within(1D));
  }

  @Test
  void aWalkingArrivalKeepsTheWindUpForTheNextSprint() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 3);
    double marked = windUpAtMark();
    bench.player.setSprinting(false);

    recall.recall();
    assertThat(windUp.runRamp.states.get(bench.player.uuid())).isNull();
    bench.player.setSprinting(true);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, true));

    assertThat(runningTicks()).isGreaterThanOrEqualTo(marked - 1D);
  }

  @Test
  void withoutTheAbilityTheWindUpIsLost() {
    bench.kit.mutate("chronos", "agility");
    windUpAtMark();

    recall.recall();

    assertThat(windUp.runRamp.states.get(bench.player.uuid())).isNull();
  }

  private double windUpAtMark() {
    windUp = bench.upgrade("agility", Slipstream.class, 1);
    AgilityRunRamp.State state = new AgilityRunRamp.State();
    state.runningTicks = 100D;
    windUp.runRamp.states.put(bench.player.uuid(), state);
    bench.player.setSprinting(true);
    recall.mark();
    double marked = runningTicks();
    windUp.runRamp.clear(bench.player);
    recall.walkTo(10.5D, 0.5D);
    return marked;
  }

  private double runningTicks() {
    AgilityRunRamp.State state = windUp.runRamp.states.get(bench.player.uuid());
    return state == null ? 0D : state.runningTicks;
  }
}
