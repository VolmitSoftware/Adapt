package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeFields;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

class InkKickTest {
  private static final Id BLIND = Id.minecraft("blindness");
  @TempDir Path data;
  private SignatureBench bench;
  private AgilityMob chaser;
  private InkKick kick;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillSeaborne.class));
    bench.ability("agility", "seaborne", AbilitySlot.THIRD, 1);
    bench.upgrade("agility", Slipstream.class, 1);
    bench.upgrade("agility", Skyrunner.class, 1);
    kick = bench.handler("agility", "seaborne", AbilitySlot.THIRD, InkKick.class);
    chaser = pursuer(2D);
  }

  @AfterEach
  void close() {
    bench.close();
  }

  @Test
  void aWetSlideBreaksTheChaseWithoutNeedingToGetHit() {
    wetSlide();
    assertThat(chaser.effect(BLIND).durationTicks()).isEqualTo(60);
    assertThat(chaser.target()).isNull();
    assertThat(bench.ready(kick)).isFalse();
    assertThat(retarget()).isTrue();
  }

  @Test
  void withoutFieldsTheDarkCloudStandsForAsLongAsItBlinds() {
    AgilityEffects effects = AgilityEffects.watch(bench);
    wetSlide();
    assertThat(effects.looks(Looks.SHELL)).singleElement().satisfies((AdaptEffectEvent shell) -> {
      assertThat(shell.location().distance(bench.player.location())).isLessThan(1.5D);
      assertThat(shell.args().number("radius", 0D)).isEqualTo(3D);
      assertThat(shell.args().integer("ticks", 0)).isEqualTo(60);
    });
    assertThat(bench.world.blockDisplays())
        .anyMatch((FakeWorld.DisplayRequest panel) -> panel.block().type().equals(Id.minecraft("black_stained_glass")));
  }

  @Test
  void aWetSkyrunnerDashCastsOneDirectionalKick() {
    AgilityEffects effects = AgilityEffects.watch(bench);
    bench.player.setInWater(true);
    dash();
    assertThat(chaser.hasEffect(BLIND)).isTrue();
    assertThat(effects.cues("ink_kick")).singleElement().satisfies((AdaptEffectEvent cue) -> {
      assertThat(cue.args().has("dx")).isTrue();
      assertThat(cue.args().has("dz")).isTrue();
      assertThat(cue.args().color("tint", null)).isNotNull();
    });
  }

  @Test
  void aDrySlideDoesNotSpendTheCooldown() {
    AgilityParents.slide(bench);
    assertThat(chaser.hasEffect(BLIND)).isFalse();
    assertThat(bench.ready(kick)).isTrue();
    assertThat(shot(chaser, "arrow")).isFalse();
  }

  @Test
  void anOrdinaryWetJumpDoesNotCastInk() {
    bench.player.setInWater(true);
    AgilityParents.jump(bench);
    assertThat(chaser.hasEffect(BLIND)).isFalse();
    assertThat(bench.ready(kick)).isTrue();
  }

  @Test
  void rainAboveTheRunnerCountsAsWet() {
    SeaborneWet.squall(bench.player, 3D, System.currentTimeMillis() + 5_000L, 0L, Long.MAX_VALUE);
    try {
      AgilityParents.slide(bench);
      assertThat(chaser.hasEffect(BLIND)).isTrue();
    } finally {
      SeaborneWet.forget(bench.player.uuid());
    }
  }

  @Test
  void leviathanGraceCarriesTheSlideOntoDryGround() {
    Leviathan leviathan = bench.upgrade("seaborne", Leviathan.class, 3);
    bench.player.setInWater(true);
    leviathan.onTick();
    bench.advance(2);
    bench.player.setInWater(false);
    assertThat(leviathan.wetUntil(bench.player.uuid())).isGreaterThan(System.currentTimeMillis());
    AgilityParents.slide(bench);
    assertThat(chaser.hasEffect(BLIND)).isTrue();
  }

  @Test
  void levelOneLeavesTheDistantArcherAlone() {
    AgilityMob archer = pursuer(4.5D);
    wetSlide();
    assertThat(archer.hasEffect(BLIND)).isFalse();
    assertThat(shot(archer, "arrow")).isFalse();
  }

  @Test
  void theThirdRankCoversAFiveBlockRadius() {
    bench.kit.learn("agility", "seaborne", AbilitySlot.THIRD, 3);
    AgilityMob archer = pursuer(4.5D);
    wetSlide();
    assertThat(archer.hasEffect(BLIND)).isTrue();
    assertThat(shot(archer, "arrow")).isTrue();
    assertThat(kick.cooldownMillis(3)).isEqualTo(8_000L);
  }

  @Test
  void shotsAreSuppressedOnlyFromInsideAndOnlyDuringTheCloud() {
    wetSlide();
    assertThat(shot(chaser, "trident")).isTrue();
    chaser.moveTo(new Loc(bench.world, 0.5D, Y, 7D));
    assertThat(shot(chaser, "arrow")).isFalse();
    chaser.moveTo(new Loc(bench.world, 0.5D, Y, 2D));
    bench.advance(60);
    assertThat(shot(chaser, "arrow")).isFalse();
    assertThat(retarget()).isFalse();
  }

  @Test
  void theCloudCannotCancelTheOwnersOrATeammatesShots() {
    FakePlayer friend = bench.platform.player("Friend", 0.5D, Y, 1D);
    bench.player.addTeammate(friend);
    wetSlide();
    assertThat(shot(bench.player, "arrow")).isFalse();
    assertThat(shot(friend, "arrow")).isFalse();
    assertThat(friend.hasEffect(BLIND)).isFalse();
  }

  @Test
  void playersGetOneSecondOfBlindnessAndKeepTheirTravelItems() {
    FakePlayer opponent = bench.platform.player("Archer", 0.5D, Y, 1D);
    wetSlide();
    assertThat(opponent.effect(BLIND).durationTicks()).isEqualTo(20);
    assertThat(shot(opponent, "arrow")).isTrue();
    assertThat(shot(opponent, "ender_pearl")).isFalse();
    assertThat(shot(opponent, "fishing_bobber")).isFalse();
  }

  @Test
  void aProtectedShooterKeepsSightTargetAndProjectile() {
    FakePlayer opponent = bench.platform.player("Archer", 0.5D, Y, 1D);
    Sanctuary sanctuary = new Sanctuary();
    AdaptApi.protection().register(sanctuary);
    try {
      wetSlide();
      assertThat(chaser.hasEffect(BLIND)).isFalse();
      assertThat(opponent.hasEffect(BLIND)).isFalse();
      assertThat(chaser.target()).isSameAs(bench.player);
      assertThat(shot(chaser, "arrow")).isFalse();
      assertThat(shot(opponent, "arrow")).isFalse();
      assertThat(retarget()).isFalse();
    } finally {
      AdaptApi.protection().unregister(sanctuary);
    }
  }

  @Test
  void aBystanderAndAnotherMobsTargetAreLeftAlone() {
    AgilityMob cow = AgilityMob.at(bench, "cow", 0.5D, 1D);
    chaser.setTarget(cow);
    wetSlide();
    assertThat(chaser.target()).isSameAs(cow);
    assertThat(cow.hasEffect(BLIND)).isFalse();
  }

  @Test
  void aSecondMoveOnCooldownCannotLeaveAnotherCloud() {
    AgilityEffects effects = AgilityEffects.watch(bench);
    wetSlide();
    bench.player.setSneaking(false);
    dash();
    assertThat(effects.cues("ink_kick")).hasSize(1);
  }

  @Test
  void anEnemyEnteringLateIsBlindedOnlyUntilTheCloudExpires() {
    AgilityMob late = pursuer(7D);
    wetSlide();
    bench.advance(40);
    late.moveTo(new Loc(bench.world, 0.5D, Y, 1D));
    bench.advance(5);
    assertThat(late.effect(BLIND).durationTicks()).isBetween(1, 20);
    assertThat(late.target()).isNull();
  }

  @Test
  void losingTheMutationImmediatelyClosesTheCloud() {
    wetSlide();
    bench.kit.learn("agility", "seaborne", AbilitySlot.THIRD, 0);
    assertThat(shot(chaser, "arrow")).isFalse();
    assertThat(retarget()).isFalse();
  }

  @Test
  void leavingTheServerEndsTheCloudEvenWithoutAnotherMove() {
    wetSlide();
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    assertThat(shot(chaser, "arrow")).isFalse();
    assertThat(retarget()).isFalse();
  }

  @Test
  void theModdedFieldUsesTheSameRulesAndCannotBlockPassingArrows() {
    AgilityEffects effects = AgilityEffects.watch(bench);
    try (FakeFields fields = FakeFields.install()) {
      FakePlayer friend = bench.platform.player("Friend", 0.5D, Y, 1D);
      bench.player.addTeammate(friend);
      wetSlide();
      assertThat(fields.active()).hasSize(1);
      assertThat(effects.looks(Looks.SHELL)).isEmpty();
      FakeFields.Opened field = fields.active().getFirst();
      assertThat(field.spec().stopsProjectiles()).isFalse();
      assertThat(field.spec().lifetimeTicks()).isEqualTo(60);
      field.spec().onEnter().accept(field, friend);
      field.spec().onEnter().accept(field, chaser);
      assertThat(friend.hasEffect(BLIND)).isFalse();
      assertThat(chaser.hasEffect(BLIND)).isTrue();
      assertThat(shot(friend, "arrow")).isFalse();
      assertThat(shot(chaser, "arrow")).isTrue();
      bench.kit.learn("agility", "seaborne", AbilitySlot.THIRD, 0);
      assertThat(fields.active()).isEmpty();
    }
  }

  private AgilityMob pursuer(double distance) {
    AgilityMob hostile = AgilityMob.at(bench, "drowned", 0.5D, 0.5D + distance);
    hostile.trait(EntityTrait.MONSTER);
    hostile.setTarget(bench.player);
    return hostile;
  }

  private void wetSlide() {
    bench.player.setInWater(true);
    AgilityParents.slide(bench);
  }

  private void dash() {
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
  }

  private boolean shot(LivingRef shooter, String type) {
    FakeProjectile projectile = bench.world.add(new FakeProjectile(Id.minecraft(type), shooter.eyeLocation()));
    projectile.setShooter(shooter);
    return bench.adapt.post(new ProjectileLaunchEvent(projectile)).isCancelled();
  }

  private boolean retarget() {
    return bench.adapt.post(new EntityTargetEvent(chaser, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER)).isCancelled();
  }

  private record Sanctuary() implements Protector {
    @Override
    public String name() {
      return "sanctuary";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc at, EntityRef target, Id adaptation) {
      return check != ProtectionCheck.PVE && check != ProtectionCheck.PVP;
    }
  }
}
