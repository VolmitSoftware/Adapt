package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight;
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
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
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
  private static final Id SKELETON = Id.minecraft("skeleton");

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

  @Test
  void aStudiedShootersFirstArrowInAFightDealsNothing() {
    masterwork();
    study(SKELETON);
    FakeLiving skeleton = platform.world().add(new FakeLiving(SKELETON, new Loc(platform.world(), 6.5D, 61D, 0.5D)));

    assertThat(shotBy(skeleton, 5D).damage()).isZero();
    assertThat(shotBy(skeleton, 5D).damage()).isPositive();
  }

  @Test
  void eachStudiedCreatureOpensItsOwnFight() {
    masterwork();
    study(ZOMBIE);
    FakeLiving first = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);
    FakeLiving second = MutationKit.zombie(platform.world(), -1.5D, 61D, 0.5D);

    assertThat(hitBy(first, 5D).damage()).isZero();
    assertThat(hitBy(second, 5D).damage()).isZero();
    assertThat(hitBy(first, 5D).damage()).isPositive();
  }

  @Test
  void onlyTheNearestStudiedCreaturesGlowUpToTheCap() {
    masterwork();
    study(ZOMBIE);
    discovery.getConfig().masterworkMaxStudiedGlows = 1;
    FakeLiving far = MutationKit.zombie(platform.world(), 12.5D, 61D, 0.5D);
    FakeLiving near = MutationKit.zombie(platform.world(), 4.5D, 61D, 0.5D);

    discovery.markStudied(player, 500L);

    verify(viewers).setGlow(player, near, GlowColor.AQUA);
    verify(viewers, never()).setGlow(eq(player), eq(far), any(GlowColor.class));
  }

  @Test
  void aStudiedCreatureLeavingRangeStopsGlowing() {
    masterwork();
    study(ZOMBIE);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 10.5D, 61D, 0.5D);
    discovery.markStudied(player, 500L);
    verify(viewers).setGlow(player, zombie, GlowColor.AQUA);

    zombie.moveTo(new Loc(platform.world(), 0.5D, 61D, 40.5D));
    discovery.markStudied(player, 500L);

    verify(viewers).clearGlow(player, zombie.entityId());
  }

  @Test
  void anUnmasterworkClearsTheStudiedGlow() {
    masterwork();
    study(ZOMBIE);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 10.5D, 61D, 0.5D);
    discovery.markStudied(player, 500L);

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("discovery"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    discovery.markStudied(player, 500L);

    verify(viewers).clearGlow(player, zombie.entityId());
  }

  @Test
  void insightReadsAStudiedSpeciesInFullAtOnce() {
    masterwork();
    study(ZOMBIE);
    MutationKit.zombie(platform.world(), 0.5D, 61D, 3.5D);

    lookOnce(learnInsight());

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Zombie", "Speed", "Detection Range"));
  }

  @Test
  void insightReadsASpeciesBelowItsCapAtTheLearnedLevel() {
    masterwork();
    learnFieldNotes();
    SpeciesNotes.record(PlayerApi.profile(profile), ZOMBIE, 0.15D, 100D);
    MutationKit.zombie(platform.world(), 0.5D, 61D, 3.5D);

    lookOnce(learnInsight());

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Zombie"));
    assertThat(player.actionBars()).noneMatch((String bar) -> bar.contains("Speed") || bar.contains("Detection Range"));
  }

  private DiscoveryInsight learnInsight() {
    DiscoveryInsight insight = discovery.getAdaptations().stream().filter(DiscoveryInsight.class::isInstance)
        .map(DiscoveryInsight.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("discovery").setAdaptation(insight, 1);
    return insight;
  }

  private void lookOnce(DiscoveryInsight insight) {
    Loc at = player.location();
    adapt.post(new PlayerMoveEvent(player, new Loc(at.world(), at.x(), at.y(), at.z(), 90F, 0F), at));
    insight.onTick();
    platform.scheduler().advance(5);
  }

  private EntityDamageByEntityEvent shotBy(FakeLiving shooter, double damage) {
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), shooter.eyeLocation()));
    arrow.setShooter(shooter);
    return adapt.post(new EntityDamageByEntityEvent(player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), damage, false, FinalDamage.IDENTITY));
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
