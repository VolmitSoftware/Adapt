package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Architect, first ability: Mortar Flask pours the off-hand block into the hole a brewed splash breaks over. */
class MortarFlaskTest {
  private static final int SURFACE = SignatureBench.Y - 1;
  private static final Id STONE = Id.minecraft("stone");
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillArchitect.class));
    BrewTestKit.registries(bench.platform);
    for (int x = -10; x <= 16; x++) {
      for (int z = -10; z <= 10; z++) {
        for (int y = SURFACE - 6; y <= SURFACE; y++) {
          bench.world.set(x, y, z, "bricks");
        }
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void flask(int level) {
    bench.ability("brewing", "architect", AbilitySlot.FIRST, level);
  }

  /** Clears a box of cells from {@code x0, z0} to {@code x1, z1}, {@code depth} cells down from the surface. */
  private List<BlockRef> dig(int x0, int z0, int x1, int z1, int depth) {
    List<BlockRef> cells = new ArrayList<>();
    for (int y = SURFACE - depth + 1; y <= SURFACE; y++) {
      for (int x = x0; x <= x1; x++) {
        for (int z = z0; z <= z1; z++) {
          bench.world.set(x, y, z, "air");
          cells.add(bench.world.blockAt(x, y, z));
        }
      }
    }
    return cells;
  }

  private void offHand(Id block, int amount) {
    bench.player.inventory().setOffHand(new FakeItem(block, amount));
  }

  /** Throws a splash the player brewed, standing or sneaking, that breaks just above the surface at {@code x, z}. */
  private PotionSplashEvent toss(ItemRef potion, boolean sneaking, double x, double z) {
    bench.player.setSneaking(sneaking);
    FakeProjectile thrown = new FakeProjectile(potion.type(), bench.player.eyeLocation());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    bench.world.add(thrown);
    bench.adapt.post(new ProjectileLaunchEvent(thrown));
    thrown.moveTo(new Loc(bench.world, x, SignatureBench.Y + 0.05D, z));
    PotionSplashEvent splash = bench.adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), new LinkedHashMap<>()));
    bench.advance(20);
    return splash;
  }

  private PotionSplashEvent toss(double x, double z) {
    return toss(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "swiftness"), false, x, z);
  }

  private int filled(List<BlockRef> cells, Id type) {
    return bench.placed(type, cells);
  }

  @Test
  void aStandingThrowFillsThePitLevelWithTheSurface() {
    flask(1);
    offHand(STONE, 64);
    List<BlockRef> pit = dig(3, -1, 5, 1, 2);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.MORTAR_FLASK);

    PotionSplashEvent e = toss(4.5D, 0.5D);

    assertThat(e.isCancelled()).isFalse();
    assertThat(filled(pit, STONE)).isEqualTo(18);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(46);
    assertThat(cues).hasSize(1);
  }

  @Test
  void thePourFillsTheLowestConnectedCellsFirst() {
    flask(1);
    offHand(STONE, 9);
    dig(3, -1, 5, 1, 2);

    toss(4.5D, 0.5D);

    for (int x = 3; x <= 5; x++) {
      for (int z = -1; z <= 1; z++) {
        assertThat(bench.world.blockAt(x, SURFACE - 1, z).type()).isEqualTo(STONE);
        assertThat(bench.world.blockAt(x, SURFACE, z).isAir()).isTrue();
      }
    }
  }

  @Test
  void neverFillsAboveTheImpactOrPastTheRadius() {
    flask(1);
    offHand(STONE, 64);
    List<BlockRef> trench = dig(0, 0, 14, 0, 1);

    toss(4.5D, 0.5D);

    for (BlockRef cell : trench) {
      assertThat(cell.type()).isEqualTo(Math.abs(cell.x() - 4) <= 4 ? STONE : Id.minecraft("air"));
    }
    for (int x = -4; x <= 14; x++) {
      for (int z = -4; z <= 4; z++) {
        assertThat(bench.world.blockAt(x, SignatureBench.Y, z).isAir()).isTrue();
      }
    }
  }

  @Test
  void aHigherLevelPoursFartherAndMore() {
    flask(3);
    offHand(STONE, 64);
    List<BlockRef> trench = dig(0, 0, 14, 0, 1);

    toss(4.5D, 0.5D);

    assertThat(filled(trench, STONE)).isEqualTo(13);
    assertThat(bench.world.blockAt(13, SURFACE, 0).isAir()).isTrue();
  }

  @Test
  void blocksComeFromTheInventoryAndSupplyLineContainers() {
    flask(1);
    offHand(STONE, 4);
    ItemRef shulker = new FakeItem(Id.minecraft("shulker_box"), 1);
    shulker.setContainerContents(List.of(new FakeItem(STONE, 32)));
    bench.player.inventory().setItem(9, shulker);
    List<BlockRef> pit = dig(3, -1, 5, 1, 2);

    toss(4.5D, 0.5D);

    assertThat(filled(pit, STONE)).isEqualTo(18);
    assertThat(bench.player.inventory().item(9).containerContents().orElseThrow().stream()
        .mapToInt((ItemRef stored) -> stored.isEmpty() ? 0 : stored.amount()).sum()).isLessThan(32);
  }

  @Test
  void stopsAtTheBlockCap() {
    flask(1);
    offHand(STONE, 64);
    bench.player.inventory().setItem(9, new FakeItem(STONE, 64));
    List<BlockRef> pit = dig(2, -2, 6, 2, 5);

    toss(4.5D, 0.5D);

    assertThat(filled(pit, STONE)).isEqualTo(64);
  }

  @Test
  void leavesTheCellsALivingCreatureStandsIn() {
    flask(1);
    offHand(STONE, 64);
    List<BlockRef> pit = dig(3, -1, 5, 1, 2);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SURFACE - 1, -0.5D);

    toss(4.5D, 0.5D);

    assertThat(bench.world.blockAt(3, SURFACE - 1, -1).isAir()).isTrue();
    assertThat(bench.world.blockAt(3, SURFACE, -1).isAir()).isTrue();
    assertThat(filled(pit, STONE)).isEqualTo(16);
    assertThat(zombie.isValid()).isTrue();
  }

  @Test
  void neverReplacesASolidBlock() {
    flask(1);
    offHand(STONE, 64);
    List<BlockRef> pit = dig(3, -1, 5, 1, 2);
    bench.world.set(4, SURFACE - 1, 0, "dirt");

    toss(4.5D, 0.5D);

    assertThat(bench.world.blockAt(4, SURFACE - 1, 0).type()).isEqualTo(DIRT);
    assertThat(filled(pit, STONE)).isEqualTo(17);
  }

  @Test
  void stopsAtAClaimEdge() {
    flask(1);
    offHand(STONE, 64);
    List<BlockRef> trench = dig(0, 0, 8, 0, 1);
    Protector claim = new Protector() {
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
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() < 6;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      toss(4.5D, 0.5D);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    for (BlockRef cell : trench) {
      assertThat(cell.type()).isEqualTo(cell.x() < 6 ? STONE : Id.minecraft("air"));
    }
  }

  @Test
  void aSneakingThrowRaisesGlassworkFlaskInsteadOfAPour() {
    bench.kit.mutate("brewing", "architect");
    bench.kit.learn("brewing", "architect", AbilitySlot.FIRST, 1);
    bench.kit.learn("brewing", "architect", AbilitySlot.SECOND, 1);
    offHand(STONE, 64);
    List<BlockRef> pit = dig(3, -1, 5, 1, 2);
    List<?> walls = BrewTestKit.cues(bench, BrewingDeclarations.Cues.GLASSWORK_FLASK);

    toss(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "swiftness"), true, 4.5D, 0.5D);

    assertThat(filled(pit, STONE)).isZero();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(64);
    assertThat(walls).hasSize(1);
  }

  @Test
  void pouredBlocksAreRecordedAsPlacedSoBreakingThemPaysNoXp() {
    flask(1);
    offHand(STONE, 64);
    List<BlockRef> pit = dig(3, -1, 5, 1, 2);

    toss(4.5D, 0.5D);

    for (BlockRef cell : pit) {
      assertThat(XpProvenance.wasPlaced(cell)).isTrue();
    }
  }

  @Test
  void theCooldownBlocksASecondPourAndShowsOnTheHud() {
    flask(1);
    offHand(STONE, 64);
    dig(3, -1, 5, 1, 1);
    List<BlockRef> second = dig(-6, -1, -4, 1, 1);

    toss(4.5D, 0.5D);
    toss(-4.5D, 0.5D);

    assertThat(filled(second, STONE)).isZero();
    assertThat(bench.ready(bench.handler("brewing", "architect", AbilitySlot.FIRST, MortarFlask.class))).isFalse();
  }

  @Test
  void needsABlockInTheOffHandAndAPotionTheThrowerBrewed() {
    flask(1);
    List<BlockRef> pit = dig(3, -1, 5, 1, 2);
    toss(4.5D, 0.5D);
    assertThat(filled(pit, STONE)).isZero();

    offHand(STONE, 64);
    ItemRef theirs = Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("swiftness"));
    Brews.stamp(theirs, UUID.randomUUID());
    toss(theirs, false, 4.5D, 0.5D);
    assertThat(filled(pit, STONE)).isZero();
  }
}
