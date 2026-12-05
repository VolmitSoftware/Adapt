package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class DiscoveryNaturalistTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");

  @TempDir
  Path data;

  private TestPlatform platform;
  private ViewerHost viewers;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillDiscovery discovery;

  @BeforeEach
  void start() {
    viewers = mock(ViewerHost.class);
    platform = TestPlatform.builder(data).viewers(viewers).build();
    player = platform.player("Naturalist", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
    discovery = (SkillDiscovery) adapt.core().getAdaptServer().getSkillRegistry().getSkill("discovery");
  }

  @AfterEach
  void stop() {
    ViewerGlowPort.current().discardViewer(player.uuid());
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aStudiedCreaturesFirstHitInAFightDealsNothing() {
    masterwork();
    study(ZOMBIE);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);

    assertThat(hitBy(zombie, 5D).damage()).isZero();
    assertThat(hitBy(zombie, 5D).damage()).isPositive();
  }

  @Test
  void aHitAfterTheFightGapOpensANewFight() throws InterruptedException {
    masterwork();
    study(ZOMBIE);
    discovery.getConfig().masterworkFightGapMillis = 1L;
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);

    hitBy(zombie, 5D);
    Thread.sleep(5L);

    assertThat(hitBy(zombie, 5D).damage()).isZero();
  }

  @Test
  void aSpeciesBelowItsCapHitsInFull() {
    masterwork();
    learnFieldNotes();
    SpeciesNotes.record(PlayerApi.profile(profile), ZOMBIE, 0.15D, 100D);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);

    assertThat(hitBy(zombie, 5D).damage()).isPositive();
  }

  @Test
  void withoutMasterworkAStudiedSpeciesHitsInFull() {
    study(ZOMBIE);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);

    assertThat(hitBy(zombie, 5D).damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aStudiedCreatureInRangeGlowsForThePlayer() {
    masterwork();
    study(ZOMBIE);
    FakeLiving near = MutationKit.zombie(platform.world(), 10.5D, 61D, 0.5D);
    FakeLiving far = MutationKit.zombie(platform.world(), 0.5D, 61D, 30.5D);

    discovery.markStudied(player, 500L);

    verify(viewers).setGlow(player, near, GlowColor.AQUA);
    verify(viewers, never()).setGlow(eq(player), eq(far), any(GlowColor.class));
  }

  @Test
  void aCreatureBelowItsCapDoesNotGlow() {
    masterwork();
    learnFieldNotes();
    MutationKit.zombie(platform.world(), 10.5D, 61D, 0.5D);

    discovery.markStudied(player, 500L);

    verify(viewers, never()).setGlow(eq(player), any(), any(GlowColor.class));
  }

  private void study(Id species) {
    learnFieldNotes();
    SpeciesNotes.record(PlayerApi.profile(profile), species, 100D, 100D);
  }

  private void learnFieldNotes() {
    DiscoveryFieldNotes notes = discovery.getAdaptations().stream().filter(DiscoveryFieldNotes.class::isInstance)
        .map(DiscoveryFieldNotes.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("discovery").setAdaptation(notes, 1);
  }

  private EntityDamageByEntityEvent hitBy(FakeLiving attacker, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  @Test
  void anUnmasterworkForgetsTheFightSoARoundTripOpensANewOne() {
    masterwork();
    study(ZOMBIE);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);
    assertThat(hitBy(zombie, 5D).damage()).isZero();

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("discovery"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    assertThat(hitBy(zombie, 5D).damage()).isPositive();

    masterwork();

    assertThat(hitBy(zombie, 5D).damage()).isZero();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("discovery");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), discovery)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
