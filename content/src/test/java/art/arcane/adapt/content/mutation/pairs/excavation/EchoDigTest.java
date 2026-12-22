package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Chronos, first ability: Echo Dig digs every shovel face again, one block deeper, per level. */
class EchoDigTest {
  private static final int Y = 60;
  private static final int WAIT = 45;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillChronos.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "chronos", AbilitySlot.FIRST, level, Map.of());
    if (level > 0) {
      assertThat(bench.handler("excavation", "chronos", AbilitySlot.FIRST, EchoDig.class)).isNotNull();
    }
  }

  private void column(String... types) {
    for (int i = 0; i < types.length; i++) {
      bench.world.set(0, Y, 3 + i, types[i]);
    }
  }

  private boolean open(int z) {
    return bench.world.blockAt(0, Y, z).isAir();
  }

  private void swing() {
    bench.platform.protection().attemptBreak(bench.player, bench.world.blockAt(0, Y, 3));
    bench.advance(WAIT);
  }

  @Test
  void aSwingIsDugAgainOneBlockDeeperAtLevelOne() {
    learn(1);
    column("dirt", "dirt", "dirt", "dirt");

    swing();

    assertThat(open(3)).isTrue();
    assertThat(open(4)).isTrue();
    assertThat(open(5)).as("one echo only at level one").isFalse();
  }

  @Test
  void theLevelSetsHowManyTimesTheFaceEchoes() {
    learn(3);
    column("dirt", "dirt", "dirt", "dirt", "dirt");

    swing();

    assertThat(open(4)).isTrue();
    assertThat(open(5)).isTrue();
    assertThat(open(6)).isTrue();
    assertThat(open(7)).as("three echoes after the swing, no more").isFalse();
  }

  @Test
  void anEchoStopsAtTheFirstHardBlock() {
    learn(3);
    column("dirt", "dirt", "stone", "dirt");

    swing();

    assertThat(open(4)).isTrue();
    assertThat(open(5)).isFalse();
    assertThat(open(6)).isFalse();
  }

  @Test
  void echoedBlocksAreBonusBlocksAndDoNotEchoAgain() {
    learn(1);
    column("dirt", "dirt", "dirt", "dirt");

    swing();

    assertThat(open(4)).isTrue();
    assertThat(open(5)).isFalse();
    assertThat(bench.count(Id.minecraft("dirt"))).as("the swing and its one echo").isEqualTo(2);
  }

  @Test
  void aPlayerPlacedBlockIsNotEchoed() {
    PlacedBlocks store = PlacedBlocks.install();
    try {
      learn(2);
      column("dirt", "dirt", "dirt");
      XpProvenance.recordPlacement(bench.world.blockAt(0, Y, 4), bench.player);

      swing();

      assertThat(open(4)).isFalse();
      assertThat(open(5)).isFalse();
    } finally {
      store.uninstall();
    }
  }

  @Test
  void withoutTheAbilityNothingEchoes() {
    learn(0);
    column("dirt", "dirt");

    swing();

    assertThat(open(3)).isTrue();
    assertThat(open(4)).isFalse();
  }

  @Test
  void aLandshaperFaceEchoesWholeOneBlockDeeper() {
    learn(1);
    Ground.landshaper(bench);
    for (int z = 3; z <= 5; z++) {
      for (int x = -1; x <= 1; x++) {
        for (int y = Y - 1; y <= Y + 1; y++) {
          bench.world.set(x, y, z, "dirt");
        }
      }
    }

    swing();

    int carved = 0;
    for (int x = -1; x <= 1; x++) {
      for (int y = Y - 1; y <= Y + 1; y++) {
        boolean face = bench.world.blockAt(x, y, 3).isAir();
        assertThat(bench.world.blockAt(x, y, 4).isAir()).as("x %d y %d", x, y).isEqualTo(face);
        assertThat(bench.world.blockAt(x, y, 5).isAir()).isFalse();
        carved += face ? 1 : 0;
      }
    }
    assertThat(carved).isGreaterThan(1);
  }

  @Test
  void sandAboveTheEchoHangsUntilItFinishes() {
    learn(1);
    column("dirt", "dirt");
    bench.world.set(0, Y + 1, 4, "sand");

    swing0();
    boolean held = fall(0, Y + 1, 4).isCancelled();
    bench.advance(WAIT);

    assertThat(held).isTrue();
    assertThat(fall(0, Y + 1, 4).isCancelled()).isFalse();
  }

  private void swing0() {
    bench.platform.protection().attemptBreak(bench.player, bench.world.blockAt(0, Y, 3));
    bench.advance(1);
  }

  private EntityChangeBlockEvent fall(int x, int y, int z) {
    EntityRef falling = bench.world.add(new FakeEntity(Id.minecraft("falling_block"),
        new Loc(bench.world, x + 0.5D, y, z + 0.5D)));
    return bench.adapt.post(new EntityChangeBlockEvent(falling, bench.world.blockAt(x, y, z),
        FakeBlockState.of("air")));
  }
}
