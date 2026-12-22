package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Axes, first ability: Cleaver's Supper feeds you from every monster your axe arc hits. */
class CleaversSupperTest {
  private static final int HUNGRY = 6;

  @TempDir
  Path data;

  private HerbalismAxesBench pair;

  @BeforeEach
  void start() {
    pair = new HerbalismAxesBench(data);
    pair.bench.upgrade("herbalism", IronStomach.class, 1);
    pair.feed(HUNGRY, 0F);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  private double eaten() {
    return pair.bench.player.foodLevel() - HUNGRY + pair.bench.player.saturation();
  }

  private FakeLiving packOf(int mobs) {
    FakeLiving primary = pair.zombie(0.5D, 2.5D);
    for (int index = 1; index < mobs; index++) {
      pair.zombie(0.5D + (index % 2 == 0 ? 1 : -1) * 0.3D * ((index + 1) / 2), 2.5D);
    }
    return primary;
  }

  @Test
  void eachMonsterStruckFeedsHalfAPointAtTheFirstLevelAndSendsTheCue() {
    pair.learn(AbilitySlot.FIRST, 1, CleaversSupper.class);
    FakeLiving primary = packOf(2);

    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      pair.swing(primary);

      assertThat(pair.bench.player.foodLevel()).isEqualTo(HUNGRY + 1);
      assertThat(eaten()).isCloseTo(2D, within(1.0E-6D));
      assertThat(cues.named(CleaversSupper.CUE)).hasSize(2);
      assertThat(cues.named(CleaversSupper.CUE).get(0).args().flag("voice")).isTrue();
    }
  }

  @Test
  void theThirdLevelFeedsAWholePointPerMonster() {
    pair.learn(AbilitySlot.FIRST, 3, CleaversSupper.class);

    pair.swing(packOf(2));

    assertThat(pair.bench.player.foodLevel()).isEqualTo(HUNGRY + 2);
  }

  @Test
  void oneSwingNeverFeedsMoreThanItsCap() {
    pair.learn(AbilitySlot.FIRST, 1, CleaversSupper.class);

    pair.swing(packOf(8));

    assertThat(pair.bench.player.foodLevel()).isEqualTo(HUNGRY + 3);
  }

  @Test
  void aKillByTheSwingAddsTheBonusOnce() {
    pair.learn(AbilitySlot.FIRST, 1, CleaversSupper.class);
    FakeLiving primary = packOf(2);
    pair.swing(primary);
    int fed = pair.bench.player.foodLevel();

    kill(primary);
    kill(primary);
    pair.bench.advance(1);

    assertThat(pair.bench.player.foodLevel()).isEqualTo(fed + 1);
  }

  @Test
  void aKillLongAfterTheSwingAddsNothing() {
    pair.learn(AbilitySlot.FIRST, 1, CleaversSupper.class);
    FakeLiving primary = packOf(1);
    pair.swing(primary);
    pair.bench.advance(10);
    int fed = pair.bench.player.foodLevel();

    kill(primary);
    pair.bench.advance(1);

    assertThat(pair.bench.player.foodLevel()).isEqualTo(fed);
  }

  @Test
  void playersPassiveAndFarmedMobsFeedNothing() {
    pair.learn(AbilitySlot.FIRST, 3, CleaversSupper.class);
    FakeLiving cow = pair.mob("cow", 0.5D, 2.5D);
    FakeLiving farmed = pair.zombie(0.8D, 2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);
    FakePlayer rival = pair.other("Rival", 0.2D, 2.5D);

    pair.swing(cow);
    pair.bench.advance(20);
    pair.swing((FakeLiving) rival);

    assertThat(pair.bench.player.foodLevel()).isEqualTo(HUNGRY);
    assertThat(pair.bench.player.saturation()).isZero();
  }

  @Test
  void swingsCloserThanTheGapFeedOnce() {
    pair.learn(AbilitySlot.FIRST, 3, CleaversSupper.class);
    FakeLiving primary = packOf(1);

    pair.swing(primary);
    pair.swing(primary);
    assertThat(pair.bench.player.foodLevel()).isEqualTo(HUNGRY + 1);

    pair.bench.advance(12);
    pair.swing(primary);
    assertThat(pair.bench.player.foodLevel()).isEqualTo(HUNGRY + 2);
  }

  @Test
  void worldsplitterReturnStrikesFeedToo() {
    CleaversSupper supper = pair.learn(AbilitySlot.FIRST, 3, CleaversSupper.class);
    List<LivingRef> passed = List.of(pair.zombie(4D, 6D), pair.zombie(5D, 6D));

    supper.struck(pair.bench.player, passed);

    assertThat(pair.bench.player.foodLevel()).isEqualTo(HUNGRY + 2);
  }

  @Test
  void theStatLinesNameFoodPerMonsterAndPerSwing() {
    CleaversSupper supper = pair.learn(AbilitySlot.FIRST, 1, CleaversSupper.class);
    StatLines first = new StatLines();
    StatLines third = new StatLines();

    supper.addSignatureStats(1, first);
    supper.addSignatureStats(3, third);

    assertThat(first.lines().get(0)).contains("0.5");
    assertThat(third.lines().get(0)).contains("1");
    assertThat(first.lines().get(1)).contains("3");
    assertThat(third.lines().get(1)).contains("5");
  }

  private void kill(FakeLiving victim) {
    victim.setDead(true);
    pair.bench.adapt.post(new EntityDeathEvent(victim, pair.bench.player, pair.bench.player, pair.bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
  }
}
