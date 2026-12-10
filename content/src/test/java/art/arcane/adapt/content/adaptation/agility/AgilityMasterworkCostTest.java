package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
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

/** Agility masterwork costs and their accompanying effects. */
class AgilityMasterworkCostTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer plain;
  private FakePlayer master;
  private AdaptPlayer plainProfile;
  private AdaptPlayer masterProfile;
  private Skill<?> agility;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    plain = platform.player("Plain", 0.5D, 64D, 0.5D);
    master = platform.player("Master", 20.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    plainProfile = adapt.join(plain);
    masterProfile = adapt.join(master);
    agility = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("agility");
    for (FakePlayer player : List.of(plain, master)) {
      player.setFoodLevel(20);
      player.setSaturation(0F);
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedRollSpendsFiveFoodAndPreventsMoreDamage() {
    learnMax(AgilityRollLanding.class);
    masterwork();

    EntityDamageEvent plainFall = roll(plain, 0L, 9D);
    EntityDamageEvent masterFall = roll(master, 0L, 9D);

    assertThat(20 - plain.foodLevel()).isEqualTo(4);
    assertThat(20 - master.foodLevel()).isEqualTo(5);
    assertThat(plainFall.damage()).isCloseTo(3.15D, within(1.0E-9D));
    assertThat(masterFall.damage()).isCloseTo(2.376D, within(1.0E-9D));
  }

  @Test
  void aMasterworkedRollBelowMaxPaysTheRateForTheBoughtLevel() {
    AgilityRollLanding landing = learnMax(AgilityRollLanding.class);
    masterProfile.getData().getSkillLine("agility").setAdaptation(landing, 4);
    masterwork();

    assertThat(landing.getLevel(master)).isEqualTo(4);
    assertThat(landing.getActiveLevel(master)).isEqualTo(5);
    EntityDamageEvent masterFall = roll(master, 0L, 9D);

    assertThat(20 - master.foodLevel()).isEqualTo(5);
    assertThat(masterFall.damage()).isCloseTo(3.15D, within(1.0E-9D));
  }

  @Test
  void aMasterworkedRollStaysArmedTwiceAsLong() {
    learnMax(AgilityRollLanding.class);
    masterwork();

    EntityDamageEvent plainFall = roll(plain, 1000L);
    EntityDamageEvent masterFall = roll(master, 1000L);

    assertThat(plainFall.damage()).isEqualTo(10D);
    assertThat(plain.foodLevel()).isEqualTo(20);
    assertThat(masterFall.damage()).isLessThan(10D);
  }

  @Test
  void aMasterworkedSlideSpendsTheSameHungerAsAMaxLevelSlide() {
    learnMax(AgilitySlipstreamSlide.class);
    masterwork();

    slide(plain);
    slide(master);

    assertThat(20 - plain.foodLevel()).isPositive();
    assertThat(master.foodLevel()).isEqualTo(plain.foodLevel());
  }

  @Test
  void aMasterworkedSlideIsRefusedAtZeroFood() {
    learnMax(AgilitySlipstreamSlide.class);
    masterwork();
    master.setFoodLevel(0);

    slide(master);

    assertThat(master.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Too hungry"));
  }

  @Test
  void aMasterworkedRollStillReadiesTheNextSlide() {
    learnMax(AgilitySlipstreamSlide.class);
    learnMax(AgilityRollLanding.class);
    masterwork();
    slide(master);
    int afterFirst = master.foodLevel();

    roll(master, 0L);
    int afterRoll = master.foodLevel();
    master.setSwimming(false);
    slide(master);

    assertThat(afterFirst).isLessThan(20);
    assertThat(master.foodLevel()).isLessThan(afterRoll);
  }

  @Test
  void aMasterworkedDashSpendsTheSameHungerAsAMaxLevelDash() {
    learnMax(AgilityAirDash.class);
    masterwork();

    dash(plain, true);
    dash(master, true);

    assertThat(20 - plain.foodLevel()).isPositive();
    assertThat(master.foodLevel()).isEqualTo(plain.foodLevel());
  }

  @Test
  void aMasterworkedDashIsRefusedAtZeroFood() {
    learnMax(AgilityAirDash.class);
    masterwork();
    master.setFoodLevel(0);

    dash(master, true);

    assertThat(master.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(master.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Too hungry"));
  }

  @Test
  void aMasterworkedDashStillArmsFromAJumpWithoutSprinting() {
    learnMax(AgilityAirDash.class);
    masterwork();

    dash(plain, false);
    dash(master, false);

    assertThat(plain.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(master.velocity()).isNotEqualTo(Vec3.ZERO);
  }

  private EntityDamageEvent roll(FakePlayer player, long waitMillis) {
    return roll(player, waitMillis, 10D);
  }

  private EntityDamageEvent roll(FakePlayer player, long waitMillis, double damage) {
    player.setOnGround(false);
    player.setFallDistance(12F);
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    if (waitMillis > 0L) {
      try {
        Thread.sleep(waitMillis);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError(e);
      }
    }
    EntityDamageEvent fall = adapt.post(new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), damage,
        FinalDamage.IDENTITY));
    player.setSneaking(false);
    player.setFallDistance(0F);
    player.setOnGround(true);
    return fall;
  }

  private void slide(FakePlayer player) {
    player.setSprinting(true);
    player.setOnGround(true);
    move(player);
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));
  }

  private void dash(FakePlayer player, boolean sprinting) {
    player.setSprinting(sprinting);
    player.setOnGround(true);
    move(player);
    player.setOnGround(false);
    move(player);
    player.setVelocity(Vec3.ZERO);
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.empty(), null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void move(FakePlayer player) {
    Loc at = player.location();
    adapt.post(new PlayerMoveEvent(player, at, at));
  }

  private <A extends Adaptation<?>> A learnMax(Class<A> type) {
    A adaptation = agility.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    for (AdaptPlayer profile : List.of(plainProfile, masterProfile)) {
      profile.getData().getSkillLine("agility").setAdaptation(adaptation, adaptation.getMaxLevel());
    }
    return adaptation;
  }

  private void masterwork() {
    PlayerSkillLine line = masterProfile.getData().getSkillLine("agility");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(masterProfile.getData(), agility)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
