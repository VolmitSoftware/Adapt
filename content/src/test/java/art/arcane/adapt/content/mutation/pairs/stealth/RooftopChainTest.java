package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Agility, second ability: Rooftop Chain turns a kill from hiding into Skyrunner charges and Slipstream speed. */
class RooftopChainTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner sky;
  private Slipstream stream;
  private RooftopChain chain;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    sky = StealthAgility.learn(bench, level, 1);
    stream = bench.upgrade("agility", Slipstream.class, 1);
    chain = bench.handler("stealth", "agility", AbilitySlot.SECOND, RooftopChain.class);
  }

  /** The bench player kills a fresh mob with a hit that went unseen. */
  private void unseenKill() {
    StealthPairMob victim = PairTests.mob(bench);
    PairTests.unseen(bench);
    PairTests.strike(bench, bench.player, victim, 1D);
    PairTests.kill(bench, victim);
  }

  private void takeOff() {
    bench.player.setOnGround(true);
    StealthAgility.move(bench);
    bench.player.setOnGround(false);
    StealthAgility.move(bench);
  }

  @Test
  void anUnseenKillInTheAirRefillsEveryMidAirCharge() {
    learn(1);
    bench.player.setOnGround(false);
    sky.setCharges(bench.player, 0, sky.getMidAirCharges(1));

    unseenKill();

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1));
  }

  @Test
  void anUnseenKillInTheAirKeepsChargesAboveTheMaximum() {
    learn(1);
    int full = sky.getMidAirCharges(1);
    bench.player.setOnGround(false);
    sky.setCharges(bench.player, full + 2, full);

    unseenKill();

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(full + 2);
  }

  @Test
  void anUnseenKillBeforeTheFirstMoveOfAnAirtimeCountsTheExtraCharges() {
    learn(1);
    int full = sky.getMidAirCharges(1);
    Subscription source = Skyrunner.chargeSource(Id.adapt("test/rooftop"), (PlayerRef player) -> 2);
    try {
      bench.player.setOnGround(false);

      unseenKill();

      assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(full + 2);
    } finally {
      source.cancel();
    }
  }

  @Test
  void anUnseenKillOnTheGroundBanksChargesForTheNextTakeoff() {
    learn(3);
    bench.player.setOnGround(true);

    unseenKill();
    takeOff();

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1) + 2);
  }

  @Test
  void theFirstLevelBanksOneCharge() {
    learn(1);
    bench.player.setOnGround(true);

    unseenKill();
    takeOff();

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1) + 1);
  }

  @Test
  void theBankExpires() throws InterruptedException {
    learn(1);
    chain.getConfig().bankMillis = 1L;
    bench.player.setOnGround(true);

    unseenKill();
    Thread.sleep(20L);
    takeOff();

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1));
  }

  @Test
  void slipstreamRunsAtItsCeilingWithAFreshSlideAfterTheKill() throws ReflectiveOperationException {
    learn(1);
    bench.player.setOnGround(true);
    bench.player.setSprinting(true);
    stream.runRamp.update(bench.player, stream.ramp(stream.getActiveLevel(bench.player)), 1_000L);
    UUID id = bench.player.uuid();
    Field cooldown = Slipstream.class.getDeclaredField("slideCooldown");
    cooldown.setAccessible(true);
    Cooldowns slide = (Cooldowns) cooldown.get(stream);
    slide.mark(id, 60_000L);
    assertThat(slide.isReady(id, 60_000L)).isFalse();
    assertThat(stream.atFullSpeed(bench.player)).isFalse();

    unseenKill();
    StealthAgility.move(bench);

    assertThat(stream.atFullSpeed(bench.player)).isTrue();
    assertThat(slide.isReady(id, 60_000L)).isTrue();
  }

  @Test
  void theSecondLevelAddsSpeedOneAndTheThirdSpeedTwo() {
    learn(2);
    unseenKill();
    assertThat(bench.player.effect(Id.minecraft("speed")).amplifier()).isEqualTo(0);
    assertThat(bench.player.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(60);
  }

  @Test
  void theThirdLevelGivesSpeedTwoForFourSeconds() {
    learn(3);
    unseenKill();
    assertThat(bench.player.effect(Id.minecraft("speed")).amplifier()).isEqualTo(1);
    assertThat(bench.player.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(80);
  }

  @Test
  void theTrailLeadsBackToTheBody() {
    learn(1);
    List<AdaptEffectEvent> trails = StealthCueLog.cues(bench, "rooftop_chain");

    unseenKill();

    assertThat(trails).singleElement().satisfies((AdaptEffectEvent event) ->
        assertThat(event.args().vector("body", Vec3.ZERO)).isNotEqualTo(bench.player.location().position()));
  }

  @Test
  void theFirstLevelGivesNoSpeed() {
    learn(1);
    unseenKill();
    assertThat(bench.player.hasEffect(Id.minecraft("speed"))).isFalse();
  }

  @Test
  void aKillThatWasSeenGivesNothing() {
    learn(3);
    bench.player.setOnGround(true);

    PairTests.kill(bench, PairTests.mob(bench));
    takeOff();

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1));
    assertThat(bench.player.hasEffect(Id.minecraft("speed"))).isFalse();
  }

  @Test
  void aFarmedKillGivesNothing() {
    learn(3);
    bench.player.setOnGround(true);
    StealthPairMob victim = PairTests.mob(bench);
    MobOrigin.record(victim, CreatureSpawnEvent.Reason.SPAWNER);
    PairTests.unseen(bench);
    PairTests.strike(bench, bench.player, victim, 1D);

    PairTests.kill(bench, victim);
    takeOff();

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1));
  }
}
