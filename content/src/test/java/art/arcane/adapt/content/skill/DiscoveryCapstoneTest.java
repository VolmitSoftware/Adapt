package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.FieldGuide;
import art.arcane.adapt.content.adaptation.discovery.LongRoad;
import art.arcane.adapt.content.adaptation.discovery.Scholar;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.Survivor;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.engine.masterwork.Masteries;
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

class DiscoveryCapstoneTest {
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
    PlayerSkillLine line = profile.getData().getSkillLine("discovery");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), discovery)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
    DiscoveryFieldNotes notes = discovery.getAdaptations().stream().filter(DiscoveryFieldNotes.class::isInstance)
        .map(DiscoveryFieldNotes.class::cast).findFirst().orElseThrow();
    line.setAdaptation(notes, 1);
    SpeciesNotes.record(PlayerApi.profile(profile), ZOMBIE, 100D, 100D);
  }

  @AfterEach
  void stop() {
    ViewerGlowPort.current().discardViewer(player.uuid());
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theCapstoneShowsStudiedCreaturesThroughWallsAt32Blocks() {
    capstone();
    FakeLiving zombie = MutationKit.zombie(platform.world(), 0.5D, 61D, 28.5D);

    discovery.markStudied(player, 500L);

    verify(viewers).setGlow(player, zombie, GlowColor.AQUA);
  }

  @Test
  void aStudiedCreaturePast24BlocksStaysHiddenWithoutTheCapstone() {
    FakeLiving zombie = MutationKit.zombie(platform.world(), 0.5D, 61D, 28.5D);

    discovery.markStudied(player, 500L);

    verify(viewers, never()).setGlow(eq(player), eq(zombie), any(GlowColor.class));
  }

  @Test
  void theCapstoneMakesTheFirstHitOnAStudiedCreatureEachFightACrit() {
    capstone();
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);
    double plain = hit(zombie, 4D, true).damage();

    FakeLiving other = MutationKit.zombie(platform.world(), 2.5D, 61D, 2.5D);
    double first = hit(other, 4D, false).damage();
    double second = hit(other, 4D, false).damage();

    assertThat(first).isCloseTo(second * discovery.getConfig().capstoneCritMultiplier, within(1.0E-9D));
    assertThat(plain).isCloseTo(second, within(1.0E-9D));
  }

  @Test
  void theFirstHitOnAStudiedCreatureIsNotACritWithoutTheCapstone() {
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);

    double first = hit(zombie, 4D, false).damage();
    double second = hit(zombie, 4D, false).damage();

    assertThat(first).isCloseTo(second, within(1.0E-9D));
  }

  private void capstone() {
    for (Id mastery : List.of(FieldGuide.ID, LongRoad.ID, Scholar.ID, Survivor.ID)) {
      assertThat(Masteries.buy(profile.getData(), discovery, Masteries.group(discovery, mastery)))
          .isEqualTo(Masteries.Purchase.BOUGHT);
    }
    assertThat(Masteries.buyCapstone(profile.getData(), discovery)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private EntityDamageByEntityEvent hit(FakeLiving victim, double damage, boolean critical) {
    return adapt.post(new EntityDamageByEntityEvent(victim, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, critical, FinalDamage.IDENTITY));
  }
}
