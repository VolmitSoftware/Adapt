package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Gravekeeper;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Excavation, first ability: a shovel stroke with bottled time erodes the soft ground behind it. */
class ErosionTest {
  private static final int Y = SignatureBench.Y;
  private static final int FACE = 3;
  private static final Id SAND = Id.minecraft("sand");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem shovel;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillExcavation.class));
    bench.world.drops(SAND, List.of(new FakeItem(SAND, 1)));
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    shovel = FakeItem.tool("iron_shovel", 250);
    bench.player.holding(shovel);
    for (int z = FACE; z <= FACE + 6; z++) {
      for (int x = -1; x <= 1; x++) {
        for (int y = Y; y <= Y + 2; y++) {
          bench.world.set(x, y, z, "sand");
        }
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level, double seconds) {
    bench.ability("chronos", "excavation", AbilitySlot.FIRST, level);
    bench.handler("chronos", "excavation", AbilitySlot.FIRST, Erosion.class);
    WatchBench.learnTimeLord(bench);
    bench.player.inventory().setHand(Hand.OFF_HAND, ChronoTimeBottle.withStoredSeconds(seconds));
  }

  private void stroke() {
    bench.platform.protection().attemptBreak(bench.player, bench.world.blockAt(0, Y + 1, FACE));
    bench.advance(25);
  }

  private int erodedLayers() {
    int layers = 0;
    for (int z = FACE + 1; z <= FACE + 6; z++) {
      if (!layerAir(z)) {
        break;
      }
      layers++;
    }
    return layers;
  }

  private boolean layerAir(int z) {
    for (int x = -1; x <= 1; x++) {
      for (int y = Y; y <= Y + 2; y++) {
        if (!bench.world.blockAt(x, y, z).isAir()) {
          return false;
        }
      }
    }
    return true;
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().hand(Hand.OFF_HAND));
  }

  @Test
  void aStrokeErodesTheFaceToTheLevelDepth() {
    learn(1, 20D);

    stroke();

    assertThat(erodedLayers()).isEqualTo(2);
    assertThat(bench.world.blockAt(0, Y + 1, FACE + 3).type()).isEqualTo(SAND);
  }

  @Test
  void theTopLevelErodesFourDeep() {
    learn(3, 20D);

    stroke();

    assertThat(erodedLayers()).isEqualTo(4);
    assertThat(layerAir(FACE + 5)).isFalse();
  }

  @Test
  void withoutABottleTheDigStaysVanilla() {
    learn(3, 20D);
    bench.player.inventory().setHand(Hand.OFF_HAND, FakeItem.empty());

    stroke();

    assertThat(erodedLayers()).isZero();
  }

  @Test
  void nonSoftBlocksStop() {
    learn(3, 20D);
    bench.world.set(0, Y + 1, FACE + 2, "stone");

    stroke();

    assertThat(bench.world.blockAt(0, Y + 1, FACE + 1).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y + 1, FACE + 2).type().path()).isEqualTo("stone");
    assertThat(bench.world.blockAt(0, Y + 1, FACE + 3).type()).as("the column stops at the stone").isEqualTo(SAND);
    assertThat(bench.world.blockAt(1, Y + 1, FACE + 3).isAir()).as("other columns run on").isTrue();
  }

  @Test
  void placedBlocksAreSkipped() {
    learn(3, 20D);
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.blockAt(0, Y + 1, FACE + 1), bench.player);
      stroke();
    } finally {
      marks.uninstall();
    }

    assertThat(bench.world.blockAt(0, Y + 1, FACE + 1).type()).isEqualTo(SAND);
    assertThat(bench.world.blockAt(0, Y + 1, FACE + 2).isAir()).isTrue();
  }

  @Test
  void erodedBlocksRollNoTreasureAndDropWhatAHandDigDrops() {
    learn(1, 20D);
    Gravekeeper keeper = bench.upgrade("excavation", Gravekeeper.class, 3);
    configure(keeper, "treasureChanceBase", 1D);
    configure(keeper, "bonusChanceBase", 0D);
    configure(keeper, "bonusChancePerLevel", 0D);

    stroke();

    assertThat(erodedLayers()).isEqualTo(2);
    assertThat(bench.profile.getData().getStat("excavation.gravekeeper.finds"))
        .as("only the swung block rolls").isEqualTo(1D);
    assertThat(bench.count(SAND)).isEqualTo(1 + 18);
  }

  @Test
  void costAndDurabilityAreCharged() {
    learn(1, 20D);
    int before = shovel.damage();

    stroke();

    assertThat(stored()).isCloseTo(20D - (18 * 0.2D), within(1.0E-6D));
    assertThat(bench.player.inventory().mainHand().damage() - before).isGreaterThanOrEqualTo(18);
  }

  @Test
  void aShortBottleErodesOnlyWhatItCanPay() {
    learn(1, 1D);

    stroke();

    int eroded = 0;
    for (int z = FACE + 1; z <= FACE + 2; z++) {
      for (int x = -1; x <= 1; x++) {
        for (int y = Y; y <= Y + 2; y++) {
          eroded += bench.world.blockAt(x, y, z).isAir() ? 1 : 0;
        }
      }
    }
    assertThat(eroded).isEqualTo(5);
    assertThat(stored()).isCloseTo(0D, within(1.0E-6D));
  }

  @Test
  void protectedBlocksAreSkipped() {
    learn(3, 20D);
    BlockRef claimed = bench.world.blockAt(0, Y + 1, FACE + 1);
    Protector claim = refusing(claimed);
    AdaptApi.protection().register(claim);
    try {
      stroke();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(claimed.type()).isEqualTo(SAND);
    assertThat(bench.world.blockAt(1, Y + 1, FACE + 1).isAir()).isTrue();
  }

  private static Protector refusing(BlockRef at) {
    return new Protector() {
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
        return check != ProtectionCheck.BLOCK_BREAK || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }

  static void configure(Adaptation<?> adaptation, String field, Object value) {
    try {
      Object config = adaptation.getConfig();
      Class<?> type = config.getClass();
      while (type != null) {
        try {
          Field found = type.getDeclaredField(field);
          found.setAccessible(true);
          found.set(config, value);
          return;
        } catch (NoSuchFieldException missing) {
          type = type.getSuperclass();
        }
      }
      throw new AssertionError("No config field " + field);
    } catch (IllegalAccessException error) {
      throw new AssertionError(error);
    }
  }
}
