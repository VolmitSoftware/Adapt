package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Excavation, first ability: Go to Ground sinks you into soft earth for a moment. */
class GoToGroundTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "excavation", SkillExcavation.class);
    hunter.bench.world.set(new BlockPos(0, Y - 3, 0), FakeBlockState.of("stone"));
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitOnDirtSinksYouAndTheEarthCoversYouThenLetsYouUp() {
    hunter.learn(AbilitySlot.FIRST, 1);
    ground("dirt");

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.location().y()).isEqualTo(Y - 2D);
    assertThat(at(Y)).isEqualTo(Id.minecraft("dirt"));
    hunter.bench.advance(45);
    assertThat(hunter.bench.player.location().y()).isEqualTo(Y);
    assertThat(at(Y - 1)).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void theTopLevelKeepsYouUnderLonger() {
    hunter.learn(AbilitySlot.FIRST, 3);
    ground("sand");

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(45);

    assertThat(hunter.bench.player.location().y()).isEqualTo(Y - 2D);
  }

  @Test
  void stoneHoldsYouUp() {
    hunter.learn(AbilitySlot.FIRST, 3);
    ground("stone");

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.location().y()).isEqualTo(Y);
  }

  private void ground(String type) {
    hunter.bench.world.set(new BlockPos(0, Y - 1, 0), FakeBlockState.of(type));
    hunter.bench.world.set(new BlockPos(0, Y - 2, 0), FakeBlockState.of(type));
  }

  private Id at(int y) {
    return hunter.bench.world.blockAt(0, y, 0).type();
  }
}
