package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Architect, second ability: Blood Masonry stamps a Mason's Template copy for a while, for blood. */
class BloodMasonryTest {
  private static final int Y = SignatureBench.Y;
  private static final Id BRICKS = Id.minecraft("stone_bricks");
  private static final Id AIR = Id.minecraft("air");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyhook skyhook;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillArchitect.class));
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("stone"));
      }
    }
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setHealth(20D);
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 45F), TeleportCause.PLUGIN);
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakSwapWithACopyStampsItWhereYouAim() {
    BloodMasonry masonry = learn(1);
    holdCopy(3, 2, 3);

    PlayerSwapHandItemsEvent swap = swap();
    bench.advance(10);

    assertThat(swap.isCancelled()).isTrue();
    assertThat(stamped()).isEqualTo(18);
    assertThat(masonry).isNotNull();
  }

  @Test
  void aTemplateWithNoCopyDoesNothing() {
    learn(1);
    bench.player.holding(MasonsTemplate.find().create(new MasonsTemplate.Data()));

    PlayerSwapHandItemsEvent swap = swap();
    bench.advance(10);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(stamped()).isZero();
  }

  @Test
  void anotherItemDoesNothing() {
    learn(1);
    bench.player.holding(FakeItem.of("stone_bricks"));

    PlayerSwapHandItemsEvent swap = swap();
    bench.advance(10);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(stamped()).isZero();
  }

  @Test
  void theFirstLevelStampsAtMostSixtyFourCells() {
    learn(1);
    holdCopy(5, 4, 5);

    swap();
    bench.advance(20);

    assertThat(stamped()).isBetween(60, 64);
  }

  @Test
  void theLastLevelStampsTheWholeOfALargerCopy() {
    learn(3);
    holdCopy(5, 4, 5);

    swap();
    bench.advance(20);

    assertThat(stamped()).isGreaterThan(90);
  }

  @Test
  void bloodCostsATwoHeartsMinimumAndOneHeartPerTwentyFourCells() {
    learn(1);
    holdCopy(3, 2, 3);

    swap();

    assertThat(bench.player.health()).isCloseTo(16D, within(1.0E-9D));
  }

  @Test
  void aBigStampCostsMoreBlood() {
    learn(1);
    holdCopy(5, 4, 5);

    swap();

    assertThat(bench.player.health()).isCloseTo(14D, within(1.0E-9D));
  }

  @Test
  void bloodNeverTakesYouBelowTwoHeartsSoAPoorCasterStampsNothing() {
    learn(1);
    holdCopy(3, 2, 3);
    bench.player.setHealth(5D);

    swap();
    bench.advance(10);

    assertThat(bench.player.health()).isCloseTo(5D, within(1.0E-9D));
    assertThat(stamped()).isZero();
  }

  @Test
  void theStampIsUnbreakable() {
    learn(1);
    holdCopy(3, 2, 3);
    swap();
    bench.advance(10);
    BlockRef cell = firstStamped();

    BlockBreakEvent broken = bench.breakBlock(cell);

    assertThat(broken.isCancelled()).isTrue();
    assertThat(cell.type()).isEqualTo(BRICKS);
  }

  @Test
  void theStampSinksTopLayerFirstAndLeavesTheGroundAsItWas() {
    learn(1);
    holdCopy(3, 2, 3);
    swap();
    bench.advance(10);

    bench.advance(600 + 20);

    assertThat(stamped()).isZero();
    assertThat(bench.world.blockAt(0, Y - 1, 2).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void theCooldownCountsTheStandingTimeFirst() {
    BloodMasonry masonry = learn(1);

    assertThat(masonry.cooldownMillis(1)).isEqualTo(60_000L + (600L * 50L));
  }

  @Test
  void restartPutsTheGroundBack() {
    learn(1);
    holdCopy(3, 2, 3);
    swap();
    bench.advance(10);
    assertThat(stamped()).isEqualTo(18);

    bench.restart();

    assertThat(stamped()).isZero();
    assertThat(TemporaryBlocks.class).isNotNull();
  }

  @Test
  void aPlayerStandingInTheWayKeepsThoseCellsOpen() {
    learn(1);
    holdCopy(3, 2, 3);
    bench.world.add(new FakePlayer("Other", new Loc(bench.world, 1.5D, Y, 3.5D, 0F, 0F)));

    swap();
    bench.advance(10);

    assertThat(stamped()).isLessThan(18);
    assertThat(typeAt(1, Y, 3)).isEqualTo(AIR);
  }

  @Test
  void theTemplateAndItsCopyAreUntouched() {
    learn(1);
    holdCopy(3, 2, 3);

    swap();
    bench.advance(10);

    MasonsTemplate.Data kept = MasonsTemplate.find().read(bench.player.inventory().mainHand()).orElseThrow();
    assertThat(kept.pattern.count()).isEqualTo(18);
  }

  private BloodMasonry learn(int level) {
    bench.ability("tragoul", "architect", AbilitySlot.SECOND, level);
    skyhook = bench.upgrade("architect", Skyhook.class, 1);
    bench.upgrade("tragoul", CrimsonTide.class, 1);
    return bench.handler("tragoul", "architect", AbilitySlot.SECOND, BloodMasonry.class);
  }

  /** Builds a solid copy of the given size far from the aim and loads it into a template in the main hand. */
  private void holdCopy(int width, int height, int depth) {
    for (int x = 0; x < width; x++) {
      for (int y = 0; y < height; y++) {
        for (int z = 0; z < depth; z++) {
          bench.world.set(new BlockPos(7 + x, Y + y, 7 + z), FakeBlockState.of("stone_bricks"));
        }
      }
    }
    ArchitectPattern pattern = ArchitectPattern.copy(bench.world, 7, Y, 7, 7 + width - 1, Y + height - 1, 7 + depth - 1);
    ItemRef template = MasonsTemplate.find().create(new MasonsTemplate.Data());
    bench.player.holding(template);
    skyhook.loadCopy(bench.player, template, pattern);
  }

  private int stamped() {
    int count = 0;
    for (int x = -8; x <= 6; x++) {
      for (int z = -8; z <= 12; z++) {
        for (int y = Y; y < Y + 6; y++) {
          if (typeAt(x, y, z).equals(BRICKS)) {
            count++;
          }
        }
      }
    }
    return count;
  }

  private BlockRef firstStamped() {
    for (int x = -8; x <= 6; x++) {
      for (int z = -8; z <= 12; z++) {
        for (int y = Y; y < Y + 6; y++) {
          if (typeAt(x, y, z).equals(BRICKS)) {
            return bench.world.blockAt(x, y, z);
          }
        }
      }
    }
    throw new AssertionError("nothing stamped");
  }

  private PlayerSwapHandItemsEvent swap() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        FakeItem.of("air")));
  }

  private Id typeAt(int x, int y, int z) {
    return bench.world.blockAt(x, y, z).type();
  }
}
