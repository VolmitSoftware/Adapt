package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Axes, second ability: Red Return reels what a thrown axe's smash hit toward you and drains it. */
class RedReturnTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private RedReturn red;
  private CrimsonTide tide;
  private SunderingCleave cleave;
  private Loc impact;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillAxes.class));
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setHealth(10D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("tragoul", "axes", AbilitySlot.SECOND, level);
    bench.upgrade("axes", Worldsplitter.class, 1);
    cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    tide = bench.upgrade("tragoul", CrimsonTide.class, 1);
    red = bench.handler("tragoul", "axes", AbilitySlot.SECOND, RedReturn.class);
    impact = new Loc(bench.world, 0.5D, SignatureBench.Y, 10.5D);
  }

  private OverflowHealMob mob(Id type, double x, double z) {
    OverflowHealMob mob = OverflowHealMob.animal(bench.platform, type, x, z);
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return mob;
  }

  private OverflowHealMob zombie(double x, double z) {
    return mob(Id.minecraft("zombie"), x, z);
  }

  private void smash(LivingRef... victims) {
    red.landed(bench.player, impact, List.of(victims));
    bench.advance(3);
  }

  @Test
  void aSmashReelsAMobTowardThePlayerAndDrainsIt() {
    learn(1);
    OverflowHealMob mob = zombie(0.5D, 10.5D);

    smash(mob);

    assertThat(mob.velocity().z()).isNegative();
    assertThat(mob.health()).isCloseTo(20D - 3D, within(1.0E-9D));
    assertThat(bench.player.health()).isCloseTo(10D + Math.min(3D, tide.getHealCapPerSecond(1)), within(1.0E-9D));
  }

  @Test
  void theLevelRaisesTheDrain() {
    learn(3);
    OverflowHealMob mob = zombie(0.5D, 10.5D);

    smash(mob);

    assertThat(mob.health()).isCloseTo(20D - 5D, within(1.0E-9D));
  }

  @Test
  void eachReeledMobGetsOneShredStack() {
    learn(1);
    OverflowHealMob first = zombie(0.5D, 10.5D);
    OverflowHealMob second = zombie(2.5D, 11.5D);

    smash(first, second);

    assertThat(cleave.stacks(bench.player, first)).isEqualTo(1);
    assertThat(cleave.stacks(bench.player, second)).isEqualTo(1);
  }

  @Test
  void theMobKeepsMovingTowardThePlayerForTheWholePull() {
    learn(1);
    OverflowHealMob mob = zombie(0.5D, 10.5D);
    red.landed(bench.player, impact, List.of(mob));

    bench.advance(2);
    double early = mob.velocity().z();
    mob.setVelocity(Vec3.ZERO);
    bench.advance(2);

    assertThat(early).isNegative();
    assertThat(mob.velocity().z()).isNegative();
  }

  @Test
  void aWallStopsThePull() {
    learn(1);
    bench.world.blockAt(0, SignatureBench.Y, 9).setType(Id.minecraft("stone"), false);
    bench.world.blockAt(0, SignatureBench.Y + 1, 9).setType(Id.minecraft("stone"), false);
    OverflowHealMob mob = zombie(0.5D, 10.5D);

    smash(mob);

    assertThat(mob.velocity().z()).isZero();
    assertThat(mob.health()).isCloseTo(20D - 3D, within(1.0E-9D));
  }

  @Test
  void aRavagerTakesTheDrainButIsNotPulled() {
    learn(1);
    OverflowHealMob ravager = mob(Id.minecraft("ravager"), 0.5D, 10.5D);

    smash(ravager);

    assertThat(ravager.velocity().lengthSquared()).isZero();
    assertThat(ravager.health()).isCloseTo(20D - 3D, within(1.0E-9D));
  }

  @Test
  void anIronGolemTakesTheDrainButIsNotPulled() {
    learn(1);
    OverflowHealMob golem = mob(Id.minecraft("iron_golem"), 0.5D, 10.5D);

    smash(golem);

    assertThat(golem.velocity().lengthSquared()).isZero();
    assertThat(golem.health()).isCloseTo(20D - 3D, within(1.0E-9D));
  }

  @Test
  void aVillagerIsNeitherPulledNorDrained() {
    learn(1);
    OverflowHealMob villager = mob(Id.minecraft("villager"), 0.5D, 10.5D);
    villager.trait(EntityTrait.VILLAGER);

    smash(villager);

    assertThat(villager.velocity().lengthSquared()).isZero();
    assertThat(villager.health()).isEqualTo(20D);
  }

  @Test
  void aTamedWolfIsLeftAlone() {
    learn(1);
    OverflowHealMob wolf = OverflowHealMob.pet(bench.platform, bench.player, 0.5D, 10.5D);

    smash(wolf);

    assertThat(wolf.velocity().lengthSquared()).isZero();
    assertThat(wolf.health()).isEqualTo(20D);
  }

  @Test
  void aPlayerIsNeverPulled() {
    learn(1);
    PlayerRef rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 10.5D);
    rival.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    rival.setHealth(20D);

    smash(rival);

    assertThat(rival.velocity().lengthSquared()).isZero();
    assertThat(cleave.stacks(bench.player, rival)).isZero();
  }

  @Test
  void aSecondSmashInsideTheCooldownReelsNothing() {
    learn(1);
    OverflowHealMob first = zombie(0.5D, 10.5D);
    smash(first);
    OverflowHealMob second = zombie(1.5D, 10.5D);

    smash(second);

    assertThat(bench.ready(red)).isFalse();
    assertThat(second.velocity().lengthSquared()).isZero();
    assertThat(second.health()).isEqualTo(20D);
  }

  @Test
  void aFarmedMobFillsNothing() {
    learn(1);
    OverflowHealMob mob = zombie(0.5D, 10.5D);
    MobOrigin.record(mob, CreatureSpawnEvent.Reason.SPAWNER);

    smash(mob);

    assertThat(bench.player.health()).isEqualTo(10D);
  }

  @Test
  void aSmashThatHitNothingStartsNoCooldown() {
    learn(1);

    red.landed(bench.player, impact, List.of());
    bench.advance(2);

    assertThat(bench.ready(red)).isTrue();
  }

  @Test
  void theStatLinesNameTheDrainAndTheCooldown() {
    learn(1);
    StatLines first = new StatLines();
    StatLines third = new StatLines();

    red.addSignatureStats(1, first);
    red.addSignatureStats(3, third);

    assertThat(first.lines().get(0)).contains("3");
    assertThat(third.lines().get(0)).contains("5");
    assertThat(first.lines().get(1)).contains("6");
    assertThat(third.lines().get(1)).contains("4");
  }
}
