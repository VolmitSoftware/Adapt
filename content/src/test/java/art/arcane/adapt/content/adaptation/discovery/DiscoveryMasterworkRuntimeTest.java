package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

class DiscoveryMasterworkRuntimeTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Explorer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void masterworkedFieldNotesCutTheBankedBonusOffHitsFromThatSpecies() {
    masterwork();
    learn(DiscoveryFieldNotes.class, 5);
    SpeciesNotes.record(PlayerApi.profile(profile), ZOMBIE, 1D, 10D);

    EntityDamageByEntityEvent hit = hitBy(zombie(), 5D);

    assertThat(hit.damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void fieldNotesLeaveHitsTakenAloneWithoutMasterwork() {
    learn(DiscoveryFieldNotes.class, 5);
    SpeciesNotes.record(PlayerApi.profile(profile), ZOMBIE, 1D, 10D);

    EntityDamageByEntityEvent hit = hitBy(zombie(), 5D);

    assertThat(hit.damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void masterworkedWorldArmorActsAtTheRaisedLevel() {
    platform.items().hardness("stone", 1.5F, 6F);
    platform.world().set(0, 60, 0, "stone");
    FakePlayer plain = platform.player("Plain", 0.5D, 61D, 0.5D);
    AdaptPlayer plainProfile = adapt.join(plain);
    DiscoveryArmor worldArmor = learn(profile, DiscoveryArmor.class, 3);
    learn(plainProfile, DiscoveryArmor.class, 3);
    masterwork();

    worldArmor.onTick();
    platform.scheduler().advance(1);

    double raised = armor(player);
    double learned = armor(plain);
    assertThat(learned).isPositive();
    assertThat(raised).isGreaterThan(learned);
  }

  @Test
  void masterworkedUnityFeedsTheLowestSkill() {
    masterwork();
    learn(DiscoveryUnity.class, 3);
    PlayerSkillLine stealth = profile.getData().getSkillLine("stealth");
    double before = stealth.getXp();

    adapt.post(new PlayerExpChangeEvent(player, 3));
    platform.scheduler().advance(2);
    stealth.flushXpPool(null);

    assertThat(stealth.getXp()).isGreaterThan(before);
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("discovery");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), registry.getSkill("discovery")))
        .isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    return learn(profile, type, level);
  }

  private <A extends Adaptation<?>> A learn(AdaptPlayer learner, Class<A> type, int level) {
    A adaptation = registry.getSkill("discovery").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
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

  private EntityDamageByEntityEvent hitBy(FakeLiving attacker, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
