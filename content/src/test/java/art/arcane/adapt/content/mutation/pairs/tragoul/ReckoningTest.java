package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Chronos, first ability: Reckoning bills every attacker for the time Second Chance undoes. */
class ReckoningTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;
  private CrimsonTide tide;
  private final List<FakeLiving> tracked = new ArrayList<>();
  private final Map<FakeLiving, Double> before = new HashMap<>();

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  private void learn(int level) {
    hits.learn(AbilitySlot.FIRST, level);
    hits.bench.upgrade("chronos", SecondChance.class, 1);
    tide = hits.tide(level);
  }

  /** Records the spot the rewind returns to, then steps the player away from it. */
  private void mark() {
    FakePlayer player = hits.bench.player;
    Loc here = player.location();
    hits.bench.adapt.post(new PlayerMoveEvent(player, here, here));
    pause();
    player.teleport(new Loc(hits.bench.world, 12.5D, 61D, 0.5D), TeleportCause.PLUGIN);
  }

  private static void pause() {
    try {
      Thread.sleep(5L);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  private FakeLiving mob(double z) {
    FakeLiving mob = hits.zombie(z);
    tracked.add(mob);
    return mob;
  }

  /** What the mob took from the rewind alone, leaving out the thorns of the hits it dealt. */
  private double billed(FakeLiving mob) {
    return mob.damageTaken() - before.getOrDefault(mob, 0D);
  }

  private void rewind() {
    for (FakeLiving mob : tracked) {
      before.put(mob, mob.damageTaken());
    }
    hits.bench.player.setSneaking(true);
    hits.bench.adapt.post(new PlayerSwapHandItemsEvent(hits.bench.player, hits.bench.player.inventory().offHand(),
        hits.bench.player.inventory().mainHand()));
    hits.bench.advance(3);
  }

  @Test
  void aRewindMakesTheAttackerTakeBackSixtyPercentAtLevelOne() {
    learn(1);
    mark();
    FakeLiving zombie = mob(2.5D);
    hits.struck(zombie, 5D);
    hits.struck(zombie, 5D);

    rewind();

    assertThat(billed(zombie)).isCloseTo(6D, within(1.0E-6D));
    assertThat(hits.cued()).isTrue();
  }

  @Test
  void aHigherLevelReturnsAllOfIt() {
    learn(3);
    mark();
    FakeLiving zombie = mob(2.5D);
    hits.struck(zombie, 5D);

    rewind();

    assertThat(billed(zombie)).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void everyAttackerInTheWindowPaysItsOwnShare() {
    learn(2);
    mark();
    FakeLiving near = mob(2.5D);
    FakeLiving far = mob(6.5D);
    hits.struck(near, 10D);
    hits.struck(far, 5D);

    rewind();

    assertThat(billed(near)).isCloseTo(8D, within(1.0E-6D));
    assertThat(billed(far)).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void aPlayerTakesHalfAtMostEight() {
    learn(3);
    mark();
    FakePlayer rival = hits.bench.world.add(new FakePlayer("Rival", new Loc(hits.bench.world, 0.5D, 61D, 3.5D)));
    tracked.add(rival);
    hits.struck(rival, 10D);
    hits.struck(rival, 30D);

    rewind();

    assertThat(billed(rival)).isLessThanOrEqualTo(8D + 1.0E-6D);
    assertThat(billed(rival)).isGreaterThan(0D);
  }

  @Test
  void onlyTheMostCreaturesAreBilled() {
    learn(1);
    mark();
    FakeLiving[] crowd = new FakeLiving[14];
    for (int i = 0; i < crowd.length; i++) {
      crowd[i] = mob(1.5D + (i * 0.5D));
      hits.struck(crowd[i], 2D + i);
    }

    rewind();

    int count = 0;
    for (FakeLiving mob : crowd) {
      count += billed(mob) > 0D ? 1 : 0;
    }
    assertThat(count).isEqualTo(12);
  }

  @Test
  void damageFromNoAttackerBillsNobody() {
    learn(1);
    mark();
    FakeLiving bystander = mob(2.5D);
    hits.bench.adapt.post(new EntityDamageEvent(hits.bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 6D,
        FinalDamage.IDENTITY));

    rewind();

    assertThat(billed(bystander)).isZero();
  }

  @Test
  void anAttackerBeyondRangeIsLeftAlone() {
    learn(1);
    mark();
    FakeLiving distant = mob(80D);
    hits.struck(distant, 5D);

    rewind();

    assertThat(billed(distant)).isZero();
  }

  @Test
  void aHitBeforeTheRewindPointIsNotBilled() {
    learn(1);
    FakeLiving early = mob(2.5D);
    hits.struck(early, 5D);
    pause();
    mark();
    FakeLiving late = mob(4.5D);
    hits.struck(late, 5D);

    rewind();

    assertThat(billed(early)).isZero();
    assertThat(billed(late)).isGreaterThan(0D);
  }

  @Test
  void theReservoirReturnsToWhatItHeldAtTheRewindPoint() {
    learn(1);
    mark();
    tide.fill(hits.bench.player, 6D);
    double held = tide.blood(hits.bench.player);
    FakeLiving zombie = mob(2.5D);
    hits.struck(zombie, 4D);
    tide.draw(hits.bench.player, held);
    assertThat(tide.blood(hits.bench.player)).isZero();

    rewind();

    assertThat(tide.blood(hits.bench.player)).isGreaterThanOrEqualTo(held - 1.0E-6D);
    assertThat(tide.blood(hits.bench.player)).isLessThanOrEqualTo(tide.getReservoirHealth(1) + 1.0E-6D);
  }

  @Test
  void aKillingBlowsSaveBillsTheKillerUpToTheCreatureCap() {
    learn(3);
    mark();
    FakeLiving creeper = mob(2.5D);

    hits.struck(creeper, 500D);
    hits.bench.advance(3);

    double thorns = ThornsHits.thorns(hits.bench.player) + ThornsHits.drain(hits.bench.player);
    assertThat(creeper.damageTaken()).isGreaterThanOrEqualTo(20D).isLessThanOrEqualTo(20D + thorns + 1.0E-6D);
  }

  @Test
  void withoutTheAbilityTheRewindBillsNobody() {
    hits.bench.kit.mutate("tragoul", "chronos");
    hits.bench.upgrade("chronos", SecondChance.class, 1);
    mark();
    FakeLiving zombie = mob(2.5D);
    hits.struck(zombie, 5D);

    rewind();

    assertThat(billed(zombie)).isZero();
  }
}
