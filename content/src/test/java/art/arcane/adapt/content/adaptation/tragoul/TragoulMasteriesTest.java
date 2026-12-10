package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

class TragoulMasteriesTest {
  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> tragoul;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Lich", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    profile = adapt.join(player);
    tragoul = adapt.core().getAdaptServer().getSkillRegistry().getSkill("tragoul");
    PlayerSkillLine line = profile.getData().getSkillLine("tragoul");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), tragoul)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void tragoulDeclaresFourMasteriesOverEveryAdaptationAndACapstone() {
    assertThat(tragoul.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(BloodReserve.ID, HexedHide.ID, Charnel.ID, Bonecaller.ID);
    assertThat(tragoul.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(tragoul, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> tragoul.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(tragoul.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(14);
    assertThat(Masteries.perk(tragoul, Masteries.group(tragoul, HexedHide.ID))).contains("2x as much");
    assertThat(Masteries.perk(tragoul, Masteries.group(tragoul, Charnel.ID))).contains("2x damage");
    assertThat(Masteries.capstoneText(tragoul)).isEqualTo("A kill as a spirit resets Last Rites' cooldown.");
  }

  @Test
  void bloodReserveBanksSiphonOverflowPastTheMasterworkCeiling() {
    buy(BloodReserve.ID);
    TragoulSoulSiphon siphon = learnTop(TragoulSoulSiphon.class);

    strike(zombie(2.5D), 20D);
    platform.scheduler().advance(2);

    assertThat(player.absorption()).isGreaterThan(siphon.getConfig().masterworkMaxAbsorption);
  }

  @Test
  void siphonOverflowStopsAtTheMasterworkCeilingWithoutBloodReserve() {
    TragoulSoulSiphon siphon = learnTop(TragoulSoulSiphon.class);

    strike(zombie(2.5D), 20D);
    platform.scheduler().advance(2);

    assertThat(player.absorption()).isEqualTo(siphon.getConfig().masterworkMaxAbsorption);
  }

  @Test
  void bloodReserveBanksWillOfPainDrainedAtFullHealth() {
    buy(BloodReserve.ID);
    learnTop(TragoulHealing.class);

    struck(zombie(1.5D), 4D);
    platform.scheduler().advance(3);

    assertThat(player.absorption()).isGreaterThan(0D);
  }

  @Test
  void willOfPainBanksNothingAtFullHealthWithoutBloodReserve() {
    learnTop(TragoulHealing.class);

    struck(zombie(1.5D), 4D);
    platform.scheduler().advance(3);

    assertThat(player.absorption()).isZero();
  }

  @Test
  void hexedHideDoublesWhatABoneAbsorbsFromACursedAttacker() {
    buy(HexedHide.ID);

    assertThat(cursedHitThroughABone()).isCloseTo(6D * (1D - (2D * absorbedShare())), within(1.0E-9D));
  }

  @Test
  void aBoneAbsorbsItsPlainShareFromACursedAttackerWithoutHexedHide() {
    assertThat(cursedHitThroughABone()).isCloseTo(6D * (1D - absorbedShare()), within(1.0E-9D));
  }

  @Test
  void hexedHideLeavesTheShareAloneForAnAttackerWithoutTheCurse() {
    buy(HexedHide.ID);
    learn(TragoulMarrowArmor.class, 1);
    player.holding(platform.items().create(Id.minecraft("bone"), 16));

    assertThat(struck(zombie(1.5D), 6D).damage()).isCloseTo(6D * (1D - absorbedShare()), within(1.0E-9D));
  }

  @Test
  void charnelDoublesALanceOnAMobACorpseBlastAlreadyHit() {
    buy(Charnel.ID);

    assertThat(lanceAt(true)).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void charnelLeavesALanceOnAnUnblastedMobAlone() {
    buy(Charnel.ID);

    assertThat(lanceAt(false)).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void aLanceDealsItsPlainDamageToABlastedMobWithoutCharnel() {
    assertThat(lanceAt(true)).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void bonecallerSendsTheServantsAfterAWoundedMobDeathSenseFinds() {
    buy(Bonecaller.ID);
    ServantTestRaise.ServantTestMob servant = sensedHunt();

    assertThat(servant.target()).isNotNull();
    assertThat(servant.target().type()).isEqualTo(Id.minecraft("zombie"));
  }

  @Test
  void bonecallerGuardsChaseASensedMobPastTheirLeash() {
    buy(Bonecaller.ID);
    learnTop(TragoulDeathSense.class);
    TragoulSkeletalServant pack = learn(TragoulSkeletalServant.class, 1);
    ServantTestRaise.ServantTestMob guard = ServantTestRaise.raise(pack, player, new Loc(world, 11.5D, 61D, 0.5D), 1200);
    TragoulDeathSense sense = learnTop(TragoulDeathSense.class);
    sense.onTick();
    platform.scheduler().advance(1);
    FakeLiving wounded = zombie(14.5D);
    wounded.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wounded.setHealth(5D);
    adapt.post(new EntityDamageEvent(wounded, DamageCause.FALL, Id.minecraft("fall"), 1D, FinalDamage.IDENTITY));
    sense.onTick();
    platform.scheduler().advance(8);
    assertThat(guard.target()).as("sent after the sensed mob").isEqualTo(wounded);

    platform.scheduler().advance(60);

    assertThat(guard.target()).as("still chasing past the leash").isEqualTo(wounded);
  }

  @Test
  void servantsIgnoreASensedMobOutOfTheirReachWithoutBonecaller() {
    ServantTestRaise.ServantTestMob servant = sensedHunt();

    assertThat(servant.target()).isNull();
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndAKillAsASpiritReadiesLastRitesAgain() {
    assertThat(Masteries.buyCapstone(profile.getData(), tragoul)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    capstone();
    spirit();
    assertThat(TragoulLastRites.DEATH_SAVE.isReady(player, System.currentTimeMillis())).isFalse();

    adapt.post(death(zombie(2.5D)));

    assertThat(TragoulLastRites.DEATH_SAVE.isReady(player, System.currentTimeMillis())).isTrue();
  }

  @Test
  void aKillAsASpiritLeavesLastRitesWaitingWithoutTheCapstone() {
    buy(BloodReserve.ID);
    buy(HexedHide.ID);
    buy(Charnel.ID);
    buy(Bonecaller.ID);
    spirit();

    adapt.post(death(zombie(2.5D)));

    assertThat(TragoulLastRites.DEATH_SAVE.isReady(player, System.currentTimeMillis())).isFalse();
  }

  /** What is left of a 6-damage hit from an attacker the curse is on, after a bone absorbed its share. */
  private double cursedHitThroughABone() {
    learn(TragoulCurseOfFrailty.class, 1);
    learn(TragoulMarrowArmor.class, 1);
    player.holding(platform.items().create(Id.minecraft("bone"), 16));
    FakeLiving attacker = zombie(1.5D);
    struck(attacker, 1D);
    platform.scheduler().advance(3);
    assertThat(TragoulCurseOfFrailty.cursed(attacker)).isTrue();

    return struck(attacker, 6D).damage();
  }

  private double absorbedShare() {
    TragoulMarrowArmor marrow = learn(TragoulMarrowArmor.class, 1);
    return marrow.getAbsorbPercent(marrow.getActiveLevel(player));
  }

  /** The damage a lance from a fresh kill deals a tough mob, one a corpse blast hit when {@code blasted}. */
  private double lanceAt(boolean blasted) {
    learn(TragoulLance.class, 1).getConfig().maxLanceDamage = 1D;
    player.setHealth(player.maxHealth());
    FakeLiving target = zombie(6.5D);
    target.setAttributeBase(Attributes.MAX_HEALTH, 200D);
    target.setHealth(200D);
    if (blasted) {
      target.data().set(TragoulNova.NOVA_KEY, System.currentTimeMillis());
    }
    FakeLiving victim = zombie(3.5D);
    victim.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    victim.setLastDamage(new LastDamage() {
      @Override
      public DamageCause cause() {
        return DamageCause.ENTITY_ATTACK;
      }

      @Override
      public EntityRef damager() {
        return player;
      }

      @Override
      public double finalDamage() {
        return 2D;
      }
    });
    victim.setHealth(0D);
    adapt.post(death(victim));
    platform.scheduler().advance(60);
    double dealt = target.damageTaken();
    assertThat(dealt).isPositive();
    target.remove();
    platform.scheduler().advance(20);
    return dealt;
  }

  /** A wounded zombie Death Sense shows, beyond a servant's own search radius. */
  private ServantTestRaise.ServantTestMob sensedHunt() {
    learn(TragoulDeathSense.class, 1);
    TragoulSkeletalServant pack = learn(TragoulSkeletalServant.class, 1);
    ServantTestRaise.ServantTestMob servant = ServantTestRaise.raise(pack, player, new Loc(world, -6.5D, 61D, 0.5D), 1200);
    TragoulDeathSense sense = learn(TragoulDeathSense.class, 1);
    sense.onTick();
    platform.scheduler().advance(1);
    FakeLiving wounded = zombie(7.5D);
    wounded.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wounded.setHealth(5D);
    adapt.post(new EntityDamageEvent(wounded, DamageCause.FALL, Id.minecraft("fall"), 1D, FinalDamage.IDENTITY));
    sense.onTick();
    platform.scheduler().advance(8);
    return servant;
  }

  private void spirit() {
    learn(TragoulLastRites.class, 1);
    adapt.post(new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 100D, FinalDamage.IDENTITY));
    assertThat(player.health()).isEqualTo(1D);
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), tragoul, Masteries.group(tragoul, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(BloodReserve.ID);
    buy(HexedHide.ID);
    buy(Charnel.ID);
    buy(Bonecaller.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), tragoul)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = tragoul.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("tragoul").setAdaptation(adaptation, level);
    return adaptation;
  }

  private <A extends Adaptation<?>> A learnTop(Class<A> type) {
    A adaptation = tragoul.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    return learn(type, adaptation.getMaxLevel());
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, 0.5D)));
    monster(zombie);
    zombie.setHealth(20D);
    return zombie;
  }

  private static void monster(FakeLiving mob) {
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
  }

  private EntityDeathEvent death(FakeLiving mob) {
    return new EntityDeathEvent(mob, player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0);
  }

  private void strike(FakeLiving target, double damage) {
    adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private EntityDamageByEntityEvent struck(FakeLiving attacker, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
