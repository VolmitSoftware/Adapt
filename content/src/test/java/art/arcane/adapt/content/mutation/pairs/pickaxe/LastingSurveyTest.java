package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Chronos, third ability: Lasting Survey keeps Quarry Sense ores lit longer. */
class LastingSurveyTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeDisplays displays;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillChronos.class));
    bench.kit.mutate("pickaxe", "chronos");
    PickaxeKit.learn(bench, "pickaxe", PickaxeQuarrySense.class, 1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.player.setSneaking(true);
    displays = PickaxeDisplays.install();
    bench.world.set(3, 60, 0, "diamond_ore");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aScanShowsItsOresTwiceAsLongAtTheFirstLevel() {
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.THIRD, 1);
    String channel = bench.handler("pickaxe", "chronos", AbilitySlot.THIRD, LastingSurvey.class).getId().toString();

    scan();
    bench.adapt.awaitTicks(() -> !displays.keys(channel).isEmpty(), 5_000L);

    assertThat(displays.keys(channel)).contains("ore-3:60:0");
    assertThat(displays.shown).anyMatch((PickaxeDisplays.Shown shown) -> shown.channel().equals(channel)
        && shown.durationTicks() == 240);
  }

  @Test
  void walkingBackToAScannedSpotShowsItsOresAgain() {
    String channel = scanWithShortGlow();

    returnToScannedSpot();

    assertThat(displays.keys(channel)).contains("ore-3:60:0");
  }

  @Test
  void afterUnlearningWalkingBackShowsNothingWhileOthersKeepTheAbilityRegistered() {
    String channel = scanWithShortGlow();
    LastingSurvey survey = bench.handler("pickaxe", "chronos", AbilitySlot.THIRD, LastingSurvey.class);
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.THIRD, 0);
    waitOutTheQuiet();

    Loc spot = bench.player.location();
    survey.on(new PlayerMoveEvent(bench.player, spot.add(0D, 0D, 8D), spot));
    bench.advance(2);

    assertThat(displays.keys(channel)).isEmpty();
  }

  private String scanWithShortGlow() {
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.THIRD, 1);
    LastingSurvey survey = bench.handler("pickaxe", "chronos", AbilitySlot.THIRD, LastingSurvey.class);
    survey.getConfig().baseGlowTicks = 20;
    survey.getConfig().glowFactorByLevel = new int[] {1, 1, 1};
    String channel = survey.getId().toString();
    scan();
    bench.adapt.awaitTicks(() -> !displays.keys(channel).isEmpty(), 5_000L);
    displays.shown.clear();
    return channel;
  }

  private void returnToScannedSpot() {
    Loc spot = bench.player.location();
    waitOutTheQuiet();
    bench.adapt.post(new PlayerMoveEvent(bench.player, spot.add(0D, 0D, 8D), spot));
    bench.advance(2);
  }

  private void waitOutTheQuiet() {
    long quietEnds = System.currentTimeMillis() + 1_100L;
    while (System.currentTimeMillis() < quietEnds) {
      bench.advance(1);
    }
  }

  @Test
  void aRememberedOreThatWasMinedIsNotShownAgain() {
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.THIRD, 3);
    LastingSurvey survey = bench.handler("pickaxe", "chronos", AbilitySlot.THIRD, LastingSurvey.class);
    bench.world.set(3, 60, 0, "air");

    PickaxeSignals.show(survey, bench.player, bench.world, List.of(ore(3, 60, 0)), 40, PickaxeQuarrySense::oreColor);

    assertThat(displays.keys(survey.getId().toString())).isEmpty();
  }

  private static BlockScan.Match ore(int x, int y, int z) {
    return new BlockScan.Match() {
      @Override
      public int x() {
        return x;
      }

      @Override
      public int y() {
        return y;
      }

      @Override
      public int z() {
        return z;
      }

      @Override
      public Id block() {
        return Id.minecraft("diamond_ore");
      }

      @Override
      public double distanceSquared() {
        return 9D;
      }

      @Override
      public boolean supplied() {
        return false;
      }
    };
  }

  @Test
  void miningAnOutlinedOreTakesItsOutlineDown() {
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.THIRD, 1);
    String channel = bench.handler("pickaxe", "chronos", AbilitySlot.THIRD, LastingSurvey.class).getId().toString();
    scan();
    bench.adapt.awaitTicks(() -> !displays.keys(channel).isEmpty(), 5_000L);

    bench.breakBlock(bench.world.blockAt(3, 60, 0));

    assertThat(displays.cleared).anyMatch((PickaxeDisplays.Shown cleared) -> cleared.channel().equals(channel)
        && cleared.key().equals("ore-3:60:0"));
  }

  @Test
  void withoutTheAbilityNothingExtraIsShown() {

    scan();
    bench.advance(40);

    assertThat(displays.shown).noneMatch((PickaxeDisplays.Shown shown) -> shown.channel().contains("signature"));
  }

  private void scan() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
