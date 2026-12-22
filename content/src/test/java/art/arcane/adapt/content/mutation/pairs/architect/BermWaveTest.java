package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Excavation, third ability: Berm Wave raises a temporary berm where an Earth Mover wave stops. */
class BermWaveTest {
  private static final int Y = 61;
  private static final int END_X = 3;
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "excavation", SkillExcavation.class);
    for (int x = -4; x <= 10; x++) {
      for (int z = -8; z <= 8; z++) {
        rig.block(x, Y - 1, z, "stone");
      }
    }
    rig.bench.player.teleport(new Loc(rig.bench.world, 0.5D, Y, 0.5D, -90F, 0F), null);
    rig.bench.player.holding(FakeItem.tool("iron_shovel", 250));
    rig.bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  /** Learns Earth Mover, mutates the pair at {@code level} and fixes the wave's reach at three blocks. */
  private void learn(int level) {
    rig.adaptation("excavation", ExcavationEarthMover.class, 1);
    rig.learn(AbilitySlot.THIRD, level, BermWave.class);
    configure(rig.adaptationOf("excavation", ExcavationEarthMover.class), "radiusFactor", 0D);
  }

  private static void configure(Object adaptation, String field, Object value) {
    try {
      Object config = adaptation.getClass().getMethod("getConfig").invoke(adaptation);
      Field found = config.getClass().getDeclaredField(field);
      found.setAccessible(true);
      found.set(config, value);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  private FakeLiving zombie(double x, double z) {
    AbilityHitLiving zombie = new AbilityHitLiving(rig.bench.adapt, rig.adaptationOf("excavation", ExcavationEarthMover.class),
        Id.minecraft("zombie"), new Loc(rig.bench.world, x, Y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return rig.bench.world.add(zombie);
  }

  /** Sends the wave and waits for it to settle and any slam to land. */
  private void wave() {
    rig.bench.player.setSneaking(true);
    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    rig.bench.advance(20);
  }

  private List<BlockRef> berm() {
    List<BlockRef> cells = new ArrayList<>();
    for (int x = -4; x <= 10; x++) {
      for (int y = Y; y <= Y + 4; y++) {
        for (int z = -8; z <= 8; z++) {
          BlockRef block = rig.bench.world.blockAt(x, y, z);
          if (block.type().equals(DIRT)) {
            cells.add(block);
          }
        }
      }
    }
    return cells;
  }

  @Test
  void aBermRisesAcrossTheWavesEnd() {
    learn(1);

    wave();

    List<BlockRef> berm = berm();
    assertThat(berm).hasSize(10);
    assertThat(berm).allMatch((BlockRef cell) -> cell.x() == END_X && Math.abs(cell.z()) <= 2 && cell.y() < Y + 2);
    assertThat(rig.bench.profile.getData().getStat("architect.berm-wave.raised")).isEqualTo(1D);
  }

  @Test
  void theThirdLevelBermIsWiderAndTaller() {
    learn(3);

    wave();

    List<BlockRef> berm = berm();
    assertThat(berm).hasSize(27);
    assertThat(berm).anyMatch((BlockRef cell) -> cell.y() == Y + 2 && Math.abs(cell.z()) == 4);
  }

  @Test
  void aThrownMobThatHitsTheBermTakesImpactDamageAndSlows() {
    learn(1);
    FakeLiving near = zombie(2.5D, 0.5D);
    FakeLiving far = zombie(1.0D, 0.5D);

    wave();

    assertThat(near.damageTaken() - far.damageTaken()).isEqualTo(3D);
    assertThat(near.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(rig.bench.profile.getData().getStat("architect.berm-wave.impacts")).isEqualTo(1D);
  }

  @Test
  void noBermCellRisesWithinTwoBlocksOfAPlayer() {
    learn(1);
    FakePlayer other = rig.bench.world.add(new FakePlayer("Other", new Loc(rig.bench.world, END_X + 0.5D, Y, 2.5D)));

    wave();

    List<BlockRef> berm = berm();
    assertThat(berm).isNotEmpty();
    assertThat(berm).noneMatch((BlockRef cell) -> Math.abs(cell.x() - other.location().blockX()) <= 2
        && Math.abs(cell.z() - other.location().blockZ()) <= 2);
  }

  @Test
  void aBrokenBermBlockDropsNothing() {
    learn(1);
    wave();
    BlockRef cell = berm().getFirst();

    rig.bench.platform.protection().attemptBreak(rig.bench.player, cell);
    rig.bench.advance(2);

    assertThat(rig.bench.count(DIRT)).isZero();
  }

  @Test
  void theBermCrumblesBackAfterItsStandTime() {
    learn(1);
    wave();
    assertThat(berm()).isNotEmpty();

    rig.bench.advance(8 * 20 + 5);

    assertThat(berm()).isEmpty();
    assertThat(rig.bench.count(DIRT)).isZero();
  }

  @Test
  void aBermLeftByACrashIsRestoredWhenItsChunkLoads() {
    learn(1);
    wave();
    assertThat(berm()).isNotEmpty();

    rig.bench.restart();
    rig.bench.adapt.post(new ChunkEvent(rig.bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    rig.bench.adapt.post(new ChunkEvent(rig.bench.world, new ChunkPos(0, -1), ChunkEvent.Phase.LOAD, false));
    rig.bench.advance(2);

    assertThat(berm()).isEmpty();
  }

  @Test
  void withoutTheMutationAWaveRaisesNothing() {
    rig.adaptation("excavation", ExcavationEarthMover.class, 1);
    configure(rig.adaptationOf("excavation", ExcavationEarthMover.class), "radiusFactor", 0D);

    wave();

    assertThat(berm()).isEmpty();
  }
}
