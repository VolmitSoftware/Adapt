package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Excavation, second ability: a sneaking splash dissolves a crater of soft ground into the pack. */
class SappersFlaskTest {
  private static final Id SAND = Id.minecraft("sand");
  private static final Id STONE = Id.minecraft("stone");
  private static final int TOP = SignatureBench.Y - 1;
  /** Lattice cells within radius 2 of the impact block, at or below it: 13 + 9 + 1. */
  private static final int LEVEL_ONE_CELLS = 23;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ItemRef shovel;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillExcavation.class));
    BrewTestKit.registries(bench.platform);
    for (int x = -1; x <= 9; x++) {
      for (int z = -1; z <= 9; z++) {
        for (int y = TOP - 5; y <= TOP; y++) {
          bench.world.set(x, y, z, "sand");
        }
      }
    }
    shovel = FakeItem.tool("iron_shovel", 250);
    bench.player.holding(shovel);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    bench.ability("brewing", "excavation", AbilitySlot.SECOND, level);
  }

  private void toss(boolean sneaking) {
    toss(sneaking, 4.5D);
  }

  private void toss(boolean sneaking, double x) {
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "weakness");
    bench.player.setSneaking(sneaking);
    FakeProjectile thrown = new FakeProjectile(potion.type(), bench.player.eyeLocation());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    bench.world.add(thrown);
    bench.adapt.post(new ProjectileLaunchEvent(thrown));
    thrown.moveTo(new Loc(bench.world, x, SignatureBench.Y + 0.05D, 4.5D));
    bench.adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), new LinkedHashMap<>()));
    bench.player.setSneaking(false);
    bench.advance(20);
  }

  private int dug() {
    int open = 0;
    for (int x = -1; x <= 9; x++) {
      for (int z = -1; z <= 9; z++) {
        for (int y = TOP - 5; y <= TOP; y++) {
          open += bench.world.blockAt(x, y, z).isAir() ? 1 : 0;
        }
      }
    }
    return open;
  }

  @Test
  void aSneakingThrowDissolvesACraterIntoThePackAtLevelOne() {
    learn(1);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.SAPPERS_FLASK);

    toss(true);

    assertThat(dug()).isEqualTo(LEVEL_ONE_CELLS);
    assertThat(bench.world.blockAt(4, TOP, 4).isAir()).isTrue();
    assertThat(bench.world.blockAt(4, TOP - 3, 4).type()).isEqualTo(SAND);
    assertThat(bench.count(SAND)).isEqualTo(LEVEL_ONE_CELLS);
    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().integer("count", 0)).isEqualTo(LEVEL_ONE_CELLS);
  }

  @Test
  void aHigherLevelDigsAWiderCrater() {
    learn(3);

    toss(true);

    assertThat(dug()).isGreaterThan(LEVEL_ONE_CELLS);
    assertThat(bench.world.blockAt(7, TOP, 4).isAir()).isTrue();
    assertThat(bench.world.blockAt(4, TOP - 3, 4).isAir()).isTrue();
  }

  @Test
  void aStandingThrowDigsNothing() {
    learn(3);

    toss(false);

    assertThat(dug()).isZero();
  }

  @Test
  void softBlocksOnly() {
    learn(1);
    bench.world.set(5, TOP, 4, "stone").set(4, TOP - 1, 4, "stone");

    toss(true);

    assertThat(bench.world.blockAt(5, TOP, 4).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(4, TOP - 1, 4).type()).isEqualTo(STONE);
    assertThat(bench.count(SAND)).isEqualTo(LEVEL_ONE_CELLS - 2);
  }

  @Test
  void placedBlocksAreSkipped() {
    learn(1);
    XpProvenance.recordPlacement(bench.world.blockAt(3, TOP, 4), bench.player);
    assertThat(XpProvenance.isPlayerPlaced(bench.world.blockAt(3, TOP, 4))).isTrue();

    toss(true);

    assertThat(bench.world.blockAt(3, TOP, 4).type()).isEqualTo(SAND);
    assertThat(dug()).isEqualTo(LEVEL_ONE_CELLS - 1);
  }

  @Test
  void dropsGoToTheInventoryWithTheBestHotbarShovelAndNoWear() {
    learn(1);
    ItemRef best = FakeItem.tool("diamond_shovel", 1500);
    best.setEnchantment(Id.minecraft("fortune"), 3);
    bench.player.inventory().setItem(5, best);
    List<Id> tools = new ArrayList<>();
    bench.adapt.bus().register(new Object(), BlockBreakEvent.class,
        (BlockBreakEvent e) -> tools.add(e.player().inventory().mainHand().type()));

    toss(true);

    assertThat(tools).hasSize(LEVEL_ONE_CELLS).containsOnly(Id.minecraft("diamond_shovel"));
    assertThat(bench.count(SAND)).isEqualTo(LEVEL_ONE_CELLS);
    assertThat(bench.player.inventory().item(5).damage()).isZero();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_shovel"));
    assertThat(bench.player.inventory().mainHand().damage()).isZero();
  }

  @Test
  void claimsAreRespected() {
    learn(1);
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
        return check != ProtectionCheck.BLOCK_BREAK || location.blockX() < 4;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      toss(true);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    for (int x = 4; x <= 6; x++) {
      assertThat(bench.world.blockAt(x, TOP, 4).type()).isEqualTo(SAND);
    }
    assertThat(bench.world.blockAt(3, TOP, 4).isAir()).isTrue();
  }

  @Test
  void theCooldownHoldsTheNextCrater() {
    learn(1);

    toss(true);
    int first = dug();
    toss(true, 0.5D);

    assertThat(dug()).isEqualTo(first);
  }
}
