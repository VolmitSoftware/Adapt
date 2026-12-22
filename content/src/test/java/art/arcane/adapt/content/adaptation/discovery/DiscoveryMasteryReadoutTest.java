package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** What Field Guide and Long Road show the player when they do their work. */
class DiscoveryMasteryReadoutTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final Id VILLAGE = Id.minecraft("village_plains");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> discovery;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Explorer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    discovery = registry.getSkill("discovery");
    PlayerSkillLine line = profile.getData().getSkillLine("discovery");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), discovery)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aFieldGuideKillOfAKnownSpeciesShowsTheNewBankAndTheFactor() {
    buy(FieldGuide.ID);

    killTwiceWhileReading();

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar)
        .contains("Field Guide 2x", "Zombie notes", "0.6"));
  }

  @Test
  void aFieldGuideFirstKillAlsoShowsTheDoubledBank() {
    buy(FieldGuide.ID);
    DiscoveryInsight insight = learn(DiscoveryInsight.class, 1);
    DiscoveryFieldNotes notes = learn(DiscoveryFieldNotes.class, 5);
    insight.read(player.uuid(), ZOMBIE);

    notes.recordKillOwned(player, ZOMBIE, player.location());

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar)
        .contains("Field Guide 2x", "Zombie notes", "0.3"));
  }

  @Test
  void aKillOfAKnownSpeciesWithoutFieldGuideShowsNoGuideLine() {
    killTwiceWhileReading();

    assertThat(player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Field Guide"));
  }

  @Test
  void longRoadSaysTheStructureTrailblazerJustLogged() {
    buy(LongRoad.ID);

    visitVillage();

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar)
        .contains("Logged Village Plains", "Sixth Sense passes over it"));
  }

  @Test
  void longRoadStaysQuietWhenSixthSenseIsSetToOneType() {
    buy(LongRoad.ID);
    learn(DiscoverySixthSense.class, 5);
    profile.getData().getPreferences().set(DiscoverySixthSense.ID.toString(), "structures", "SETTLEMENTS");

    visitVillage();

    assertThat(player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Logged"));
  }

  @Test
  void aStructureVisitWithoutLongRoadLogsSilently() {
    visitVillage();

    assertThat(FirstVisits.logged(learn(DiscoveryTrailblazer.class, 5).getPlayer(player), VILLAGE)).isTrue();
    assertThat(player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Logged"));
  }

  private void killTwiceWhileReading() {
    DiscoveryInsight insight = learn(DiscoveryInsight.class, 1);
    DiscoveryFieldNotes notes = learn(DiscoveryFieldNotes.class, 5);
    FakeLiving zombie = platform.world().add(new FakeLiving(ZOMBIE, new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    zombie.trait(EntityTrait.MONSTER);
    insight.read(player.uuid(), ZOMBIE);
    notes.recordKillOwned(player, ZOMBIE, zombie.location());
    notes.recordKillOwned(player, ZOMBIE, zombie.location());
  }

  /** Logs the biome first, as Trailblazer's first scan would, then lets Trailblazer's scan log the village. */
  private void visitVillage() {
    DiscoveryTrailblazer trailblazer = learn(DiscoveryTrailblazer.class, 5);
    Loc at = player.location();
    platform.world().structuresAt(new ChunkPos(at.chunkX(), at.chunkZ()), List.of(new GeneratedStructure(VILLAGE,
        Id.minecraft("jigsaw"), new Box(at.x() - 8D, 0D, at.z() - 8D, at.x() + 8D, 200D, at.z() + 8D))));
    PlayerProfile data = trailblazer.getPlayer(player);
    assertThat(FirstVisits.record(data, player, List.of())).isEqualTo(FirstVisits.Visit.BIOME);
    trailblazer.onTick();
    platform.scheduler().advance(2);
    assertThat(FirstVisits.logged(data, VILLAGE)).isTrue();
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), discovery, Masteries.group(discovery, mastery)))
        .isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = discovery.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("discovery").setAdaptation(adaptation, level);
    return adaptation;
  }
}
