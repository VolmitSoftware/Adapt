package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.mutation.pairs.AfterHit;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Nether leading Blocking, second ability: Molten Wall sears mobs at a planted wall, eats fireballs and bursts on pickup. */
class MoltenWallTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private LivingWall livingWall;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillBlocking.class, "blocking");
    nether.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aFireballHittingTheWallDoesNotExplode() {
    List<BlockRef> glass = plant(1);
    BlockRef cell = glass.get(0);
    FakeProjectile fireball = nether.fireball(cell.center());

    ProjectileHitEvent hit = nether.hitBlock(fireball, cell, BlockFace.SOUTH);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(fireball.isValid()).isFalse();
    assertThat(AfterHit.burst(nether.bench, fireball).isCancelled()).isTrue();
  }

  @Test
  void aFireballHittingOtherGroundStillLands() {
    plant(1);
    BlockRef ground = nether.bench.world.blockAt(new BlockPos(8, 60, 8));
    FakeProjectile fireball = nether.fireball(ground.center());

    ProjectileHitEvent hit = nether.hitBlock(fireball, ground, BlockFace.UP);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(fireball.isValid()).isTrue();
    assertThat(AfterHit.burst(nether.bench, fireball).isCancelled()).isFalse();
  }

  @Test
  void mobsAgainstTheWallAreSeared() {
    List<BlockRef> glass = plant(1);
    FakeLiving pressing = beside(glass.get(0), 1.1D);
    FakeLiving far = beside(glass.get(0), 6D);

    nether.bench.advance(21);

    NetherBurn.Sear sear = NetherBurn.state(pressing);
    assertThat(sear).isNotNull();
    assertThat(sear.dps()).isEqualTo(2D);
    assertThat(NetherBurn.state(far)).isNull();
  }

  @Test
  void theTopLevelSearsHarder() {
    List<BlockRef> glass = plant(3);
    FakeLiving pressing = beside(glass.get(0), 1.1D);

    nether.bench.advance(21);

    assertThat(NetherBurn.state(pressing).dps()).isEqualTo(4D);
  }

  @Test
  void playersAreNotSeared() {
    List<BlockRef> glass = plant(3);
    BlockRef cell = glass.get(0);
    FakePlayer other = nether.bench.platform.player("Passerby", cell.x() + 0.5D, cell.y(), cell.z() + 1.6D);

    nether.bench.advance(41);

    assertThat(NetherBurn.state(other)).isNull();
  }

  @Test
  void theBurstScalesWithCaughtShots() {
    List<BlockRef> glass = plant(1);
    catchShots(glass, 3);
    FakeLiving crowd = atMiddle(glass);

    pickUp(glass.get(0));

    assertThat(crowd.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void theBurstCapsAtTheLevelCap() {
    List<BlockRef> glass = plant(1);
    catchShots(glass, 8);
    FakeLiving crowd = atMiddle(glass);

    pickUp(glass.get(0));

    assertThat(crowd.damageTaken()).isCloseTo(10D, within(1.0E-9D));
    MoltenWall wall = nether.bench.handler("nether", "blocking", AbilitySlot.SECOND, MoltenWall.class);
    assertThat(wall.burst(8, 3)).isEqualTo(16D);
    assertThat(wall.burst(20, 3)).isEqualTo(20D);
  }

  @Test
  void aWallWithNoCaughtShotsBurstsNothing() {
    List<BlockRef> glass = plant(1);
    FakeLiving crowd = atMiddle(glass);

    pickUp(glass.get(0));

    assertThat(crowd.damageTaken()).isZero();
  }

  private List<BlockRef> plant(int level) {
    nether.learn(AbilitySlot.SECOND, level, MoltenWall.class);
    livingWall = nether.bench.upgrade("blocking", LivingWall.class, 1);
    FakePlayer player = nether.bench.player;
    player.setBlocking(true);
    player.setSneaking(true);
    nether.bench.adapt.post(new PlayerToggleSneakEvent(player, true));
    nether.bench.advance(25);
    player.setSneaking(false);
    nether.bench.adapt.post(new PlayerToggleSneakEvent(player, false));
    player.setBlocking(false);
    LivingWall.Span span = livingWall.span(player.uuid());
    assertThat(span).isNotNull();
    return span.blocks();
  }

  private void catchShots(List<BlockRef> glass, int count) {
    for (int shot = 0; shot < count; shot++) {
      BlockRef cell = glass.get(shot % glass.size());
      nether.hitBlock(nether.fireball(cell.center()), cell, BlockFace.SOUTH);
    }
  }

  private void pickUp(BlockRef block) {
    nether.bench.advance(11);
    nether.bench.adapt.post(new PlayerInteractEvent(nether.bench.player, InteractAction.RIGHT_CLICK_BLOCK, null,
        nether.bench.player.inventory().mainHand(), block, BlockFace.NORTH, null, UseResult.DEFAULT, UseResult.DEFAULT));
    assertThat(livingWall.span(nether.bench.player.uuid())).isNull();
  }

  private FakeLiving beside(BlockRef cell, double out) {
    double side = cell.z() + 0.5D > nether.bench.player.location().z() ? out : -out;
    return MutationKit.zombie(nether.bench.world, cell.x() + 0.5D, cell.y(), cell.z() + 0.5D + side);
  }

  private FakeLiving atMiddle(List<BlockRef> glass) {
    double x = 0D;
    double z = 0D;
    int y = Integer.MAX_VALUE;
    for (BlockRef cell : glass) {
      x += cell.x() + 0.5D;
      z += cell.z() + 0.5D;
      y = Math.min(y, cell.y());
    }
    Loc middle = new Loc(nether.bench.world, x / glass.size(), y, z / glass.size());
    return MutationKit.zombie(nether.bench.world, middle.x(), middle.y(), middle.z());
  }
}
