package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Architect, second ability: Glasswork Flask raises a stained glass wall where a sneaking throw breaks. */
class GlassworkFlaskTest {
  private static final int SURFACE = SignatureBench.Y - 1;
  private static final double AHEAD = 6.5D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillArchitect.class));
    BrewTestKit.registries(bench.platform);
    for (int x = -12; x <= 12; x++) {
      for (int z = -4; z <= 12; z++) {
        bench.world.set(x, SURFACE, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void flask(int level) {
    bench.ability("brewing", "architect", AbilitySlot.SECOND, level);
  }

  /** Throws a brewed splash straight ahead along +z that breaks just above the ground {@code AHEAD} blocks out. */
  private PotionSplashEvent toss(boolean sneaking) {
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "regeneration");
    bench.player.setSneaking(sneaking);
    FakeProjectile thrown = new FakeProjectile(potion.type(), bench.player.eyeLocation());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    bench.world.add(thrown);
    bench.adapt.post(new ProjectileLaunchEvent(thrown));
    thrown.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 0.05D, AHEAD));
    PotionSplashEvent splash = bench.adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), new LinkedHashMap<>()));
    bench.advance(1);
    return splash;
  }

  private int glass() {
    int count = 0;
    for (int x = -12; x <= 12; x++) {
      for (int y = SignatureBench.Y; y <= SignatureBench.Y + 6; y++) {
        for (int z = -4; z <= 12; z++) {
          if (bench.world.blockAt(x, y, z).type().path().endsWith("_stained_glass")) {
            count++;
          }
        }
      }
    }
    return count;
  }

  private BlockRef wallCell(int x, int row) {
    return bench.world.blockAt(x, SignatureBench.Y + row, (int) Math.floor(AHEAD));
  }

  @Test
  void aSneakingThrowRaisesAFiveByThreeWallAcrossTheThrowAtLevelOne() {
    flask(1);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.GLASSWORK_FLASK);

    PotionSplashEvent e = toss(true);

    assertThat(e.isCancelled()).isFalse();
    assertThat(glass()).isEqualTo(15);
    assertThat(wallCell(-2, 0).type().path()).endsWith("_stained_glass");
    assertThat(wallCell(2, 2).type().path()).endsWith("_stained_glass");
    assertThat(wallCell(3, 0).isAir()).isTrue();
    assertThat(cues).hasSize(1);
  }

  @Test
  void theWallIsTheGlassNearestThePotionColour() {
    assertThat(GlassworkFlask.glassFor(Rgb.of(0xB02E26))).isEqualTo(Id.minecraft("red_stained_glass"));
    assertThat(GlassworkFlask.glassFor(Rgb.of(0x3C44AA))).isEqualTo(Id.minecraft("blue_stained_glass"));
  }

  @Test
  void levelThreeRaisesANineByFiveWall() {
    flask(3);

    toss(true);

    assertThat(glass()).isEqualTo(45);
  }

  @Test
  void onlyFiresWhenSneaking() {
    flask(3);

    toss(false);

    assertThat(glass()).isZero();
  }

  @Test
  void neverReplacesABlockThatIsNotAir() {
    flask(1);
    bench.world.set(0, SignatureBench.Y + 1, (int) Math.floor(AHEAD), "dirt");

    toss(true);

    assertThat(wallCell(0, 1).type()).isEqualTo(Id.minecraft("dirt"));
    assertThat(glass()).isEqualTo(14);
  }

  @Test
  void leavesTheCellsACreatureStandsIn() {
    flask(1);
    MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, AHEAD);

    toss(true);

    assertThat(wallCell(1, 0).isAir()).isTrue();
    assertThat(wallCell(1, 1).isAir()).isTrue();
    assertThat(glass()).isEqualTo(13);
  }

  @Test
  void respectsClaimsBlockByBlock() {
    flask(1);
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
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() < 1;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      toss(true);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(glass()).isEqualTo(9);
    assertThat(wallCell(1, 0).isAir()).isTrue();
  }

  @Test
  void theWallShattersWhenItsTimeRunsOut() {
    flask(1);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.GLASSWORK_FLASK);
    toss(true);

    bench.advance(158);
    assertThat(glass()).isEqualTo(15);
    bench.advance(2);

    assertThat(glass()).isZero();
    assertThat(cues).hasSize(2);
  }

  @Test
  void aChunkLoadClearsAWallLeftBehind() {
    flask(1);
    toss(true);

    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(-1, 0), ChunkEvent.Phase.LOAD, false));
    bench.advance(2);

    assertThat(glass()).isZero();
  }

  @Test
  void breakingAPaneTakesItDownWithNoDrop() {
    flask(1);
    toss(true);

    bench.breakBlock(wallCell(0, 0));

    assertThat(wallCell(0, 0).isAir()).isTrue();
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void theCooldownBlocksASecondWall() {
    flask(1);
    toss(true);
    bench.advance(161);
    assertThat(glass()).isZero();

    toss(true);

    assertThat(glass()).isZero();
    assertThat(bench.ready(bench.handler("brewing", "architect", AbilitySlot.SECOND, GlassworkFlask.class))).isFalse();
  }
}
