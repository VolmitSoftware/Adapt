package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Axes, second ability: Grove Tonic fells the trees around a felled one and tops your brewed Haste back up. */
class GroveTonicTest {
  private static final int Y = SignatureBench.Y;
  private static final Id LOG = Id.minecraft("oak_log");
  private static final int HASTE_TICKS = 600;
  private static final int TREE = 5;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAxes.class));
    BrewTestKit.registries(bench.platform);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.player.setSneaking(true);
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("stone"));
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    bench.ability("brewing", "axes", AbilitySlot.SECOND, level);
    bench.upgrade("axes", Timberfall.class, 1);
  }

  private void tree(int x, int z) {
    for (int y = Y; y < Y + TREE; y++) {
      bench.world.set(new BlockPos(x, y, z), new FakeBlockState(LOG, Map.of("axis", "y")));
    }
  }

  private BlockRef log(int x, int y, int z) {
    return bench.world.blockAt(x, y, z);
  }

  private void brewHaste() {
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(BrewTestKit.HASTE, HASTE_TICKS, 0));
    BrewTestKit.drink(bench, potion);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.HASTE, HASTE_TICKS, 0));
    bench.advance(1);
  }

  /** Chops the tree standing at the origin and lets the grove come down. */
  private void fell() {
    bench.breakBlock(log(0, Y, 0));
    bench.world.set(new BlockPos(0, Y, 0), FakeBlockState.of("air"));
    bench.advance(120);
  }

  private boolean standing(int x, int z) {
    return LOG.equals(log(x, Y + 2, z).type());
  }

  @Test
  void extraTreesFellWithinTheRadiusUpToTheLevelCap() {
    learn(1);
    brewHaste();
    tree(0, 0);
    tree(3, 0);
    tree(-3, 1);
    tree(0, 3);
    tree(2, -3);
    tree(3, 3);

    fell();

    int fallen = 0;
    for (int[] at : new int[][]{{3, 0}, {-3, 1}, {0, 3}, {2, -3}, {3, 3}}) {
      fallen += standing(at[0], at[1]) ? 0 : 1;
    }
    assertThat(fallen).isEqualTo(3);
  }

  @Test
  void aHigherLevelReachesFartherAndFellsMore() {
    learn(3);
    brewHaste();
    tree(0, 0);
    tree(7, 0);
    tree(-8, 0);
    for (int i = 0; i < 8; i++) {
      tree(2 + (i % 4) * 2, -3 - i / 4 * 3);
    }

    fell();

    assertThat(standing(7, 0)).isFalse();
    assertThat(standing(-8, 0)).isFalse();
  }

  @Test
  void aTreeBeyondTheRadiusStaysStanding() {
    learn(1);
    brewHaste();
    tree(0, 0);
    tree(6, 0);

    fell();

    assertThat(standing(6, 0)).isTrue();
  }

  @Test
  void placedLogsAreNeverFelled() {
    learn(3);
    brewHaste();
    tree(0, 0);
    tree(3, 0);
    for (int y = Y; y < Y + TREE; y++) {
      XpProvenance.recordPlacement(log(3, y, 0), bench.player);
    }

    fell();

    assertThat(standing(3, 0)).isTrue();
  }

  @Test
  void everyFelledTreeRefillsTheBrewedHasteToItsFullLength() {
    learn(1);
    brewHaste();
    tree(0, 0);
    tree(3, 0);
    bench.advance(400);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.HASTE, 200, 0));

    fell();

    assertThat(bench.player.effect(BrewTestKit.HASTE).durationTicks()).isEqualTo(HASTE_TICKS);
    bench.advance(300);
    assertThat(Brews.ownBrew(bench.player, BrewTestKit.HASTE)).isNotNull();
  }

  @Test
  void aHasteNotFromYourOwnBrewTriggersNothingAndIsNotRefilled() {
    learn(3);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.HASTE, 200, 1));
    tree(0, 0);
    tree(3, 0);

    fell();

    assertThat(standing(3, 0)).isTrue();
    assertThat(bench.player.effect(BrewTestKit.HASTE).durationTicks()).isLessThanOrEqualTo(200);
  }

  @Test
  void aHasteBrewedByAnotherPlayerTriggersNothing() {
    learn(3);
    ItemRef other = BrewTestKit.brewed(bench.platform.player("Other", 5D, Y, 5D), Potions.Type.REGULAR,
        EffectInstance.of(BrewTestKit.HASTE, HASTE_TICKS, 0));
    BrewTestKit.drink(bench, other);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.HASTE, HASTE_TICKS, 0));
    tree(0, 0);
    tree(3, 0);

    fell();

    assertThat(standing(3, 0)).isTrue();
  }

  @Test
  void eachLogWearsTheAxeByOne() {
    learn(1);
    brewHaste();
    tree(0, 0);
    tree(3, 0);

    fell();

    assertThat(bench.player.inventory().mainHand().damage()).isGreaterThanOrEqualTo(TREE);
  }

  @Test
  void theFelledLogsGoToTheInventoryAndNoSaplingsAreMade() {
    learn(1);
    brewHaste();
    tree(0, 0);
    tree(3, 0);

    fell();

    assertThat(bench.count(LOG)).isGreaterThanOrEqualTo(TREE - 1);
    assertThat(bench.count(Id.minecraft("oak_sapling"))).isZero();
  }

  @Test
  void theGroveShuddersBeforeEachTreeComesDown() {
    learn(1);
    brewHaste();
    tree(0, 0);
    tree(3, 0);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.GROVE_TONIC);

    fell();

    assertThat(cues).isNotEmpty();
    assertThat(cues.getFirst().args().integer("phase", -1)).isZero();
  }

  @Test
  void felledExtrasDoNotTriggerFurtherGroves() {
    learn(1);
    brewHaste();
    tree(0, 0);
    tree(3, 0);
    tree(-3, 0);
    tree(6, 0);

    fell();

    assertThat(standing(6, 0)).isTrue();
  }
}
