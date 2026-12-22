package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Axes, second ability: Lumber Moon fells the grove around one axe stroke and replants it. */
class LumberMoonTest {
  private static final int Y = SignatureBench.Y;
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id OAK_SAPLING = Id.minecraft("oak_sapling");
  private static final Id AIR = Id.minecraft("air");

  @TempDir
  Path data;

  private HerbalismAxesBench pair;
  private HarvestMoon moon;

  @BeforeEach
  void start() {
    pair = new HerbalismAxesBench(data);
    pair.bench.upgrade("axes", Timberfall.class, 1);
    moon = pair.bench.upgrade("herbalism", HarvestMoon.class, 1);
    pair.bench.world.drops(Id.minecraft("oak_leaves"), List.of(FakeItem.of("oak_sapling")));
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  private void tree(int x, int z) {
    pair.bench.world.set(x, Y - 1, z, "dirt");
    for (int y = 0; y < 4; y++) {
      pair.bench.world.set(x, Y + y, z, "oak_log");
    }
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        pair.bench.world.set(x + dx, Y + 4, z + dz, "oak_leaves");
      }
    }
  }

  private boolean standing(int x, int z) {
    return pair.bench.world.blockAt(x, Y + 2, z).type().equals(OAK_LOG);
  }

  private PlayerInteractEvent stroke(int x, int y, int z) {
    PlayerInteractEvent e = pair.bench.adapt.post(new PlayerInteractEvent(pair.bench.player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, pair.bench.player.inventory().mainHand(), pair.bench.world.blockAt(x, y, z), null, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
    return e;
  }

  @Test
  void oneStrokeFellsTheNearestTreesUpToTheCapAndSendsTheCue() {
    pair.learn(AbilitySlot.SECOND, 1, LumberMoon.class);
    tree(0, 0);
    tree(3, 0);
    tree(0, 3);
    tree(-3, 0);
    tree(0, -4);
    tree(9, 0);

    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      PlayerInteractEvent e = stroke(0, Y, 0);
      pair.bench.advance(60);

      assertThat(cues.sent(LumberMoon.CUE)).isTrue();
      assertThat(e.useItem()).isEqualTo(UseResult.DENY);
    }
    assertThat(standing(0, 0)).isFalse();
    assertThat(standing(3, 0)).isFalse();
    assertThat(standing(0, 3)).isFalse();
    assertThat(standing(-3, 0)).isFalse();
    assertThat(standing(0, -4)).isTrue();
    assertThat(standing(9, 0)).isTrue();
    assertThat(pair.bench.count(OAK_LOG)).isEqualTo(16);
  }

  @Test
  void theThirdLevelReachesFartherAndFellsMore() {
    pair.learn(AbilitySlot.SECOND, 3, LumberMoon.class);
    tree(2, 0);
    tree(11, 0);

    stroke(2, Y, 0);
    pair.bench.advance(60);

    assertThat(standing(11, 0)).isFalse();
  }

  @Test
  void aTwoByTwoTreeCountsOnce() {
    pair.learn(AbilitySlot.SECOND, 1, LumberMoon.class);
    for (int x = 2; x <= 3; x++) {
      for (int z = 2; z <= 3; z++) {
        pair.bench.world.set(x, Y - 1, z, "dirt");
        for (int y = 0; y < 4; y++) {
          pair.bench.world.set(x, Y + y, z, "oak_log");
        }
      }
    }
    tree(-2, 2);
    tree(2, -2);
    tree(5, -1);

    stroke(2, Y, 2);
    pair.bench.advance(60);

    assertThat(standing(3, 3)).isFalse();
    assertThat(standing(-2, 2)).isFalse();
    assertThat(standing(2, -2)).isFalse();
    assertThat(standing(5, -1)).isFalse();
  }

  @Test
  void stumpsAreReplantedFromTheFellsOwnSaplings() {
    pair.learn(AbilitySlot.SECOND, 1, LumberMoon.class);
    tree(3, 0);

    stroke(3, Y, 0);
    pair.bench.advance(60);

    assertThat(pair.bench.world.blockAt(3, Y, 0).type()).isEqualTo(OAK_SAPLING);
    assertThat(pair.bench.count(OAK_SAPLING)).isEqualTo(8);
  }

  @Test
  void noSaplingFromTheFellMeansNoReplantAndYourOwnStayInTheBag() {
    pair.learn(AbilitySlot.SECOND, 1, LumberMoon.class);
    pair.bench.world.drops(Id.minecraft("oak_leaves"), List.of());
    pair.bench.player.inventory().setItem(5, stack("oak_sapling", 4));
    tree(3, 0);

    stroke(3, Y, 0);
    pair.bench.advance(60);

    assertThat(pair.bench.world.blockAt(3, Y, 0).type()).isEqualTo(AIR);
    assertThat(pair.bench.count(OAK_SAPLING)).isEqualTo(4);
  }

  @Test
  void aTreePartlyInsideAClaimIsSkippedWhole() {
    pair.learn(AbilitySlot.SECOND, 1, LumberMoon.class);
    tree(4, 0);
    tree(-2, 0);
    Protector claim = new Deny(5D);
    AdaptApi.protection().register(claim);
    try {
      stroke(-2, Y, 0);
      pair.bench.advance(60);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(standing(-2, 0)).isFalse();
    assertThat(standing(4, 0)).isTrue();
    assertThat(pair.bench.world.blockAt(4, Y + 4, 0).type()).isEqualTo(Id.minecraft("oak_leaves"));
  }

  @Test
  void stalksKeepTheirBottomGourdsKeepTheirStemsAndCocoaIsReplanted() {
    pair.learn(AbilitySlot.SECOND, 1, LumberMoon.class);
    pair.bench.world.drops(Id.minecraft("cocoa"), List.of(stack("cocoa_beans", 3)));
    for (int y = 0; y < 3; y++) {
      pair.bench.world.set(2, Y + y, 0, "sugar_cane");
    }
    pair.bench.world.set(0, Y, 3, "melon_stem");
    pair.bench.world.set(1, Y, 3, "melon");
    pair.bench.world.set(new BlockPos(-2, Y, 0), FakeBlockState.of("cocoa").with("age", "2"));

    stroke(1, Y, 3);
    pair.bench.advance(5);

    assertThat(pair.bench.world.blockAt(2, Y, 0).type()).isEqualTo(Id.minecraft("sugar_cane"));
    assertThat(pair.bench.world.blockAt(2, Y + 1, 0).type()).isEqualTo(AIR);
    assertThat(pair.bench.world.blockAt(2, Y + 2, 0).type()).isEqualTo(AIR);
    assertThat(pair.bench.world.blockAt(1, Y, 3).type()).isEqualTo(AIR);
    assertThat(pair.bench.world.blockAt(0, Y, 3).type()).isEqualTo(Id.minecraft("melon_stem"));
    assertThat(pair.bench.world.blockAt(-2, Y, 0).state().property("age")).isEqualTo("0");
    assertThat(pair.bench.count(Id.minecraft("sugar_cane"))).isEqualTo(2);
    assertThat(pair.bench.count(Id.minecraft("melon"))).isEqualTo(1);
    assertThat(pair.bench.count(Id.minecraft("cocoa_beans"))).isEqualTo(2);
  }

  @Test
  void theStrokeSharesHarvestMoonsCooldown() {
    pair.learn(AbilitySlot.SECOND, 1, LumberMoon.class);
    tree(3, 0);

    stroke(3, Y, 0);
    pair.bench.advance(60);
    assertThat(moon.gestureReady(pair.bench.player)).isFalse();
    tree(-3, 0);
    stroke(-3, Y, 0);
    pair.bench.advance(60);

    assertThat(standing(-3, 0)).isTrue();
  }

  @Test
  void aBigFieldIsReapedABudgetATick() {
    LumberMoon lumber = pair.learn(AbilitySlot.SECOND, 1, LumberMoon.class);
    lumber.getConfig().stalksPerTick = 2;
    for (int x = 1; x <= 3; x++) {
      for (int y = 0; y < 3; y++) {
        pair.bench.world.set(x, Y + y, 2, "sugar_cane");
      }
    }

    stroke(1, Y + 1, 2);
    assertThat(pair.bench.count(Id.minecraft("sugar_cane"))).isEqualTo(2);

    pair.bench.advance(3);
    assertThat(pair.bench.count(Id.minecraft("sugar_cane"))).isEqualTo(6);
  }

  @Test
  void theAxePaysOnePointPerLog() {
    pair.learn(AbilitySlot.SECOND, 1, LumberMoon.class);
    tree(3, 0);

    stroke(3, Y, 0);
    pair.bench.advance(60);

    assertThat(pair.bench.player.inventory().mainHand().damage()).isEqualTo(4);
  }

  @Test
  void withoutAnAxeNothingFalls() {
    pair.learn(AbilitySlot.SECOND, 3, LumberMoon.class);
    pair.bench.player.holding(FakeItem.of("stick"));
    tree(3, 0);

    PlayerInteractEvent e = stroke(3, Y, 0);
    pair.bench.advance(60);

    assertThat(standing(3, 0)).isTrue();
    assertThat(e.useItem()).isEqualTo(UseResult.DEFAULT);
  }

  private static FakeItem stack(String type, int amount) {
    FakeItem item = FakeItem.of(type);
    item.setAmount(amount);
    return item;
  }

  /** Refuses block breaks at or beyond {@code fromX}. */
  private record Deny(double fromX) implements Protector {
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
      return check != ProtectionCheck.BLOCK_BREAK || location == null || location.x() < fromX;
    }
  }
}
