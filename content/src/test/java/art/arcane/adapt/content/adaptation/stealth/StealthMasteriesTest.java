package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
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

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class StealthMasteriesTest {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final long MELD_DELAY = 2_000L;

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> stealth;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Shade", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    profile = adapt.join(player);
    stealth = adapt.core().getAdaptServer().getSkillRegistry().getSkill("stealth");
    PlayerSkillLine line = profile.getData().getSkillLine("stealth");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), stealth)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void stealthDeclaresThreeMasteriesOverElevenAdaptationsAndACapstone() {
    assertThat(stealth.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Nightcloak.ID, SecondSelf.ID, KnifeWork.ID);
    assertThat(stealth.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(stealth, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> stealth.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(stealth.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(11);
    assertThat(Masteries.perk(stealth, Masteries.group(stealth, KnifeWork.ID))).contains("hides you 2s");
    assertThat(Masteries.capstoneText(stealth)).contains("Keep 2 decoys");
  }

  @Test
  void nightcloakBringsInvisibilityBackFasterAfterAnAttack() {
    buy(Nightcloak.ID);

    assertThat(remeldAfterAttack()).isLessThan(MELD_DELAY);
  }

  @Test
  void withoutNightcloakInvisibilityReturnsAtItsUsualPaceAfterAnAttack() {
    assertThat(remeldAfterAttack()).isGreaterThanOrEqualTo(MELD_DELAY);
  }

  @Test
  void secondSelfLeavesTheDecoyWhereASneakingPelletLands() {
    buy(SecondSelf.ID);
    StealthShadowDecoy decoys = pellets();

    throwPellet();

    EntityRef decoy = decoys.activeDecoyAnchor(player.uuid());
    assertThat(decoy).isNotNull();
    assertThat(decoy.location().distance(player.location())).isGreaterThan(20D);
  }

  @Test
  void secondSelfLeavesTheDecoyWhenTheSneakPressItselfThrowsThePellet() {
    buy(SecondSelf.ID);
    learn(StealthDecoySwap.class, 1);
    StealthShadowDecoy decoys = pellets();

    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(2);

    EntityRef decoy = decoys.activeDecoyAnchor(player.uuid());
    assertThat(decoy).isNotNull();
    assertThat(decoy.location().distance(player.location())).isGreaterThan(20D);
  }

  @Test
  void withoutSecondSelfAPelletLeavesNoDecoy() {
    StealthShadowDecoy decoys = pellets();

    throwPellet();

    assertThat(decoys.hasActiveDecoy(player.uuid())).isFalse();
  }

  @Test
  void knifeWorkHidesTheAssassinForTwoSecondsAndRefillsGhostArmorOnAKill() {
    buy(KnifeWork.ID);
    StealthGhostArmor armor = assassin();

    kill(victim(2D));

    EffectInstance hidden = player.effect(INVISIBILITY);
    assertThat(hidden).isNotNull();
    assertThat(hidden.durationTicks()).isEqualTo(40);
    assertThat(player.attributeValue(Attributes.ARMOR) - player.attributeBase(Attributes.ARMOR))
        .isCloseTo(armor.getMaxArmorPoints(armor.getLevelPercent(armor.getActiveLevel(player))), within(1.0E-9D));
  }

  @Test
  void knifeWorkWaitsForTheStrikeToKill() {
    buy(KnifeWork.ID);
    assassin();

    strike(victim(20D));

    assertThat(player.effect(INVISIBILITY)).isNull();
  }

  @Test
  void knifeWorkNeedsTheVictimToDieNotJustAFatalLookingStrike() {
    buy(KnifeWork.ID);
    StealthGhostArmor armor = assassin();

    strike(victim(2D));

    assertThat(player.effect(INVISIBILITY)).isNull();
    assertThat(player.attributeValue(Attributes.ARMOR) - player.attributeBase(Attributes.ARMOR))
        .isLessThan(armor.getMaxArmorPoints(armor.getLevelPercent(armor.getActiveLevel(player))));
  }

  @Test
  void theMasterworkCooldownResetWaitsForTheVictimToDie() throws Exception {
    assassin();

    strike(victim(2D));

    assertThat(assassinateCooldowns().isReady(player.uuid(), 60_000L)).isFalse();
  }

  @Test
  void aMasterworkKillResetsTheCooldown() throws Exception {
    assassin();

    kill(victim(2D));

    assertThat(assassinateCooldowns().isReady(player.uuid(), 60_000L)).isTrue();
  }

  @Test
  void withoutKnifeWorkAnAssassinateKillNeitherHidesNorRefills() {
    StealthGhostArmor armor = assassin();

    kill(victim(2D));

    assertThat(player.effect(INVISIBILITY)).isNull();
    assertThat(player.attributeValue(Attributes.ARMOR) - player.attributeBase(Attributes.ARMOR))
        .isLessThan(armor.getMaxArmorPoints(armor.getLevelPercent(armor.getActiveLevel(player))));
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndKeepsTwoDecoysStanding() {
    assertThat(Masteries.buyCapstone(profile.getData(), stealth)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    capstone();
    StealthShadowDecoy decoys = learn(StealthShadowDecoy.class, 1);

    EntityRef first = decoy(decoys, 4.5D);
    EntityRef second = decoy(decoys, -3.5D);

    assertThat(first.isValid()).isTrue();
    assertThat(second.isValid()).isTrue();

    decoy(decoys, 2.5D);

    assertThat(first.isValid()).isFalse();
    assertThat(second.isValid()).isTrue();
  }

  @Test
  void withoutTheCapstoneANewDecoyEndsTheLastOne() {
    StealthShadowDecoy decoys = learn(StealthShadowDecoy.class, 1);

    EntityRef first = decoy(decoys, 4.5D);
    EntityRef second = decoy(decoys, -3.5D);

    assertThat(first.isValid()).isFalse();
    assertThat(second.isValid()).isTrue();
  }

  @Test
  void theCapstoneSwapsToTheFirstDecoyAndThenTheSecond() throws InterruptedException {
    capstone();
    StealthShadowDecoy decoys = learn(StealthShadowDecoy.class, 1);
    StealthDecoySwap swap = learn(StealthDecoySwap.class, 1);
    swap.getConfig().cooldownBase = 0D;
    swap.getConfig().cooldownFactor = 0D;
    decoy(decoys, 4.5D);
    decoy(decoys, -3.5D);

    doubleSneak();
    adapt.awaitTicks(() -> player.location().x() > 4D, 2_000L);
    Thread.sleep(2_100L);
    doubleSneak();
    adapt.awaitTicks(() -> player.location().x() < -3D, 2_000L);

    assertThat(player.location().x()).isCloseTo(-3.5D, within(1.0E-9D));
  }

  @Test
  void withTheCapstoneASingleSneakTapCastsASecondDecoyWhileTheFirstStands() throws InterruptedException {
    capstone();
    StealthShadowDecoy decoys = tappedDecoys();
    tap();
    EntityRef first = decoys.activeDecoyAnchor(player.uuid());
    assertThat(first).isNotNull();
    player.moveTo(new Loc(world, 6.5D, 61D, 0.5D));
    Thread.sleep(1_500L);

    tap();
    adapt.awaitTicks(() -> decoys.activeDecoyAnchor(player.uuid()) != first, 2_000L);

    assertThat(first.isValid()).isTrue();
    assertThat(decoys.activeDecoyAnchor(player.uuid()).location().x()).isCloseTo(6.5D, within(1.0E-9D));
  }

  @Test
  void aDoubleSneakTapWhileADecoyStandsSwapsWithoutCastingAnother() throws InterruptedException {
    StealthShadowDecoy decoys = tappedDecoys();
    tap();
    EntityRef first = decoys.activeDecoyAnchor(player.uuid());
    assertThat(first).isNotNull();
    player.moveTo(new Loc(world, 6.5D, 61D, 0.5D));
    Thread.sleep(1_500L);

    tap();
    tap();
    adapt.awaitTicks(() -> player.location().x() < 1D, 2_000L);
    platform.scheduler().advance(20);

    assertThat(decoys.activeDecoyAnchor(player.uuid())).isSameAs(first);
  }

  private long remeldAfterAttack() {
    learn(StealthCore.class, 1);
    StealthShadowmeld meld = learn(StealthShadowmeld.class, 1);
    meld.getConfig().meldDelayStartMillis = MELD_DELAY;
    meld.getConfig().meldDelayEndMillis = MELD_DELAY;
    player.setInvisible(true);
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.awaitTicks(() -> StealthShadowmeld.isMelded(player), 5_000L);

    long attacked = System.currentTimeMillis();
    adapt.post(new EntityDamageByEntityEvent(victim(20D), player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
    adapt.awaitTicks(() -> !StealthShadowmeld.isMelded(player), 5_000L);
    adapt.awaitTicks(() -> StealthShadowmeld.isMelded(player), 5_000L);
    return System.currentTimeMillis() - attacked;
  }

  private StealthShadowDecoy pellets() {
    StealthShadowDecoy decoys = learn(StealthShadowDecoy.class, 1);
    learn(StealthSmokePellet.class, 1);
    FakeItem gunpowder = FakeItem.of("gunpowder");
    gunpowder.setAmount(8);
    player.holding(gunpowder);
    return decoys;
  }

  private void throwPellet() {
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(2);
  }

  private StealthGhostArmor assassin() {
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 1D);
    player.setSneaking(true);
    learn(StealthCore.class, 1);
    learn(StealthAssassinate.class, 1);
    return learn(StealthGhostArmor.class, 1);
  }

  /** A zombie with {@code health} of its 20 a block ahead, looking away from the player. */
  private FakeLiving victim(double health) {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 1.5D, 61D, 0.5D, -90F, 0F)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(health);
    return zombie;
  }

  private void strike(FakeLiving target) {
    adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 9D, false, FinalDamage.IDENTITY));
    platform.scheduler().advance(2);
  }

  /** A strike that kills: the victim dies in the same tick, as it does when the platform applies the damage. */
  private void kill(FakeLiving target) {
    adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 9D, false, FinalDamage.IDENTITY));
    target.setHealth(0D);
    adapt.post(new EntityDeathEvent(target, player, player, player, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
    platform.scheduler().advance(2);
  }

  private Cooldowns assassinateCooldowns() throws Exception {
    Field field = StealthAssassinate.class.getDeclaredField("cooldowns");
    field.setAccessible(true);
    return (Cooldowns) field.get(learn(StealthAssassinate.class, 1));
  }

  private EntityRef decoy(StealthShadowDecoy decoys, double x) {
    EntityRef anchor = decoys.spawnDecoy(decoys, player, new Loc(world, x, 61D, 0.5D), 400, 8D, (PlayerRef owner) -> {
    });
    platform.scheduler().advance(2);
    return anchor;
  }

  /** Shadow Decoy with a one-second cooldown and Decoy Swap without one, both on their default gestures. */
  private StealthShadowDecoy tappedDecoys() {
    StealthShadowDecoy decoys = learn(StealthShadowDecoy.class, 1);
    decoys.getConfig().cooldownMillisBase = 1_000D;
    decoys.getConfig().cooldownMillisFactor = 0D;
    StealthDecoySwap swap = learn(StealthDecoySwap.class, 1);
    swap.getConfig().cooldownBase = 0D;
    swap.getConfig().cooldownFactor = 0D;
    return decoys;
  }

  /** A vanilla sneak tap: the press and release events fire before the server flips the sneak state. */
  private void tap() {
    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.post(new PlayerToggleSneakEvent(player, false));
    platform.scheduler().advance(2);
  }

  private void doubleSneak() {
    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.post(new PlayerToggleSneakEvent(player, true));
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), stealth, Masteries.group(stealth, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Nightcloak.ID);
    buy(SecondSelf.ID);
    buy(KnifeWork.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), stealth)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = stealth.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("stealth").setAdaptation(adaptation, level);
    return adaptation;
  }
}
