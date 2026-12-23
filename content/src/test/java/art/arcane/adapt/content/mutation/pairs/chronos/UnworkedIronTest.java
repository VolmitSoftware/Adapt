package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Enchanting, second ability: Unworked Iron caps anvil jobs and charges stored time for the rest. */
class UnworkedIronTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("chronos", "enchanting", AbilitySlot.SECOND, level);
    WatchBench.learnTimeLord(bench);
  }

  /** The level cost the anvil shows for a job of {@code cost} before the window opens, other anvil abilities included. */
  private int plain(int cost) {
    return prepare(cost).repairCost();
  }

  private void open(double seconds) {
    AuraBench.bottle(bench, seconds);
    AuraBench.use(bench, anvil());
  }

  @Test
  void theBlockUseThatFollowsABottleClickOnACalfBottlesNoAnvil() {
    bench.ability("chronos", "enchanting", AbilitySlot.SECOND, 1);
    WatchBench.learnTimeLord(bench);
    AuraBench.bottle(bench, 100D);

    AuraBench.clickCalf(bench);
    bench.advance(1);
    // The bottle refills by the real clock, so a slow run gains time between the two clicks.
    double beforeUse = AuraBench.stored(bench);
    AuraBench.use(bench, anvil());

    assertThat(AuraBench.stored(bench)).isEqualTo(beforeUse);
  }

  @Test
  void jobsCapAtFiveLevels() {
    learn(1);
    open(500D);

    assertThat(prepare(30).repairCost()).isEqualTo(5);
  }

  @Test
  void openingCostsThirtyStoredSeconds() {
    learn(1);
    open(100D);

    assertThat(AuraBench.stored(bench)).isEqualTo(70D);
  }

  @Test
  void savedLevelsCostStoredTime() {
    learn(1);
    int plain = plain(30);
    open(500D);
    prepare(30);

    take();

    assertThat(AuraBench.stored(bench)).isEqualTo(500D - 30D - (plain - 5) * 8D);
  }

  @Test
  void aHigherLevelPaysLessPerSavedLevel() {
    learn(3);
    int plain = plain(30);
    open(500D);
    prepare(30);

    take();

    assertThat(AuraBench.stored(bench)).isEqualTo(500D - 30D - (plain - 5) * 4D);
  }

  @Test
  void anEmptyBottleShowsTheNormalCost() {
    learn(1);
    int plain = plain(30);
    open(40D);

    assertThat(prepare(30).repairCost()).isEqualTo(plain);
    take();
    assertThat(AuraBench.stored(bench)).isEqualTo(10D);
  }

  @Test
  void aSmallJobCostsNothingExtra() {
    learn(1);
    open(100D);
    prepare(4);

    take();

    assertThat(AuraBench.stored(bench)).isEqualTo(70D);
  }

  @Test
  void theWindowExpires() throws InterruptedException {
    learn(1);
    int plain = plain(30);
    bench.handler("chronos", "enchanting", AbilitySlot.SECOND, UnworkedIron.class).getConfig().windowMillis = 1L;
    AuraBench.bottle(bench, 500D);
    AuraBench.use(bench, anvil());
    Thread.sleep(20L);

    assertThat(prepare(30).repairCost()).isEqualTo(plain);
  }

  @Test
  void withoutTheBottleTheCostStays() {
    bench.ability("chronos", "enchanting", AbilitySlot.SECOND, 3);

    assertThat(prepare(30).repairCost()).isGreaterThan(5);
  }

  private void take() {
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.ANVIL, InventoryKind.ANVIL, 2, 2, SlotKind.RESULT,
        ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1,
        FakeItem.tool("iron_sword", 250), FakeItem.empty()));
  }

  private BlockRef anvil() {
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("anvil"));
    return bench.world.blockAt(1, SignatureBench.Y, 0);
  }

  private PrepareAnvilEvent prepare(int cost) {
    return bench.adapt.post(new PrepareAnvilEvent(bench.player, InventoryKind.ANVIL, List.of(FakeItem.tool("iron_sword", 250)),
        FakeItem.tool("iron_sword", 250), "", cost));
  }
}
