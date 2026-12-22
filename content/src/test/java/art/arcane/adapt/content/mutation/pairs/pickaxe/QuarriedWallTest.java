package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Blocking, second ability: Quarried Wall closes a tunnel or cave mouth with its own rock. */
class QuarriedWallTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private LivingWall wall;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBlocking.class));
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.inventory().setItem(1, FakeItem.tool("diamond_pickaxe", 1561));
    box(-6, 6, Y - 2, Y + 6, 1, 6, "stone");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("pickaxe", "blocking", AbilitySlot.SECOND, level);
    wall = bench.upgrade("blocking", LivingWall.class, 1);
  }

  private void box(int x0, int x1, int y0, int y1, int z0, int z1, String type) {
    for (int x = x0; x <= x1; x++) {
      for (int y = y0; y <= y1; y++) {
        for (int z = z0; z <= z1; z++) {
          bench.world.set(x, y, z, type);
        }
      }
    }
  }

  /** A tunnel {@code width} wide, {@code height} tall, one cell deep from z 1, centred on x 0 and floored at the feet. */
  private void tunnel(int halfLeft, int halfRight, int height) {
    box(halfLeft, halfRight, Y, Y + height - 1, 1, 6, "air");
  }

  private BlockRef cell(int x, int y, int z) {
    return bench.world.blockAt(x, y, z);
  }

  private void plant() {
    bench.player.setBlocking(true);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.advance(25);
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    bench.advance(2);
  }

  private LivingWall.Span span() {
    return wall.span(bench.player.uuid());
  }

  @Test
  void aOneByTwoTunnelIsSealedExactly() {
    learn(1);
    tunnel(0, 0, 2);

    plant();

    assertThat(cell(0, Y, 1).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(cell(0, Y + 1, 1).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(cell(0, Y, 2).isAir()).isTrue();
    assertThat(cell(0, Y + 1, 2).isAir()).isTrue();
    assertThat(span().blocks()).hasSize(2);
  }

  @Test
  void aRaggedOpeningUpToTheLevelSizeIsSealedCellForCell() {
    learn(1);
    box(-2, 2, Y, Y, 1, 6, "air");
    box(-1, 2, Y + 1, Y + 1, 1, 6, "air");
    box(0, 1, Y + 2, Y + 2, 1, 6, "air");

    plant();

    assertThat(span().blocks()).hasSize(11);
    assertThat(cell(-2, Y, 1).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(cell(-2, Y + 1, 1).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(cell(2, Y + 2, 1).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(cell(1, Y + 2, 2).isAir()).isTrue();
  }

  @Test
  void anOpeningWiderThanTheLevelAllowsIsLeftToTheGlassWall() {
    learn(1);
    box(-3, 3, Y, Y + 1, 1, 6, "air");

    plant();

    assertThat(cell(0, Y, 1).isAir()).isTrue();
    assertThat(cell(0, Y + 1, 1).isAir()).isTrue();
    assertThat(span()).isNotNull();
  }

  @Test
  void aHigherLevelSealsALargerOpening() {
    learn(3);
    box(-4, 4, Y, Y + 4, 1, 6, "air");

    plant();

    assertThat(span().blocks()).hasSize(45);
    assertThat(cell(-4, Y, 1).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void theShieldComesBackToTheHandOnPlant() {
    learn(1);
    tunnel(0, 0, 2);

    plant();

    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("shield"));
  }

  @Test
  void thePlugIsCutFromTheRockAroundIt() {
    learn(1);
    box(-3, 3, Y - 2, Y + 4, 1, 6, "deepslate");
    cell(1, Y, 1).setType(Id.minecraft("deepslate_iron_ore"), false);
    tunnel(0, 0, 2);

    plant();

    assertThat(cell(0, Y, 1).type()).isEqualTo(Id.minecraft("deepslate"));
    assertThat(cell(0, Y + 1, 1).type()).isEqualTo(Id.minecraft("deepslate"));
  }

  @Test
  void miningOnePlugBlockOpensASlitAndKeepsTheRest() {
    learn(1);
    box(-1, 1, Y, Y + 2, 1, 6, "air");
    plant();
    assertThat(span().blocks()).hasSize(9);

    BlockBreakEvent mined = bench.breakBlock(cell(0, Y + 1, 1));
    bench.advance(2);

    assertThat(mined.isCancelled()).isTrue();
    assertThat(cell(0, Y + 1, 1).isAir()).isTrue();
    assertThat(cell(1, Y + 1, 1).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(span().blocks()).hasSize(8);
  }

  @Test
  void miningThreePlugBlocksOpensTheWholePlug() {
    learn(1);
    box(-1, 1, Y, Y + 2, 1, 6, "air");
    plant();

    bench.breakBlock(cell(0, Y, 1));
    bench.breakBlock(cell(0, Y + 1, 1));
    bench.breakBlock(cell(0, Y + 2, 1));
    bench.advance(2);

    assertThat(span().blocks()).isEmpty();
    assertThat(cell(1, Y, 1).isAir()).isTrue();
    assertThat(cell(-1, Y + 2, 1).isAir()).isTrue();
  }

  @Test
  void aCellAnEntityOccupiesIsNeverFilled() {
    learn(1);
    tunnel(0, 0, 2);
    MutationKit.zombie(bench.world, 0.5D, Y, 1.5D);

    plant();

    assertThat(cell(0, Y, 1).isAir()).isTrue();
    assertThat(cell(0, Y + 1, 1).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void thePlugDropsNothingAndClearsWhenTheOwnerLogsOut() {
    learn(1);
    tunnel(0, 0, 2);
    plant();
    int before = bench.world.entities().size();

    bench.breakBlock(cell(0, Y, 1));
    bench.advance(2);
    assertThat(bench.world.entities().size()).isEqualTo(before);

    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(2);

    assertThat(cell(0, Y + 1, 1).isAir()).isTrue();
  }

  @Test
  void thePlugSinksBackWhenItsTimeIsUp() {
    learn(1);
    tunnel(0, 0, 2);
    plant();

    bench.advance(500);
    assertThat(cell(0, Y + 1, 1).type()).isEqualTo(Id.minecraft("stone"));
    bench.advance(300);

    assertThat(cell(0, Y + 1, 1).isAir()).isTrue();
  }

  @Test
  void claimedSpaceIsRefused() {
    learn(1);
    tunnel(0, 0, 2);
    Protector deny = new DenyPlacing();
    AdaptApi.protection().register(deny);
    try {
      plant();
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(cell(0, Y, 1).isAir()).isTrue();
    assertThat(cell(0, Y + 1, 1).isAir()).isTrue();
  }

  @Test
  void withoutAPickaxeOnTheHotbarTheGlassWallStands() {
    learn(1);
    bench.player.inventory().setItem(1, FakeItem.empty());
    tunnel(0, 0, 2);

    plant();

    assertThat(cell(0, Y, 1).isAir()).isTrue();
    assertThat(span()).isNotNull();
  }

  @Test
  void facingSolidRockSealsNothing() {
    learn(1);

    plant();

    assertThat(cell(0, Y, 1).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(span()).isNull();
  }

  /** Refuses block placement everywhere. */
  private static final class DenyPlacing implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
