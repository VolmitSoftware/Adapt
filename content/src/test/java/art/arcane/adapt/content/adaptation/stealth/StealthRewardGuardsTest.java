package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth rewards and effects follow the same victim and protection rules as the rest of the skill. */
class StealthRewardGuardsTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Shade", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void smokeDoesNotBlindAPlayerWherePvpIsDenied() {
    StealthSmokePellet pellet = learn(StealthSmokePellet.class, 1);
    FakePlayer bystander = platform.player("Bystander", 1.5D, 61D, 0.5D);
    StealthSmoke smoke = new StealthSmoke(pellet, (PlayerRef cause, Loc center, double radius, int left) -> {
    });
    Protector noPvp = new NoPvp();
    AdaptApi.protection().register(noPvp);
    try {
      smoke.release(player, new Loc(world, 1D, 61D, 0.5D), 3D, 2);
      platform.scheduler().advance(3);
    } finally {
      AdaptApi.protection().unregister(noPvp);
      smoke.close();
    }

    assertThat(bystander.effect(BLINDNESS)).isNull();
    assertThat(player.effect(BLINDNESS)).as("the thrower's own cloud").isNotNull();
  }

  @Test
  void smokeBlindsAPlayerWherePvpIsAllowed() {
    StealthSmokePellet pellet = learn(StealthSmokePellet.class, 1);
    FakePlayer bystander = platform.player("Bystander", 1.5D, 61D, 0.5D);
    StealthSmoke smoke = new StealthSmoke(pellet, (PlayerRef cause, Loc center, double radius, int left) -> {
    });
    try {
      smoke.release(player, new Loc(world, 1D, 61D, 0.5D), 3D, 2);
      platform.scheduler().advance(3);
    } finally {
      smoke.close();
    }

    assertThat(bystander.effect(BLINDNESS)).isNotNull();
  }

  @Test
  void backstabsOnAnArmorStandPayNoXp() {
    StealthCore core = learn(StealthCore.class, 3);
    FakeLiving stand = world.add(new FakeLiving(Id.minecraft("armor_stand"), new Loc(world, 2.5D, 61D, 0.5D)));
    stand.trait(EntityTrait.ARMOR_STAND);
    stand.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    player.setInvisible(true);

    for (int hit = 0; hit < 10; hit++) {
      strike(stand, 5D);
    }

    assertThat(XpPaid.by(profile, core)).isZero();
  }

  @Test
  void backstabXpOnOneMobStopsAtItsHealth() {
    StealthCore core = learn(StealthCore.class, 3);
    TestMob mob = mob("zombie");
    player.setInvisible(true);

    for (int hit = 0; hit < 4; hit++) {
      strike(mob, 5D);
    }
    double paid = XpPaid.by(profile, core);
    for (int hit = 0; hit < 6; hit++) {
      strike(mob, 5D);
    }

    assertThat(paid).isPositive();
    assertThat(XpPaid.by(profile, core)).isEqualTo(paid);
  }

  @Test
  void togglingSneakDoesNotPayMeldXpOnEveryMeld() {
    learn(StealthCore.class, 1);
    StealthShadowmeld meld = learn(StealthShadowmeld.class, 4);
    meld.getConfig().meldDelayEndMillis = 0L;
    player.setInvisible(true);

    meldOnce();
    double firstMeld = XpPaid.by(profile, meld);
    for (int toggle = 0; toggle < 4; toggle++) {
      meldOnce();
    }

    assertThat(firstMeld).isPositive();
    assertThat(XpPaid.by(profile, meld)).isEqualTo(firstMeld);
  }

  @Test
  void umbralRecoveryPaysNothingForASpawnerMob() {
    StealthUmbralRecovery recovery = learn(StealthUmbralRecovery.class, 1);
    TestMob mob = mob("zombie");
    MobOrigin.record(mob, CreatureSpawnEvent.Reason.SPAWNER);
    player.setSneaking(true);
    player.setFoodLevel(10);

    kill(mob);

    assertThat(player.foodLevel()).isEqualTo(10);
    assertThat(XpPaid.by(profile, recovery)).isZero();
  }

  @Test
  void umbralRecoveryRefundsHungerForANaturalMob() {
    learn(StealthUmbralRecovery.class, 1);
    player.setSneaking(true);
    player.setFoodLevel(10);

    kill(mob("zombie"));

    assertThat(player.foodLevel()).isGreaterThan(10);
  }

  @Test
  void cutpurseDoesNotRobASpawnerMob() {
    learn(StealthCore.class, 1);
    StealthCutpurse cutpurse = learn(StealthCutpurse.class, 4);
    cutpurse.getConfig().stealChanceBase = 1D;
    cutpurse.getConfig().stealChanceMax = 1D;
    TestMob mob = mob("vindicator");
    mob.setAttributeBase(Attributes.MAX_HEALTH, 500D);
    platform.host().animals().setLoot(mob, List.of(FakeItem.of("emerald")));
    MobOrigin.record(mob, CreatureSpawnEvent.Reason.SPAWNER);
    player.setInvisible(true);

    strike(mob, 1D);
    platform.scheduler().advance(2);

    assertThat(player.inventory().contains(Id.minecraft("emerald"), 1)).isFalse();
  }

  @Test
  void cutpurseRobsANaturalMob() {
    learn(StealthCore.class, 1);
    StealthCutpurse cutpurse = learn(StealthCutpurse.class, 4);
    cutpurse.getConfig().stealChanceBase = 1D;
    cutpurse.getConfig().stealChanceMax = 1D;
    TestMob mob = mob("vindicator");
    mob.setAttributeBase(Attributes.MAX_HEALTH, 500D);
    platform.host().animals().setLoot(mob, List.of(FakeItem.of("emerald")));
    player.setInvisible(true);

    strike(mob, 1D);
    platform.scheduler().advance(2);

    assertThat(player.inventory().contains(Id.minecraft("emerald"), 1)).isTrue();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = adapt.core().getAdaptServer().getSkillRegistry().getSkill("stealth");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("stealth").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private void meldOnce() {
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.awaitTicks(() -> StealthShadowmeld.isMelded(player), 5_000L);
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
    adapt.awaitTicks(() -> !StealthShadowmeld.isMelded(player), 5_000L);
  }

  private TestMob mob(String type) {
    TestMob mob = world.add(new TestMob(Id.minecraft(type), new Loc(world, 2.5D, 61D, 0.5D)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    return mob;
  }

  private EntityDamageByEntityEvent strike(LivingRef target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private void kill(LivingRef victim) {
    adapt.post(new EntityDeathEvent(victim, player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0));
    platform.scheduler().advance(2);
  }

  /** A region where players may not hurt each other. */
  private static final class NoPvp implements Protector {
    @Override
    public String name() {
      return "no-pvp";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVP;
    }
  }

  private static final class TestMob extends FakeLiving implements MobRef {
    private LivingRef target;
    private boolean aware = true;

    private TestMob(Id type, Loc location) {
      super(type, location);
    }

    @Override
    public LivingRef target() {
      return target;
    }

    @Override
    public void setTarget(LivingRef target) {
      this.target = target;
    }

    @Override
    public boolean isAware() {
      return aware;
    }

    @Override
    public void setAware(boolean aware) {
      this.aware = aware;
    }

    @Override
    public boolean pathTo(Loc destination, double speed) {
      return false;
    }

    @Override
    public boolean hasPath() {
      return false;
    }

    @Override
    public void stopPathing() {
    }

    @Override
    public void lookAt(Loc target) {
    }

    @Override
    public boolean rangedAttack(LivingRef target) {
      return false;
    }

    @Override
    public boolean isPlayerCreated() {
      return false;
    }

    @Override
    public void setPlayerCreated(boolean created) {
    }

    @Override
    public int weatheringStage() {
      return 0;
    }

    @Override
    public boolean isWaxed() {
      return false;
    }

    @Override
    public void setWeathering(int stage, boolean waxed) {
    }

    @Override
    public CopperGolemState copperGolemState() {
      return null;
    }

    @Override
    public void setCopperGolemState(CopperGolemState state) {
    }

    @Override
    public void setBurnsInDaylight(boolean burns) {
    }

    @Override
    public MobGoalsRef goals() {
      return null;
    }
  }
}
