package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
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
import static org.assertj.core.api.Assertions.within;

class DiscoveryMasteriesTest {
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
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class, SkillStealth.class, SkillAgility.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    discovery = registry.getSkill("discovery");
    masterwork(profile);
    profile.getData().getSkillLine("discovery").giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void discoveryDeclaresFourMasteriesOverFourteenAdaptationsAndACapstone() {
    assertThat(discovery.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(FieldGuide.ID, LongRoad.ID, Scholar.ID, Survivor.ID);
    assertThat(discovery.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(discovery, mastery)).isNotBlank().doesNotContain("{");
      assertThat(mastery.members()).allMatch((Id member) -> discovery.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(discovery.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(14);
    assertThat(Masteries.perk(discovery, mastery(FieldGuide.ID))).contains("2x progress");
    assertThat(Masteries.perk(discovery, mastery(Scholar.ID))).contains("5 skills");
    assertThat(Masteries.perk(discovery, mastery(Survivor.ID))).contains("3 more armor", "7s");
    assertThat(Masteries.capstoneText(discovery)).contains("32 blocks");
  }

  @Test
  void fieldGuideBanksDoubleProgressForAKillOfTheSpeciesInsightIsReading() {
    buy(FieldGuide.ID);

    assertThat(bankedAfterAKillWhileReading(true)).isCloseTo(2D * bankedPerKill(), within(1.0E-9D));
  }

  @Test
  void aKillOfTheSpeciesInsightIsReadingBanksPlainProgressWithoutFieldGuide() {
    assertThat(bankedAfterAKillWhileReading(true)).isCloseTo(bankedPerKill(), within(1.0E-9D));
  }

  @Test
  void fieldGuideBanksPlainProgressForASpeciesInsightIsNotReading() {
    buy(FieldGuide.ID);

    assertThat(bankedAfterAKillWhileReading(false)).isCloseTo(bankedPerKill(), within(1.0E-9D));
  }

  @Test
  void longRoadPassesOverAStructureTrailblazerAlreadyLogged() {
    buy(LongRoad.ID);
    DiscoverySixthSense sense = learn(DiscoverySixthSense.class, 5);
    logVillage();

    sense.acceptCandidateOwned(player, sensed(VILLAGE));
    assertThat(profile.getData().getStat("discovery.sixth-sense.senses")).isZero();

    sense.acceptCandidateOwned(player, sensed(Id.minecraft("pillager_outpost")));
    assertThat(profile.getData().getStat("discovery.sixth-sense.senses")).isEqualTo(1D);
  }

  @Test
  void sixthSensePointsAtALoggedStructureWithoutLongRoad() {
    DiscoverySixthSense sense = learn(DiscoverySixthSense.class, 5);
    logVillage();

    sense.acceptCandidateOwned(player, sensed(VILLAGE));

    assertThat(profile.getData().getStat("discovery.sixth-sense.senses")).isEqualTo(1D);
  }

  /** The Field Notes bonus banked against zombies by one kill, made while Insight reads a zombie or nothing. */
  private double bankedAfterAKillWhileReading(boolean reading) {
    DiscoveryInsight insight = learn(DiscoveryInsight.class, 1);
    DiscoveryFieldNotes notes = learn(DiscoveryFieldNotes.class, 5);
    FakeLiving zombie = zombie();
    if (reading) {
      insight.read(player.uuid(), ZOMBIE);
    }
    notes.recordKillOwned(player, ZOMBIE, zombie.location());
    return SpeciesNotes.bankedBonus(notes.getPlayer(player), ZOMBIE, 100D);
  }

  private double bankedPerKill() {
    return learn(DiscoveryFieldNotes.class, 5).getConfig().bonusPerKill;
  }

  /** Walks Trailblazer's log through a plains village standing on the player: the first visit logs the biome, the second the village. */
  private void logVillage() {
    Loc at = player.location();
    platform.world().structuresAt(new ChunkPos(at.chunkX(), at.chunkZ()), List.of(new GeneratedStructure(VILLAGE,
        Id.minecraft("jigsaw"), new Box(at.x() - 8D, 0D, at.z() - 8D, at.x() + 8D, 200D, at.z() + 8D))));
    PlayerProfile data = learn(DiscoverySixthSense.class, 5).getPlayer(player);
    assertThat(FirstVisits.record(data, player)).isEqualTo(FirstVisits.Visit.BIOME);
    assertThat(FirstVisits.record(data, player)).isEqualTo(FirstVisits.Visit.STRUCTURE);
    platform.world().structuresAt(new ChunkPos(at.chunkX(), at.chunkZ()), List.of());
  }

  /** A structure of this kind 40 blocks east of the player, inside Sixth Sense's range. */
  private StructureSense.Sensed sensed(Id structure) {
    double x = player.location().x() + 40D;
    return new StructureSense.Sensed(platform.world().uid(), x, 0.5D, structure, "Structure", "",
        new Box(x - 4D, 0D, -4D, x + 4D, 200D, 4D));
  }

  @Test
  void scholarKeepsUnityFromFeedingAPickedSkill() {
    buy(Scholar.ID);
    DiscoveryUnity unity = learn(DiscoveryUnity.class, 3);
    assertThat(PlayerPreferences.set(unity, profile, Scholar.SKIPS.get(0), Scholar.Skip.STEALTH)).isTrue();
    PlayerSkillLine stealth = profile.getData().getSkillLine("stealth");
    PlayerSkillLine agility = profile.getData().getSkillLine("agility");
    double stealthBefore = stealth.getXp();
    double agilityBefore = agility.getXp();

    gainExperience(stealth, agility);

    assertThat(stealth.getXp()).isEqualTo(stealthBefore);
    assertThat(agility.getXp()).isGreaterThan(agilityBefore);
  }

  @Test
  void aPickedSkillIsStillFedWithoutScholar() {
    DiscoveryUnity unity = learn(DiscoveryUnity.class, 3);
    PlayerPreferences.set(unity, profile, Scholar.SKIPS.get(0), Scholar.Skip.STEALTH);
    PlayerPreferences.set(unity, profile, Scholar.SKIPS.get(1), Scholar.Skip.AGILITY);
    PlayerSkillLine stealth = profile.getData().getSkillLine("stealth");
    PlayerSkillLine agility = profile.getData().getSkillLine("agility");
    double before = stealth.getXp() + agility.getXp();

    gainExperience(stealth, agility);

    assertThat(stealth.getXp() + agility.getXp()).isGreaterThan(before);
  }

  @Test
  void survivorAddsArmorInCoverAndHoldsItAfterLeaving() {
    platform.items().hardness("stone", 1.5F, 6F);
    platform.world().set(0, 60, 0, "stone");
    FakePlayer plain = platform.player("Plain", 0.5D, 61D, 0.5D);
    AdaptPlayer plainProfile = adapt.join(plain);
    masterwork(plainProfile);
    DiscoveryArmor worldArmor = learn(profile, DiscoveryArmor.class, 3);
    learn(plainProfile, DiscoveryArmor.class, 3);
    buy(Survivor.ID);

    worldArmor.onTick();
    platform.scheduler().advance(1);

    double survivor = armor(player);
    assertThat(survivor - armor(plain)).isCloseTo(0.3D * worldArmor.getConfig().survivorArmor, within(1.0E-6D));
    platform.world().set(0, 60, 0, "air");
    assertThat(worldArmor.survivorTarget(player)).isCloseTo(survivor, within(1.0E-6D));
  }

  @Test
  void survivorHoldsOnlyForItsHoldTime() {
    assertThat(Survivor.target(4D, 2D, 0L, 3D, 7000L)).isEqualTo(7D);
    assertThat(Survivor.target(0D, 5D, 7000L, 3D, 7000L)).isEqualTo(5D);
    assertThat(Survivor.target(0D, 5D, 7001L, 3D, 7000L)).isZero();
  }

  @Test
  void worldArmorAddsNothingWithoutSurvivor() {
    platform.items().hardness("stone", 1.5F, 6F);
    platform.world().set(0, 60, 0, "stone");
    FakePlayer plain = platform.player("Plain", 0.5D, 61D, 0.5D);
    AdaptPlayer plainProfile = adapt.join(plain);
    masterwork(plainProfile);
    DiscoveryArmor worldArmor = learn(profile, DiscoveryArmor.class, 3);
    learn(plainProfile, DiscoveryArmor.class, 3);

    worldArmor.onTick();
    platform.scheduler().advance(1);

    assertThat(armor(player)).isPositive().isCloseTo(armor(plain), within(1.0E-6D));
  }

  private void gainExperience(PlayerSkillLine... lines) {
    adapt.post(new PlayerExpChangeEvent(player, 3));
    platform.scheduler().advance(2);
    for (PlayerSkillLine line : lines) {
      line.flushXpPool(null);
    }
  }

  private Mastery mastery(Id id) {
    return discovery.getMasteries().stream().filter((Mastery mastery) -> mastery.id().equals(id)).findFirst().orElseThrow();
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), discovery, Masteries.group(discovery, mastery)))
        .isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void masterwork(AdaptPlayer learner) {
    PlayerSkillLine line = learner.getData().getSkillLine("discovery");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(learner.getData(), discovery)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    return learn(profile, type, level);
  }

  private <A extends Adaptation<?>> A learn(AdaptPlayer learner, Class<A> type, int level) {
    A adaptation = discovery.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    learner.getData().getSkillLine("discovery").setAdaptation(adaptation, level);
    return adaptation;
  }

  private static double armor(FakePlayer target) {
    return target.attributeValue(Attributes.ARMOR) - target.attributeBase(Attributes.ARMOR);
  }

  private FakeLiving zombie() {
    FakeLiving zombie = platform.world().add(new FakeLiving(ZOMBIE, new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }
}
