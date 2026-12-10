package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AxeMasterworkRuntimeTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Reaver", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_axe", 250));
    adapt = TestAdapt.start(platform, List.of(SkillAxes.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aCriticalHitAddsOneSunderStackWithoutMasterwork() {
    AxeSunder sunder = learn(AxeSunder.class, 1);
    FakeLiving zombie = zombie(0.5D, 2.5D);

    hit(zombie, 6D, true);
    platform.scheduler().advance(2);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isCloseTo(10D - sunder.getShredPerStack(1), within(1.0E-9D));
  }

  @Test
  void aMasterworkedCriticalHitAddsEverySunderStackAtOnce() {
    masterwork();
    AxeSunder sunder = learn(AxeSunder.class, 1);
    FakeLiving zombie = zombie(0.5D, 2.5D);

    hit(zombie, 6D, true);
    platform.scheduler().advance(2);

    int level = sunder.getActiveLevel(player);
    double full = sunder.getMaxStacks(level) * sunder.getShredPerStack(level);
    assertThat(zombie.attributeValue(Attributes.ARMOR)).isCloseTo(10D - full, within(1.0E-9D));
  }

  @Test
  void aMasterworkedCleaveShredsEveryCreatureInTheArc() {
    masterwork();
    learn(AxeCleave.class, 1);
    AxeSunder sunder = learn(AxeSunder.class, 1);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving bystander = zombie(1.0D, 3.0D);

    hit(primary, 10D, false);
    platform.scheduler().advance(4);

    assertThat(bystander.damageTaken()).isGreaterThan(0D);
    assertThat(bystander.attributeValue(Attributes.ARMOR))
        .isCloseTo(10D - sunder.getShredPerStack(sunder.getActiveLevel(player)), within(1.0E-9D));
  }

  @Test
  void aCleaveLeavesBystanderArmorAloneWithoutMasterwork() {
    learn(AxeCleave.class, 1);
    learn(AxeSunder.class, 1);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving bystander = zombie(1.0D, 3.0D);

    hit(primary, 10D, false);
    platform.scheduler().advance(4);

    assertThat(bystander.damageTaken()).isGreaterThan(0D);
    assertThat(bystander.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }

  @Test
  void theThirdMasterworkedAxeHitOnOneTargetLaunchesIt() {
    masterwork();
    FakeLiving target = zombie(0.5D, 2.5D);

    hit(target, 2D, false);
    hit(target, 2D, false);
    hit(target, 2D, false);
    platform.scheduler().advance(2);

    assertThat(target.velocity().y()).isGreaterThan(0.4D);
  }

  @Test
  void twoAxeHitsAreNotAHeavyBlow() {
    masterwork();
    FakeLiving target = zombie(0.5D, 2.5D);

    hit(target, 2D, false);
    hit(target, 2D, false);
    platform.scheduler().advance(2);

    assertThat(target.velocity().y()).isZero();
  }

  @Test
  void aHitOnAnotherTargetRestartsTheChain() {
    masterwork();
    FakeLiving first = zombie(0.5D, 2.5D);
    FakeLiving second = zombie(2.5D, 0.5D);

    hit(first, 2D, false);
    hit(first, 2D, false);
    hit(second, 2D, false);
    hit(first, 2D, false);
    platform.scheduler().advance(2);

    assertThat(first.velocity().y()).isZero();
  }

  @Test
  void aHeavyBlowDoublesTheCleaveArc() {
    masterwork();
    learn(AxeCleave.class, 1);
    FakeLiving target = zombie(0.5D, 2.5D);
    FakeLiving wide = zombie(1.8D, 2.0D);
    hit(target, 10D, false);
    hit(target, 10D, false);
    platform.scheduler().advance(4);
    double before = wide.damageTaken();

    hit(target, 10D, false);
    platform.scheduler().advance(4);

    assertThat(before).isZero();
    assertThat(wide.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void aHeavyBlowPushesItsTargetAwayFromThePlayer() throws ReflectiveOperationException {
    masterwork();
    FakeLiving target = zombie(2.5D, 0.5D);

    hit(target, 2D, false);
    hit(target, 2D, false);
    hit(target, 2D, false);
    platform.scheduler().advance(2);

    double push = axesConfig("masterworkLaunchPush").getDouble(registry.getSkill("axes").getConfig());
    assertThat(target.velocity().x()).isCloseTo(push, within(1.0E-9D));
    assertThat(target.velocity().z()).isCloseTo(0D, within(1.0E-9D));
  }

  @Test
  void theChainStartsOverAfterAHeavyBlow() {
    masterwork();
    FakeLiving target = zombie(0.5D, 2.5D);
    hit(target, 2D, false);
    hit(target, 2D, false);
    hit(target, 2D, false);
    platform.scheduler().advance(2);
    assertThat(target.velocity().y()).isGreaterThan(0.4D);
    target.setVelocity(Vec3.ZERO);

    hit(target, 2D, false);
    hit(target, 2D, false);
    platform.scheduler().advance(2);
    assertThat(target.velocity().y()).isZero();

    hit(target, 2D, false);
    platform.scheduler().advance(2);
    assertThat(target.velocity().y()).isGreaterThan(0.4D);
  }

  @Test
  void aSwingAfterTheHeavyBlowCleavesOnlyTheNormalArc() {
    masterwork();
    learn(AxeCleave.class, 1);
    FakeLiving target = zombie(0.5D, 2.5D);
    FakeLiving wide = zombie(1.8D, 2.0D);
    hit(target, 10D, false);
    hit(target, 10D, false);
    hit(target, 10D, false);
    platform.scheduler().advance(4);
    double afterBlow = wide.damageTaken();

    hit(target, 10D, false);
    platform.scheduler().advance(4);

    assertThat(afterBlow).isGreaterThan(0D);
    assertThat(wide.damageTaken()).isEqualTo(afterBlow);
  }

  @Test
  void aHitAfterTheChainWindowStartsANewChain() throws ReflectiveOperationException, InterruptedException {
    masterwork();
    FakeLiving target = zombie(0.5D, 2.5D);
    hit(target, 2D, false);
    hit(target, 2D, false);
    axesConfig("masterworkChainMillis").setLong(registry.getSkill("axes").getConfig(), 1L);
    Thread.sleep(5L);

    hit(target, 2D, false);
    platform.scheduler().advance(2);

    assertThat(target.velocity().y()).isZero();
  }

  @Test
  void hitsWithAnotherWeaponBuildNoHeavyBlow() {
    masterwork();
    player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving target = zombie(0.5D, 2.5D);

    hit(target, 2D, false);
    hit(target, 2D, false);
    hit(target, 2D, false);
    platform.scheduler().advance(2);

    assertThat(target.velocity().y()).isZero();
  }

  @Test
  void threeAxeHitsLaunchNothingWithoutMasterwork() {
    FakeLiving target = zombie(0.5D, 2.5D);

    hit(target, 2D, false);
    hit(target, 2D, false);
    hit(target, 2D, false);
    platform.scheduler().advance(2);

    assertThat(target.velocity().y()).isZero();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("axes");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), registry.getSkill("axes")))
        .isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = registry.getSkill("axes").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("axes").setAdaptation(adaptation, level);
    return adaptation;
  }

  /** A field of the Axes config, whose type this package cannot name. */
  private Field axesConfig(String name) throws ReflectiveOperationException {
    Field field = registry.getSkill("axes").getConfig().getClass().getDeclaredField(name);
    field.setAccessible(true);
    return field;
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    return zombie;
  }

  private void hit(FakeLiving target, double damage, boolean critical) {
    adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, critical, FinalDamage.IDENTITY));
  }
}
