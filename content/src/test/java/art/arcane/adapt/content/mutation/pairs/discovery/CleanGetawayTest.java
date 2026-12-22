package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Agility, third ability: Clean Getaway turns a resistance save into an escape. */
class CleanGetawayTest {
  private static final int START_LEVELS = 30;
  private static final int CHECK_TICKS = 80;
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAgility.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(START_LEVELS);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveRefillsTheAirMovesAndGivesTheBurst() {
    learn(1);
    Skyrunner sky = skyrunner(0);
    List<AdaptEffectEvent> streaks = DiscoveryBench.cues(bench, "clean_getaway");

    save();

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1));
    assertThat(bench.player.effect(SPEED)).satisfies((EffectInstance speed) -> {
      assertThat(speed.durationTicks()).isEqualTo(40);
      assertThat(speed.amplifier()).isEqualTo(2);
    });
    assertThat(bench.player.effect(JUMP_BOOST)).satisfies((EffectInstance jump) -> {
      assertThat(jump.durationTicks()).isEqualTo(40);
      assertThat(jump.amplifier()).isEqualTo(1);
    });
    assertThat(streaks).hasSize(1);
  }

  @Test
  void aCleanEscapeGivesBackHalfTheLevelsAtLevelOne() {
    learn(1);

    int spent = START_LEVELS - saveAndSettle();

    assertThat(spent).isPositive();
    assertThat(bench.player.level()).isEqualTo(START_LEVELS - spent + Math.round(spent * 0.5F));
  }

  @Test
  void theTopLevelBurstsLongerAndGivesEverythingBack() {
    learn(3);

    saveAndSettle();
    bench.advance(CHECK_TICKS);

    assertThat(bench.player.level()).isEqualTo(START_LEVELS);
  }

  @Test
  void theBurstGrowsWithTheLevel() {
    learn(3);

    save();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(80);
  }

  @Test
  void aMobHuntingYouInsideTheRadiusDeniesTheRefund() {
    learn(3);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 6.5D, 0.5D);
    zombie.setTarget(bench.player);

    int after = saveAndSettle();
    bench.advance(CHECK_TICKS);

    assertThat(bench.player.level()).isEqualTo(after);
    assertThat(after).isLessThan(START_LEVELS);
  }

  @Test
  void aMobThatIsNotHuntingYouLetsTheRefundThrough() {
    learn(3);
    DiscoveryMob.zombie(bench, 6.5D, 0.5D);

    saveAndSettle();
    bench.advance(CHECK_TICKS);

    assertThat(bench.player.level()).isEqualTo(START_LEVELS);
  }

  @Test
  void aPlayerWhoHitYouAndStaysCloseDeniesTheRefund() {
    learn(3);
    PlayerRef rival = bench.platform.player("Rival", 4.5D, SignatureBench.Y, 0.5D);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, rival, rival, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));

    int after = saveAndSettle();
    bench.advance(CHECK_TICKS);

    assertThat(bench.player.level()).isEqualTo(after);
  }

  @Test
  void theRefundNeverExceedsTheLevelsTheSaveTook() {
    CleanGetaway getaway = learn(1);
    getaway.getConfig().refundShareByLevel = new double[]{3D, 3D, 3D};

    saveAndSettle();
    bench.advance(CHECK_TICKS);

    assertThat(bench.player.level()).isEqualTo(START_LEVELS);
  }

  @Test
  void aHitThatIsNotSavedDoesNothing() {
    learn(3);
    bench.player.setLevel(0);

    DiscoveryBench.nearlyFatal(bench);
    bench.advance(CHECK_TICKS + 1);

    assertThat(bench.player.effect(SPEED)).isNull();
    assertThat(bench.player.level()).isZero();
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNoBurst() {
    bench.kit.mutate("discovery", "agility");

    save();
    bench.advance(CHECK_TICKS);

    assertThat(bench.player.effect(SPEED)).isNull();
    assertThat(bench.player.level()).isLessThan(START_LEVELS);
  }

  private CleanGetaway learn(int level) {
    bench.ability("discovery", "agility", AbilitySlot.THIRD, level);
    return bench.handler("discovery", "agility", AbilitySlot.THIRD, CleanGetaway.class);
  }

  /** Skyrunner at level 1, airborne with {@code charges} mid-air charges left. */
  private Skyrunner skyrunner(int charges) {
    Skyrunner sky = bench.upgrade("agility", Skyrunner.class, 1);
    bench.player.setOnGround(false);
    sky.setCharges(bench.player, charges, sky.getMidAirCharges(1));
    return sky;
  }

  private void save() {
    DiscoveryBench.nearlyFatal(bench);
    bench.advance(1);
  }

  /** Saves the player, returns their levels right after, then runs to the escape check. */
  private int saveAndSettle() {
    save();
    int after = bench.player.level();
    bench.advance(CHECK_TICKS);
    return after;
  }
}
