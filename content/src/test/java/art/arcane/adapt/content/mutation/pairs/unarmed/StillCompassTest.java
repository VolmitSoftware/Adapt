package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.StructureSense;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Discovery, second ability: Still Compass lists structures while meditating. */
class StillCompassTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillDiscovery.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private StillCompass learn(int level) {
    bench.ability("unarmed", "discovery", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "discovery", AbilitySlot.SECOND, StillCompass.class);
  }

  @Test
  void aStructureLineNamesTheWayAndDistance() {
    learn(1);

    String line = StillCompass.line(new Loc(bench.world, 0D, SignatureBench.Y, 0D),
        new StructureSense.Sensed(bench.world.uid(), 0D, 100D, Id.minecraft("village_plains"), "Village", "*", null));

    assertThat(line).isEqualTo("* Village S 100");
  }

  @Test
  void theTopLevelListsWhileMeditating() {
    StillCompass compass = learn(3);
    moves.meditate();

    compass.onTick();

    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void standingListsNothing() {
    StillCompass compass = learn(3);

    compass.onTick();

    assertThat(bench.player.heardSounds()).isEmpty();
  }
}
