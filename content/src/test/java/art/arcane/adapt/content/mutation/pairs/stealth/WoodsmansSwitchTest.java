package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.stealth.StealthUnseen;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Axes, second ability: Woodsman's Switch turns the first axe swing after a Decoy Swap on the decoy's attackers. */
class WoodsmansSwitchTest {
  private static final long AWAIT = 2_000L;
  /** A 4 point hit on a creature that cannot see you lands doubled by Stealth's own backstab bonus. */
  private static final double UNSEEN_HIT = 8D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAxes.class));
    clock = new Clock();
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private WoodsmansSwitch learn(int level) {
    bench.ability("stealth", "axes", AbilitySlot.SECOND, level);
    return bench.handler("stealth", "axes", AbilitySlot.SECOND, WoodsmansSwitch.class);
  }

  private void axe() {
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_axe")));
  }

  private StealthPairMob onDecoy(FakeLiving decoy, double x, double health) {
    StealthPairMob mob = StealthPairMob.at(bench.world, x, SignatureBench.Y, 0.5D);
    mob.setAttributeBase(Attributes.MAX_HEALTH, health);
    mob.setAttributeBase(Attributes.ARMOR, 6D);
    mob.setHealth(health);
    mob.setTarget(decoy);
    return mob;
  }

  /** Swaps with the standing decoy and waits until the first creature is marked unseen, which is the switch landing. */
  private boolean swap(StealthPairMob watch) {
    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
    bench.adapt.awaitTicks(() -> StealthUnseen.marked(watch, bench.player), AWAIT);
    return StealthUnseen.marked(watch, bench.player);
  }

  @Test
  void theFirstSwingAfterTheSwapHitsEveryCreatureThatWasOnTheDecoy() {
    assertThat(learn(1)).isNotNull();
    bench.upgrade("axes", SunderingCleave.class, 1);
    axe();
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob primary = onDecoy(decoy, 1.5D, 20D);
    StealthPairMob second = onDecoy(decoy, 2.5D, 20D);
    StealthPairMob third = onDecoy(decoy, -1.5D, 20D);

    assertThat(swap(primary)).isTrue();
    bench.kit.hit(bench.player, primary, 4D, false);

    bench.adapt.awaitTicks(() -> second.damageTaken() > 0D && third.damageTaken() > 0D, AWAIT);
    assertThat(second.damageTaken()).isEqualTo(UNSEEN_HIT);
    assertThat(third.damageTaken()).isEqualTo(UNSEEN_HIT);
    assertThat(AxesKit.sunderStacks(bench.player, second)).as("full Sunder stacks").isEqualTo(AxesKit.sunderCap(bench.player));
  }

  @Test
  void aCreatureThatWasNotOnTheDecoyIsLeftAlone() {
    learn(1);
    axe();
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob primary = onDecoy(decoy, 1.5D, 20D);
    StealthPairMob bystander = StealthPairMob.at(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    StealthPairMob far = onDecoy(decoy, 9.5D, 20D);

    assertThat(swap(primary)).isTrue();
    bench.kit.hit(bench.player, primary, 4D, false);
    bench.advance(5);

    assertThat(bystander.damageTaken()).isZero();
    assertThat(far.damageTaken()).as("past the reach of the turn").isZero();
  }

  @Test
  void aHigherLevelTurnsHarder() {
    double first = turnDamage(1);
    bench.close();
    start();
    double third = turnDamage(3);

    assertThat(first).isEqualTo(UNSEEN_HIT);
    assertThat(third).isEqualTo(UNSEEN_HIT * 1.5D);
  }

  private double turnDamage(int level) {
    learn(level);
    axe();
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob primary = onDecoy(decoy, 1.5D, 20D);
    StealthPairMob other = onDecoy(decoy, 2.5D, 20D);
    assertThat(swap(primary)).isTrue();
    bench.kit.hit(bench.player, primary, 4D, false);
    bench.adapt.awaitTicks(() -> other.damageTaken() > 0D, AWAIT);
    return other.damageTaken();
  }

  @Test
  void theWindowClosesAfterOneAndAHalfSeconds() {
    learn(1);
    axe();
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob primary = onDecoy(decoy, 1.5D, 20D);
    StealthPairMob other = onDecoy(decoy, 2.5D, 20D);
    assertThat(swap(primary)).isTrue();

    clock.advance(1_600L);
    bench.kit.hit(bench.player, primary, 4D, false);
    bench.advance(5);

    assertThat(other.damageTaken()).isZero();
  }

  @Test
  void onlyTheFirstSwingTurns() {
    learn(1);
    axe();
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob primary = onDecoy(decoy, 1.5D, 20D);
    StealthPairMob other = onDecoy(decoy, 2.5D, 20D);
    assertThat(swap(primary)).isTrue();
    bench.kit.hit(bench.player, primary, 4D, false);
    bench.adapt.awaitTicks(() -> other.damageTaken() > 0D, AWAIT);
    double once = other.damageTaken();

    bench.kit.hit(bench.player, primary, 4D, false);
    bench.advance(5);

    assertThat(other.damageTaken()).isEqualTo(once);
  }

  @Test
  void withoutAnAxeTheSwapOpensNothing() {
    learn(1);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob primary = onDecoy(decoy, 1.5D, 20D);
    StealthPairMob other = onDecoy(decoy, 2.5D, 20D);

    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
    bench.advance(10);
    bench.kit.hit(bench.player, primary, 4D, false);
    bench.advance(5);

    assertThat(other.damageTaken()).isZero();
    assertThat(StealthUnseen.marked(other, bench.player)).isFalse();
  }

  @Test
  void theCreatureYouStruckCanBeExecutedByDeathMark() {
    learn(1);
    bench.upgrade("stealth", DeathMark.class, 1);
    axe();
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob primary = onDecoy(decoy, 1.5D, 20D);
    onDecoy(decoy, 2.5D, 20D);
    assertThat(swap(primary)).isTrue();

    double dealt = bench.kit.hit(bench.player, primary, 1D, false).damage();

    assertThat(dealt).isGreaterThanOrEqualTo(primary.health());
  }

  @Test
  void theTurnSendsItsCueOnce() {
    learn(1);
    axe();
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob primary = onDecoy(decoy, 1.5D, 20D);
    onDecoy(decoy, 2.5D, 20D);
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "woodsmans_switch");
    assertThat(swap(primary)).isTrue();

    bench.kit.hit(bench.player, primary, 4D, false);
    bench.advance(5);

    assertThat(cues).hasSize(1);
  }

  private static final class Clock implements AdaptClock {
    private long millis = System.currentTimeMillis();

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
