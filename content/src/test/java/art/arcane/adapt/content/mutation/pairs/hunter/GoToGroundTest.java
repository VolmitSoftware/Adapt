package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.value.BlockFace;
import java.util.List;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;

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

  @Test
  void quittingUnderLeavesYouOnTheSurfaceWithTheGroundClosed() {
    hunter.learn(AbilitySlot.FIRST, 1);
    ground("gravel");
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    hunter.bench.adapt.post(new PlayerQuitEvent(hunter.bench.player));
    hunter.bench.player.setOnline(false);

    assertThat(hunter.bench.player.location().y()).isEqualTo(Y);
    assertThat(at(Y)).isEqualTo(Id.minecraft("air"));
    assertThat(at(Y - 1)).isEqualTo(Id.minecraft("gravel"));
    assertThat(at(Y - 2)).isEqualTo(Id.minecraft("gravel"));
  }

  @Test
  void dyingUnderDoesNotPullTheRespawnedPlayerBackToThePit() {
    hunter.learn(AbilitySlot.FIRST, 1);
    ground("dirt");
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    hunter.bench.adapt.post(new PlayerDeathEvent(hunter.bench.player, null, null, null, DamageCause.FIRE_TICK,
        new ArrayList<>(), 0, false, false, 0, 0, 0));
    Loc spawn = new Loc(hunter.bench.world, 40.5D, Y, 40.5D);
    hunter.bench.player.moveTo(spawn);
    hunter.bench.advance(45);

    assertThat(hunter.bench.player.location().x()).isEqualTo(40.5D);
    assertThat(at(Y - 1)).isEqualTo(Id.minecraft("dirt"));
    assertThat(at(Y - 2)).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void theLidOverThePitCannotBeMined() {
    hunter.learn(AbilitySlot.FIRST, 1);
    ground("clay");
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    BlockBreakEvent mined = hunter.bench.breakBlock(hunter.bench.world.blockAt(0, Y, 0));

    assertThat(mined.isCancelled()).isTrue();
  }

  private void ground(String type) {
    hunter.bench.world.set(new BlockPos(0, Y - 1, 0), FakeBlockState.of(type));
    hunter.bench.world.set(new BlockPos(0, Y - 2, 0), FakeBlockState.of(type));
  }

  private Id at(int y) {
    return hunter.bench.world.blockAt(0, y, 0).type();
  }

  @Test
  void aPistonCannotPushTheLidAway() {
    hunter.learn(AbilitySlot.FIRST, 1);
    ground("dirt");
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    BlockPistonEvent pushed = hunter.bench.adapt.post(new BlockPistonEvent(hunter.bench.world.blockAt(-1, Y, 0),
        BlockFace.EAST, true, new ArrayList<>(List.of(hunter.bench.world.blockAt(0, Y, 0)))));

    assertThat(pushed.isCancelled()).isTrue();
  }

  @Test
  void anEndermanCannotTakeTheLid() {
    hunter.learn(AbilitySlot.FIRST, 1);
    ground("dirt");
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    EntityChangeBlockEvent taken = hunter.bench.adapt.post(new EntityChangeBlockEvent(hunter.bench.player,
        hunter.bench.world.blockAt(0, Y, 0), FakeBlockState.of("air")));

    assertThat(taken.isCancelled()).isTrue();
  }
}
