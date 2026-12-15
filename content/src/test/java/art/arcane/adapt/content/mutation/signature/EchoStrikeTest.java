package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationPrice;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.content.adaptation.chronos.ChronosTemporalEcho;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The reference signature: Chronos with Swords, either leading, fills the first ability slot with Echo Strike. */
class EchoStrikeTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private MutationKit kit;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class, SkillSwords.class));
    profile = adapt.join(player);
    kit = new MutationKit(adapt, profile);
  }

  private void mergeWithoutTemporalEcho() {
    kit.mutate("chronos", "swords");
    // Merging Chronos retains Temporal Echo. Isolate the third-hit signature from its five-tick strike.
    var echo = kit.registry().getAdaptation(ChronosTemporalEcho.ID);
    assertThat(PlayerPreferences.set(echo, profile, ChronosTemporalEcho.MELEE, CommonPreferences.Toggle.OFF)).isTrue();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theSignatureFillsTheFirstSlotAtTheAbilityPrice() {
    mergeWithoutTemporalEcho();
    MutationAdaptation convergence = kit.adaptation("chronos", "swords", AbilitySlot.FIRST);

    assertThat(convergence.getSignature()).isInstanceOf(EchoStrike.class);
    assertThat(C.stripColor(convergence.getDisplayName())).isEqualTo("Echo Strike");
    assertThat(convergence.getDescription()).startsWith("Every third sword hit strikes again");
    assertThat(List.of(convergence.getCostFor(1), convergence.getCostFor(2), convergence.getCostFor(3)))
        .isEqualTo(MutationPrice.ABILITY.costs());
    assertThat(convergence.getCooldownMillis(3)).isZero();
    StatLines stats = new StatLines();
    convergence.addLevelStats(3, stats);
    assertThat(stats.lines()).hasSize(3);
    assertThat(kit.mutated("chronos", "swords").getMutationAdaptation(AbilitySlot.FIRST).getSignature())
        .isInstanceOf(EchoStrike.class);
  }

  @Test
  void everyThirdSwordHitEchoesASecondLaterWithTheLevelsShare() {
    mergeWithoutTemporalEcho();
    kit.learn("chronos", "swords", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);

    kit.hit(player, zombie, 6D, false);
    kit.hit(player, zombie, 6D, false);
    platform.scheduler().advance(25);
    assertThat(zombie.damageTaken()).isZero();

    kit.hit(player, zombie, 8D, false);
    platform.scheduler().advance(10);
    assertThat(zombie.damageTaken()).isZero();
    platform.scheduler().advance(15);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(0.001D));
    assertThat(player.heardSounds()).isNotEmpty();
  }

  @Test
  void theFiveTickShadeAndThirdHitSignatureKeepTheirOwnTiming() {
    kit.mutate("chronos", "swords");
    kit.learn("chronos", "swords", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);
    for (int hit = 0; hit < 3; hit++) {
      kit.hit(player, zombie, 6D, false);
    }
    platform.scheduler().advance(6);
    assertThat(zombie.damageTaken()).isCloseTo(2.7D, within(0.001D));
    platform.scheduler().advance(15);
    assertThat(zombie.damageTaken()).isCloseTo(5.7D, within(0.001D));
  }

  @Test
  void swordsLeadingEchoesTheSameWay() {
    mergeWithoutTemporalEcho();
    kit.learn("chronos", "swords", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);

    for (int hit = 0; hit < 3; hit++) {
      kit.hit(player, zombie, 10D, false);
    }
    platform.scheduler().advance(25);

    assertThat(zombie.damageTaken()).isCloseTo(3.5D, within(0.001D));
  }

  @Test
  void sweepHitsDoNotCountTowardTheEcho() {
    mergeWithoutTemporalEcho();
    kit.learn("chronos", "swords", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);
    FakeLiving other = MutationKit.zombie(platform.world(), 3.5D, 61D, 0.5D);

    kit.hit(player, zombie, 6D, false);
    for (int sweep = 0; sweep < 4; sweep++) {
      adapt.post(new EntityDamageByEntityEvent(other, player, player, DamageCause.ENTITY_SWEEP_ATTACK,
          Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
    }
    platform.scheduler().advance(40);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(other.damageTaken()).isZero();
  }

  @Test
  void nothingEchoesWithoutTheLearnedAdaptation() {
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);
    for (int hit = 0; hit < 3; hit++) {
      kit.hit(player, zombie, 6D, false);
    }
    mergeWithoutTemporalEcho();
    for (int hit = 0; hit < 3; hit++) {
      kit.hit(player, zombie, 6D, false);
    }
    platform.scheduler().advance(40);

    assertThat(zombie.damageTaken()).isZero();
  }
}
