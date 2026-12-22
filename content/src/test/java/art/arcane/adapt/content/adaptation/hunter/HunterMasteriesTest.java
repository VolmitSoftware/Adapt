package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.EntityPushedByEntityAttackEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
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

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HunterMasteriesTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id REGENERATION = Id.minecraft("regeneration");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> hunter;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Hunter", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillHunter.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    hunter = registry.getSkill("hunter");
    PlayerSkillLine line = profile.getData().getSkillLine("hunter");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), hunter)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void hunterDeclaresThreeMasteriesOverTenAdaptationsAndACapstone() {
    assertThat(hunter.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Cornered.ID, Stalker.ID, TrophyHunter.ID);
    assertThat(hunter.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(hunter, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> hunter.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(hunter.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(10);
    assertThat(Masteries.perk(hunter, Masteries.group(hunter, Cornered.ID))).contains("Below 60% health");
    assertThat(Masteries.perk(hunter, Masteries.group(hunter, Stalker.ID))).contains("full Predator Focus ramp");
    assertThat(Masteries.perk(hunter, Masteries.group(hunter, TrophyHunter.ID))).contains("50+ max health");
    assertThat(Masteries.capstoneText(hunter)).isEqualTo("At 2 Bloodrush stacks, your hits knock attackers back 2x as far.");
  }

  @Test
  void corneredFiresEveryStruckBoonFromYourOwnHitBelowSixtyPercentHealth() {
    buy(Cornered.ID);
    learn(HunterStrength.class, 1);
    learn(HunterResistance.class, 1);
    learn(HunterRegen.class, 1);
    player.setHealth(11D);

    hit(zombie(1.5D, 0.5D), 2D);

    assertThat(player.modifiers(Attributes.ATTACK_DAMAGE)).isNotEmpty();
    assertThat(player.hasEffect(RESISTANCE)).isTrue();
    assertThat(player.hasEffect(REGENERATION)).isTrue();
  }

  @Test
  void corneredLeavesTheBoonsAloneAtSixtyPercentHealthOrMore() {
    buy(Cornered.ID);
    learn(HunterStrength.class, 1);
    learn(HunterResistance.class, 1);
    learn(HunterRegen.class, 1);
    player.setHealth(12D);

    hit(zombie(1.5D, 0.5D), 2D);

    assertThat(player.modifiers(Attributes.ATTACK_DAMAGE)).isEmpty();
    assertThat(player.hasEffect(RESISTANCE)).isFalse();
    assertThat(player.hasEffect(REGENERATION)).isFalse();
  }

  @Test
  void aLowHealthHitFiresNoStruckBoonWithoutCornered() {
    learn(HunterStrength.class, 1);
    learn(HunterResistance.class, 1);
    learn(HunterRegen.class, 1);
    player.setHealth(6D);

    hit(zombie(1.5D, 0.5D), 2D);

    assertThat(player.modifiers(Attributes.ATTACK_DAMAGE)).isEmpty();
    assertThat(player.hasEffect(RESISTANCE)).isFalse();
    assertThat(player.hasEffect(REGENERATION)).isFalse();
  }

  @Test
  void stalkerOpensTheRampAtItsCapOnASnaredMob() {
    buy(Stalker.ID);
    HunterPredatorFocus focus = rampThatNeverWaits();
    FakeLiving zombie = snared();
    long bites = bites();

    double first = hit(zombie, 10D).damage();

    assertThat(first).isCloseTo(10D * fullRamp(focus), within(1.0E-9D));
    assertThat(bites()).isEqualTo(bites + 1L);
  }

  @Test
  void aSnaredMobTakesAPlainOpeningHitWithoutStalker() {
    rampThatNeverWaits();
    FakeLiving zombie = snared();
    long bites = bites();

    assertThat(hit(zombie, 10D).damage()).isCloseTo(10D, within(1.0E-9D));
    assertThat(bites()).isEqualTo(bites);
  }

  @Test
  void stalkerLeavesTheOpeningHitOnAMobNoSnareHoldsPlain() {
    buy(Stalker.ID);
    rampThatNeverWaits();
    FakeLiving zombie = zombie(1.5D, 0.5D);

    assertThat(hit(zombie, 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void stalkerPouncesOnlyOnTheHitThatOpensTheRamp() {
    buy(Stalker.ID);
    HunterPredatorFocus focus = learn(HunterPredatorFocus.class, 5);
    FakeLiving zombie = snared();
    hit(zombie, 10D);
    long bites = bites();

    double second = hit(zombie, 10D).damage();

    assertThat(second).isCloseTo(10D * fullRamp(focus), within(1.0E-9D));
    assertThat(bites()).isEqualTo(bites);
  }

  /** The damage multiplier of the player's Predator Focus ramp at its cap. */
  private double fullRamp(HunterPredatorFocus focus) {
    return HunterRamp.damageMultiplier(focus.getRampCap(focus.getActiveLevel(player)), focus.getConfig().perStackBonus);
  }

  /** Fox bites the player has heard: Stalker's pounce plays one. */
  private long bites() {
    return player.heardSounds().stream().filter(Id.minecraft("entity.fox.bite")::equals).count();
  }

  @Test
  void trophyHunterGivesBigGameDamageToAMobWithFiftyMaxHealth() {
    buy(TrophyHunter.ID);
    HunterBigGameHunter big = learn(HunterBigGameHunter.class, 1);

    double damage = hit(brute(50D), 10D).damage();

    assertThat(damage).isCloseTo(10D * (1D + big.getBonusDamage(2)), within(1.0E-9D));
  }

  @Test
  void trophyHunterLeavesAMobBelowFiftyMaxHealthAlone() {
    buy(TrophyHunter.ID);
    learn(HunterBigGameHunter.class, 1);

    assertThat(hit(brute(49D), 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aFiftyHealthMobTakesNoBigGameBonusWithoutTrophyHunter() {
    learn(HunterBigGameHunter.class, 1);

    assertThat(hit(brute(50D), 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndDoublesTheKnockbackOfHitsAtTwoBloodrushStacks() {
    assertThat(Masteries.buyCapstone(profile.getData(), hunter)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    capstone();

    adapt.post(hurt());
    assertThat(shove().knockback()).isEqualTo(new Vec3(0.4D, 0.4D, 0D));

    adapt.post(hurt());
    assertThat(shove().knockback()).isEqualTo(new Vec3(0.8D, 0.8D, 0D));
  }

  @Test
  void twoBloodrushStacksLeaveTheKnockbackOfHitsAloneWithoutTheCapstone() {
    buy(Cornered.ID);
    buy(Stalker.ID);
    buy(TrophyHunter.ID);

    adapt.post(hurt());
    adapt.post(hurt());

    assertThat(((SkillHunter) hunter).bloodrush(player)).isEqualTo(2);
    assertThat(shove().knockback()).isEqualTo(new Vec3(0.4D, 0.4D, 0D));
  }

  @Test
  void theCapstoneLeavesTheKnockbackThePlayerTakesAlone() {
    capstone();
    adapt.post(hurt());
    adapt.post(hurt());
    FakeLiving attacker = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 2.5D, 61D, 0.5D)));

    EntityKnockbackEvent taken = adapt.post(new EntityPushedByEntityAttackEvent(player,
        EntityKnockbackEvent.Cause.ENTITY_ATTACK, new Vec3(0.4D, 0.4D, 0D), attacker));

    assertThat(taken.knockback()).isEqualTo(new Vec3(0.4D, 0.4D, 0D));
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), hunter, Masteries.group(hunter, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Cornered.ID);
    buy(Stalker.ID);
    buy(TrophyHunter.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), hunter)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = hunter.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("hunter").setAdaptation(adaptation, level);
    return adaptation;
  }

  /** Predator Focus whose ramp runs out between any two hits unless something holds it. */
  private HunterPredatorFocus rampThatNeverWaits() {
    HunterPredatorFocus focus = learn(HunterPredatorFocus.class, 5);
    focus.getConfig().decayMillis = -1L;
    focus.getConfig().masterworkKeptMillis = -1L;
    return focus;
  }

  /** A zombie standing in the player's Snare Line, rooted by it. */
  private FakeLiving snared() {
    HunterSnareLine line = learn(HunterSnareLine.class, 1);
    ItemRef snare = HunterSnares.buildSnareItem(1);
    player.setSneaking(true);
    player.holding(snare);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, snare,
        world.blockAt(2, 60, 0), BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
    player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving zombie = zombie(2.5D, 0.5D);
    line.onTick();
    platform.scheduler().advance(3);
    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
    return zombie;
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  /** A mob that is no big game by type, with {@code maxHealth} max health. */
  private FakeLiving brute(double maxHealth) {
    FakeLiving brute = zombie(1.5D, 0.5D);
    brute.setAttributeBase(Attributes.MAX_HEALTH, maxHealth);
    return brute;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private EntityDamageEvent hurt() {
    return new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 1D, FinalDamage.IDENTITY);
  }

  /** The knockback of a hit the player lands on a zombie, after the skill has seen it. */
  private EntityKnockbackEvent shove() {
    FakeLiving struck = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 2.5D, 61D, 0.5D)));
    return adapt.post(new EntityPushedByEntityAttackEvent(struck, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0.4D, 0.4D, 0D), player));
  }

}
