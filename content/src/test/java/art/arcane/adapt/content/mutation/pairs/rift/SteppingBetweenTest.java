package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/** Rift leading Blocking, third ability: Stepping Between blinks the guard in front of a struck ally. */
class SteppingBetweenTest {
  private static final Id WOLF = Id.minecraft("wolf");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving wolf;
  private FakeLiving attacker;
  private FakeItem shield;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBlocking.class));
    for (int x = -10; x <= 70; x++) {
      for (int z = -10; z <= 10; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    shield = FakeItem.tool("shield", 336);
    bench.player.inventory().setOffHand(shield);
    wolf = pet(bench.player, 20.5D);
    attacker = MutationKit.zombie(bench.world, 26.5D, SignatureBench.Y, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void raisingTheShieldRightAfterTheHitBlinksYouBesideThePet() {
    learn(1);
    strike(wolf, attacker);

    raise();

    assertThat(bench.player.location().distance(new Loc(bench.world, 21.5D, SignatureBench.Y, 0.5D))).isLessThan(1.6D);
    assertThat(bench.player.health()).isEqualTo(19D);
  }

  @Test
  void raisingTheShieldLongAfterTheHitDoesNothing() {
    learn(1);
    strike(wolf, attacker);
    bench.advance(25);

    raise();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
    assertThat(bench.player.health()).isEqualTo(20D);
  }

  @Test
  void theReachGrowsWithTheLevel() {
    wolf.teleport(new Loc(bench.world, 30.5D, SignatureBench.Y, 0.5D), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);
    attacker.teleport(new Loc(bench.world, 36.5D, SignatureBench.Y, 0.5D), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);
    learn(1);
    strike(wolf, attacker);
    raise();
    assertThat(bench.player.location().x()).isEqualTo(0.5D);

    bench.kit.learn("rift", "blocking", AbilitySlot.THIRD, 2);
    strike(wolf, attacker);
    raise();

    assertThat(bench.player.location().x()).isGreaterThan(25D);
  }

  @Test
  void hitsFromInFrontLandOnTheShieldAndHitsFromBehindDoNot() {
    learn(1);
    strike(wolf, attacker);
    raise();
    bench.player.setBlocking(true);
    bench.advance(2);
    FakeLiving behind = MutationKit.zombie(bench.world, 10.5D, SignatureBench.Y, 0.5D);

    EntityDamageByEntityEvent front = strike(wolf, attacker);
    EntityDamageByEntityEvent back = strike(wolf, behind);
    bench.advance(2);

    assertThat(front.isCancelled()).isTrue();
    assertThat(back.isCancelled()).isFalse();
    assertThat(shield.damage()).isGreaterThan(0);
  }

  @Test
  void theCoverEndsAfterItsTime() {
    learn(1);
    strike(wolf, attacker);
    raise();
    bench.player.setBlocking(true);
    bench.advance(2);
    assertThat(strike(wolf, attacker).isCancelled()).isTrue();

    bench.advance(65);

    assertThat(strike(wolf, attacker).isCancelled()).isFalse();
  }

  @Test
  void aClaimThatRefusesTheArrivalSpendsNothingAndKeepsTheChance() {
    learn(1);
    strike(wolf, attacker);
    try (ClaimPast claim = ClaimPast.open(10D, ProtectionCheck.REGION, ProtectionCheck.INTERACT)) {
      raise();
    }

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
    assertThat(bench.player.health()).isEqualTo(20D);
    raise();
    assertThat(bench.player.location().x()).isGreaterThan(15D);
  }

  @Test
  void anotherPlayersPetIsIgnored() {
    learn(1);
    FakePlayer other = bench.platform.player("Stranger", 40.5D, SignatureBench.Y, 5.5D);
    FakeLiving theirs = pet(other, 20.5D);

    strike(theirs, attacker);
    raise();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  @Test
  void aTeammateCountsAsAnAlly() {
    learn(1);
    FakePlayer friend = bench.platform.player("Friend", 20.5D, SignatureBench.Y, 0.5D);
    bench.player.addTeammate(friend);

    strike(friend, attacker);
    raise();

    assertThat(bench.player.location().x()).isGreaterThan(15D);
  }

  @Test
  void guardsComeFromTheAbilityIndexAndMustBeInTheVictimsWorld() {
    learn(1);
    SteppingBetween step = bench.handler("rift", "blocking", AbilitySlot.THIRD, SteppingBetween.class);
    FakeLiving victim = spy(wolf);
    Loc start = bench.player.location();
    bench.player.moveTo(new Loc(bench.platform.host().world("elsewhere", true), start.x(), start.y(), start.z()));

    step.on(new EntityDamageByEntityEvent(victim, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
    verify(victim, never()).world();
    bench.player.moveTo(start);
    raise();

    assertThat(bench.player.location()).isEqualTo(start);
  }

  @Test
  void theCooldownStopsASecondStepAtOnce() {
    learn(1);
    strike(wolf, attacker);
    raise();
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));
    bench.advance(2);

    strike(wolf, attacker);
    raise();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  @Test
  void aPlayerWhoHasNotLearnedItStaysPut() {
    bench.kit.mutate("rift", "blocking");
    bench.upgrade("rift", PhaseStep.class, 1);

    strike(wolf, attacker);
    raise();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  private void learn(int level) {
    bench.ability("rift", "blocking", AbilitySlot.THIRD, level);
    assertThat(bench.handler("rift", "blocking", AbilitySlot.THIRD, SteppingBetween.class)).isNotNull();
    bench.upgrade("rift", PhaseStep.class, 1);
    bench.player.setHealth(20D);
  }

  private FakeLiving pet(FakePlayer owner, double x) {
    FakeLiving pet = bench.world.add(new FakeLiving(WOLF, new Loc(bench.world, x, SignatureBench.Y, 0.5D)));
    pet.trait(EntityTrait.ANIMAL);
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(owner.uuid());
    pet.setHealth(20D);
    bench.platform.host().track(pet);
    return pet;
  }

  private EntityDamageByEntityEvent strike(LivingRef victim, LivingRef from) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, from, from, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  private void raise() {
    bench.player.setBlocking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, shield, null,
        null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    bench.advance(2);
  }
}
