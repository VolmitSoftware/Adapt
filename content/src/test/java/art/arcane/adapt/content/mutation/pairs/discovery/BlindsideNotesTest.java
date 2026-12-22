package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Stealth, second ability: Blindside Notes raises the Field Notes bonus on unseen hits. */
class BlindsideNotesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillStealth.class));
    zombie = DiscoveryMob.zombie(bench, 0.5D, 3.5D);
    zombie.setLineOfSight(false);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenHitTakesMoreOfTheBonus() {
    learn(1);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(6.25D, within(1.0E-6D));
  }

  @Test
  void theTopLevelDoublesTheBonus() {
    learn(3);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(7D, within(1.0E-6D));
  }

  @Test
  void aCreatureThatSeesYouTakesTheUsualBonus() {
    learn(3);
    zombie.setLineOfSight(true);
    faceThePlayer();

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(6D, within(1.0E-6D));
  }

  @Test
  void aHitFromBehindInTheOpenTakesMoreOfTheBonus() {
    learn(1);
    zombie.setLineOfSight(true);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(6.25D, within(1.0E-6D));
  }

  @Test
  void aHitFromTheFrontInTheOpenTakesTheUsualBonus() {
    learn(1);
    zombie.setLineOfSight(true);
    faceThePlayer();

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(6D, within(1.0E-6D));
  }

  @Test
  void aMobAfterYouTakesTheUsualBonusEvenFromBehind() {
    learn(3);
    zombie.setLineOfSight(true);
    zombie.setTarget(bench.player);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(6D, within(1.0E-6D));
  }

  private void faceThePlayer() {
    Loc at = zombie.location();
    zombie.moveTo(new Loc(at.world(), at.x(), at.y(), at.z(), 180F, 0F));
  }

  private void learn(int level) {
    bench.ability("discovery", "stealth", AbilitySlot.SECOND, level);
    bench.upgrade("discovery", ExplorersLuck.class, 3);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), zombie.type(), 1D, 10D);
  }
}
