package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise.ServantTestMob;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TamingMasterworkTest {
  private static final Id PLAYER_ATTACK = Id.minecraft("player_attack");
  private static final Id STRENGTH = Id.minecraft("strength");

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private TestPlatform platform;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Tamer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedCommandGathersEveryPetWithinThirtyTwoBlocksAndLeapsThem() throws Exception {
    TamingAlphasCommand command = learn(TamingAlphasCommand.class);

    TamePackCommand.Tuning tuning = tuning(command, true);

    assertThat(tuning.range()).isEqualTo(32D);
    assertThat(tuning.petLimit()).isEqualTo(TamePackCommand.everyPet());
    assertThat(tuning.leap()).isEqualTo(0.9D);
  }

  @Test
  void aCommandKeepsItsRangeAndDoesNotLeapWithoutMasterwork() throws Exception {
    TamingAlphasCommand command = learn(TamingAlphasCommand.class);

    TamePackCommand.Tuning tuning = tuning(command, false);

    assertThat(tuning.range()).isLessThan(32D);
    assertThat(tuning.leap()).isZero();
  }

  @Test
  void ownersHitOnTheirPetLandsOnceMasterworked() {
    masterwork();
    FakeLiving wolf = pet();

    EntityDamageByEntityEvent hit = adapt.post(hit(wolf));

    assertThat(hit.isCancelled()).isFalse();
  }

  @Test
  void aMasterworkedCommandSendsEveryPetWithinThirtyTwoBlocksLeapingAtTheMark() {
    learn(TamingAlphasCommand.class);
    masterwork();
    FakeLiving mark = mark();
    ServantTestMob near = wolf(25.5D);
    ServantTestMob far = wolf(40.5D);

    command(mark);

    assertThat(near.target()).isSameAs(mark);
    assertThat(near.velocity().x()).isNegative();
    assertThat(far.target()).isNull();
  }

  @Test
  void anUnmasterworkedCommandLeavesPetsPastItsRangeAndDoesNotLeap() {
    learn(TamingAlphasCommand.class);
    FakeLiving mark = mark();
    ServantTestMob close = wolf(6.5D);
    ServantTestMob outside = wolf(25.5D);

    command(mark);

    assertThat(close.target()).isSameAs(mark);
    assertThat(close.velocity()).isEqualTo(new Vec3(0D, 0D, 0D));
    assertThat(outside.target()).isNull();
  }

  @Test
  void aMasterworkedCommandHoldsBattleBondOnThePackForTheCommandsLength() throws Exception {
    TamingAlphasCommand command = learn(TamingAlphasCommand.class);
    learn(TamingBattleBond.class);
    masterwork();
    ServantTestMob pet = wolf(25.5D);

    command(mark());

    assertThat(pet.effect(STRENGTH).durationTicks()).isEqualTo(focusTicks(command));
  }

  @Test
  void aCommandHoldsNoBattleBondWithoutMasterwork() {
    learn(TamingAlphasCommand.class);
    learn(TamingBattleBond.class);
    ServantTestMob pet = wolf(6.5D);

    command(mark());

    assertThat(pet.hasEffect(STRENGTH)).isFalse();
  }

  private FakeLiving mark() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 3.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return platform.world().add(zombie);
  }

  private ServantTestMob wolf(double x) {
    ServantTestMob wolf = platform.world().add(new ServantTestMob(Id.minecraft("wolf"), new Loc(platform.world(), x, 61D, 0.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(player.uuid());
    return wolf;
  }

  /** The owner sneak-hits {@code mark} with a stack of bones in hand, then the pets act on the next tick. */
  private void command(FakeLiving mark) {
    player.setSneaking(true);
    player.holding(platform.host().items().create(Id.minecraft("bone")).copyWithAmount(4));
    adapt.post(new EntityDamageByEntityEvent(mark, player, player, DamageCause.ENTITY_ATTACK, PLAYER_ATTACK, 2D, false, null));
    platform.scheduler().advance(2);
  }

  private int focusTicks(TamingAlphasCommand command) throws Exception {
    Method ticks = TamingAlphasCommand.class.getDeclaredMethod("getFocusTicks", int.class);
    ticks.setAccessible(true);
    return (int) ticks.invoke(command, command.getActiveLevel(player));
  }

  private static TamePackCommand.Tuning tuning(TamingAlphasCommand command, boolean masterwork) throws Exception {
    Method tuning = TamingAlphasCommand.class.getDeclaredMethod("tuning", int.class, boolean.class);
    tuning.setAccessible(true);
    return (TamePackCommand.Tuning) tuning.invoke(command, command.getMaxLevel(), masterwork);
  }

  @Test
  void wildEmpathyAlwaysPacifiesOnceMasterworked() {
    TamingWildEmpathy empathy = learn(TamingWildEmpathy.class);
    noAngerResistance(empathy);
    masterwork();

    EntityTargetEvent target = adapt.post(new EntityTargetEvent(wildWolf(), player, EntityTargetEvent.Reason.UNKNOWN));

    assertThat(target.isCancelled()).isTrue();
  }

  @Test
  void wildEmpathyKeepsItsChanceWithoutMasterwork() {
    TamingWildEmpathy empathy = learn(TamingWildEmpathy.class);
    noAngerResistance(empathy);

    EntityTargetEvent target = adapt.post(new EntityTargetEvent(wildWolf(), player, EntityTargetEvent.Reason.UNKNOWN));

    assertThat(target.isCancelled()).isFalse();
  }

  private static void noAngerResistance(TamingWildEmpathy empathy) {
    empathy.getConfig().angerResistanceBase = 0D;
    empathy.getConfig().angerResistanceFactor = 0D;
    empathy.getConfig().maxAngerResistance = 0D;
  }

  private void masterwork() {
    PlayerProfile owner = AdaptApi.players().require(player);
    owner.skill(SkillTaming.ID).setLevel(100);
    owner.masterwork(SkillTaming.ID);
    assertThat(AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("taming"))
        .isInstanceOfSatisfying(SkillTaming.class, (SkillTaming skill) -> assertThat(skill.masterworked(player)).isTrue());
  }

  private FakeLiving pet() {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), 1.5D, 61D, 0.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(player.uuid());
    return wolf;
  }

  private FakeLiving wildWolf() {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), 1.5D, 61D, 0.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    return wolf;
  }

  private EntityDamageByEntityEvent hit(FakeLiving victim) {
    return new EntityDamageByEntityEvent(victim, player, player, DamageCause.ENTITY_ATTACK, PLAYER_ATTACK, 2D, false, null);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("taming");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("taming").setAdaptation(adaptation, adaptation.getMaxLevel());
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
