package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AxeMasterworkRuntimeTest {
  private static final Id IRON_AXE = Id.minecraft("iron_axe");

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
  void aMasterworkedKillByTheThrownAxeClearsTheThrowCooldown() {
    masterwork();
    learnMax(AxeThrowingAxe.class);
    ProjectileRef axe = throwAxe();
    assertThat(player.cooldownTicks(IRON_AXE)).isPositive();
    Mortal zombie = world.add(new Mortal(new Loc(world, 0.5D, 61D, 4.5D)));

    adapt.post(new ProjectileHitEvent(axe, zombie, null, null));
    platform.scheduler().advance(4);

    assertThat(zombie.isDead()).isTrue();
    assertThat(player.cooldownTicks(IRON_AXE)).isZero();
  }

  @Test
  void aMasterworkedKillOnTheAxesWayBackClearsTheThrowCooldown() {
    masterwork();
    learnMax(AxeThrowingAxe.class);
    ProjectileRef axe = throwAxe();
    Mortal zombie = world.add(new Mortal(new Loc(world, 0.5D, 61D, 4.5D)));
    world.set(0, 61, 9, "stone");
    axe.teleport(new Loc(world, 0.5D, 62D, 8.5D), null);

    adapt.post(new ProjectileHitEvent(axe, null, world.blockAt(0, 61, 9), null));
    platform.scheduler().advance(4);

    assertThat(zombie.isDead()).isTrue();
    assertThat(player.cooldownTicks(IRON_AXE)).isZero();
  }

  @Test
  void aThrownKillKeepsTheCooldownWithoutMasterwork() {
    learnMax(AxeThrowingAxe.class);
    ProjectileRef axe = throwAxe();
    Mortal zombie = world.add(new Mortal(new Loc(world, 0.5D, 61D, 4.5D)));

    adapt.post(new ProjectileHitEvent(axe, zombie, null, null));
    platform.scheduler().advance(4);

    assertThat(zombie.isDead()).isTrue();
    assertThat(player.cooldownTicks(IRON_AXE)).isPositive();
  }

  private ProjectileRef throwAxe() {
    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.empty(),
        null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    for (EntityRef entity : world.entities()) {
      if (entity instanceof ProjectileRef ball && ball.isValid() && player.uuid().equals(ball.shooterId())) {
        return ball;
      }
    }
    throw new AssertionError("no axe was thrown");
  }

  private <A extends Adaptation<?>> void learnMax(Class<A> type) {
    A adaptation = learn(type, 1);
    learn(type, adaptation.getMaxLevel());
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

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    return zombie;
  }

  /** A one-health zombie that reports its damage and death the way the server does. */
  private final class Mortal extends FakeLiving {
    private Mortal(Loc at) {
      super(Id.minecraft("zombie"), at);
      trait(EntityTrait.MONSTER);
      trait(EntityTrait.ENEMY);
      setHealth(1D);
    }

    @Override
    public void damage(double amount, EntityRef source) {
      adapt.post(new EntityDamageByEntityEvent(this, source, source, DamageCause.ENTITY_ATTACK,
          Id.minecraft("player_attack"), amount, false, FinalDamage.IDENTITY));
      super.damage(amount, source);
      if (isDead()) {
        adapt.post(new EntityDeathEvent(this, player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0));
      }
    }
  }

  private void hit(FakeLiving target, double damage, boolean critical) {
    adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, critical, FinalDamage.IDENTITY));
  }
}
