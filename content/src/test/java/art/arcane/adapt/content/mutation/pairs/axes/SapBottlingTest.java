package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Brewing, second ability: Sap Bottling fills a held bottle into an absorption potion. */
class SapBottlingTest {
  private static final Id BOTTLE = Id.minecraft("glass_bottle");
  private static final Id POTION = Id.minecraft("potion");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillBrewing.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.inventory().setOffHand(new FakeItem(BOTTLE, 2));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theTopLevelFillsABottleEveryEightLogs() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 3);

    chop(8);

    assertThat(axes.bench.player.inventory().offHand().amount()).isEqualTo(1);
    assertThat(axes.bench.count(POTION)).isEqualTo(1);
  }

  @Test
  void theFirstLevelNeedsSixteenLogs() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 1);

    chop(15);
    assertThat(axes.bench.count(POTION)).isZero();
    chop(1);

    assertThat(axes.bench.count(POTION)).isEqualTo(1);
  }

  @Test
  void eachLogShowsHowFullTheBottleIs() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 1);

    chop(3);

    assertThat(axes.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("3/16"));
  }

  @Test
  void choppingWithoutABottleFillsNothing() {
    axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 3);
    axes.bench.player.inventory().setOffHand(FakeItem.empty());

    chop(8);

    assertThat(axes.bench.count(POTION)).isZero();
  }

  @Test
  void onTheRegisteredPathASapBottleFillsUpAndOnlyOneOfAStackMoves() {
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }
    });
    try {
      axes.bench.ability("axes", "brewing", AbilitySlot.SECOND, 3);
      axes.bench.player.inventory().setOffHand(new FakeItem(BOTTLE, 1));

      chop(2);
      ItemRef sap = axes.bench.player.inventory().offHand();
      assertThat(AxesDeclarations.SAP_BOTTLE.read(sap)).contains(2);

      sap.setAmount(2);
      axes.bench.player.inventory().setOffHand(sap);
      chop(1);

      assertThat(AxesDeclarations.SAP_BOTTLE.read(axes.bench.player.inventory().offHand())).contains(3);
      assertThat(axes.bench.player.inventory().contents()).anyMatch((ItemRef item) -> item != null
          && AxesDeclarations.SAP_BOTTLE.is(item) && AxesDeclarations.SAP_BOTTLE.read(item).orElse(0) == 2);
    } finally {
      AdaptPorts.uninstall(DeclaredContent.class);
    }
  }

  private void chop(int logs) {
    for (int i = 0; i < logs; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
  }
}
