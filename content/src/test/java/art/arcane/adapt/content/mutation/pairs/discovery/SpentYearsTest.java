package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosBottle;
import art.arcane.adapt.content.adaptation.chronos.ChronosRestoration;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Chronos, third ability: Spent Years pays missing bottle seconds with experience levels. */
class SpentYearsTest {
  /** A full 15 s Instant Recall: twelve bottle seconds for each second of history. */
  private static final double FULL_RECALL = 180D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void emptyBottlesAndEnoughLevelsPayAFullInstantRecall() {
    learn(1);
    bench.player.setLevel(20);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "spent_years");

    assertThat(ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL)).isTrue();

    assertThat(bench.player.level()).isEqualTo(8);
    assertThat(cues).isNotEmpty();
  }

  @Test
  void aHigherLevelBuysMoreSecondsPerLevel() {
    learn(2);
    bench.player.setLevel(20);
    assertThat(ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL)).isTrue();
    assertThat(bench.player.level()).isEqualTo(11);
  }

  @Test
  void theTopLevelPaysAFullRecallInSixLevels() {
    learn(3);
    bench.player.setLevel(20);
    assertThat(ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL)).isTrue();
    assertThat(bench.player.level()).isEqualTo(14);
  }

  @Test
  void aPartlyFullBottleCoversItsShareAndTheLevelsTheRest() {
    learn(1);
    bench.player.setLevel(20);
    bench.player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(60D));

    assertThat(ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL)).isTrue();

    assertThat(bench.player.level()).isEqualTo(12);
    assertThat(ChronosRestoration.storedSeconds(bench.player.inventory())).isZero();
  }

  @Test
  void aFullEnoughBottleSpendsNoLevels() {
    learn(1);
    bench.player.setLevel(20);
    bench.player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(300D));

    assertThat(ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL)).isTrue();

    assertThat(bench.player.level()).isEqualTo(20);
  }

  @Test
  void stasisFieldsAndTimeBombsDrawLevelsToo() {
    learn(1);
    bench.player.setLevel(20);

    assertThat(ChronosBottle.pay(bench.player, ChronosBottle.CostKind.STASIS, 30D)).isTrue();
    assertThat(bench.player.level()).isEqualTo(18);
    assertThat(ChronosBottle.pay(bench.player, ChronosBottle.CostKind.BOMB, 15D)).isTrue();
    assertThat(bench.player.level()).isEqualTo(17);
  }

  @Test
  void accelerationNeverDrawsLevels() {
    learn(1);
    bench.player.setLevel(20);

    assertThat(ChronosBottle.pay(bench.player, ChronosBottle.CostKind.ACCELERATE, 30D)).isFalse();

    assertThat(bench.player.level()).isEqualTo(20);
  }

  @Test
  void tooFewLevelsFailTheUseAndTakeNothing() {
    learn(1);
    bench.player.setLevel(5);
    bench.player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(10D));

    assertThat(ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL)).isFalse();

    assertThat(bench.player.level()).isEqualTo(5);
    assertThat(ChronosRestoration.storedSeconds(bench.player.inventory())).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void withoutTheAbilityTheLevelsAreNeverTouched() {
    bench.player.setLevel(20);

    assertThat(ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL)).isFalse();

    assertThat(bench.player.level()).isEqualTo(20);
  }

  @Test
  void atTheTopLevelARecallPaidMostlyInLevelsComesBackSoonerOnce() {
    SpentYears years = learn(3);
    bench.player.setLevel(20);

    ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL);

    assertThat(years.recallScale(bench.player)).isEqualTo(0.75D);
    assertThat(years.recallScale(bench.player)).isEqualTo(1D);
  }

  @Test
  void aRecallMostlyPaidByBottlesKeepsItsCooldown() {
    SpentYears years = learn(3);
    bench.player.setLevel(20);
    bench.player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(150D));

    ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL);

    assertThat(years.recallScale(bench.player)).isEqualTo(1D);
  }

  @Test
  void belowTheTopLevelTheCooldownIsUnchanged() {
    SpentYears years = learn(2);
    bench.player.setLevel(20);

    ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL);

    assertThat(years.recallScale(bench.player)).isEqualTo(1D);
  }

  @Test
  void aStasisFieldPaidInLevelsNeverShortensTheRecall() {
    SpentYears years = learn(3);
    bench.player.setLevel(20);

    ChronosBottle.pay(bench.player, ChronosBottle.CostKind.STASIS, 30D);

    assertThat(years.recallScale(bench.player)).isEqualTo(1D);
  }

  @Test
  void levelsPayOffASecondChanceThatIsStillRecharging() {
    learn(3);
    List<SecondChance.Return> rewinds = rewinds(1);
    bench.player.setLevel(20);

    rewind();
    assertThat(rewinds).as("the charge itself").isNotEmpty();
    assertThat(bench.player.level()).isEqualTo(20);
    rewinds.clear();
    rewind();

    assertThat(rewinds).as("the bought one").isNotEmpty();
    assertThat(bench.player.level()).as("200 seconds at 30 a level").isEqualTo(13);
  }

  @Test
  void aRechargingSecondChanceStaysShutWithoutTheAbilityOrTheLevels() {
    List<SecondChance.Return> rewinds = rewinds(1);
    bench.player.setLevel(20);
    bench.player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(300D));
    rewind();
    rewinds.clear();
    rewind();
    assertThat(rewinds).as("no ability").isEmpty();
    assertThat(ChronosRestoration.storedSeconds(bench.player.inventory())).isEqualTo(300D);

    bench.player.inventory().setItem(5, null);
    learn(3);
    bench.player.setLevel(6);
    rewind();

    assertThat(rewinds).as("too few levels").isEmpty();
    assertThat(bench.player.level()).isEqualTo(6);
  }

  @Test
  void levelsNeverComeBack() {
    learn(1);
    bench.player.setLevel(20);
    ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, FULL_RECALL);
    int after = bench.player.level();

    ChronosBottle.pay(bench.player, ChronosBottle.CostKind.RECALL, 0D);

    assertThat(bench.player.level()).isLessThanOrEqualTo(after);
  }

  private List<SecondChance.Return> rewinds(int level) {
    List<SecondChance.Return> paths = new CopyOnWriteArrayList<>();
    bench.upgrade("chronos", SecondChance.class, level).observe((PlayerRef who, SecondChance.Return path, boolean landed) -> paths.add(path));
    return paths;
  }

  /** Walks away from a remembered place, then sneaks and swaps hands. */
  private void rewind() {
    Loc mark = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, mark, mark));
    bench.player.teleport(mark.add(6D, 0D, 0D), TeleportCause.PLUGIN);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().offHand(),
        bench.player.inventory().mainHand()));
    bench.advance(20);
    bench.player.setSneaking(false);
  }

  private SpentYears learn(int level) {
    bench.ability("discovery", "chronos", AbilitySlot.THIRD, level);
    return bench.handler("discovery", "chronos", AbilitySlot.THIRD, SpentYears.class);
  }
}
