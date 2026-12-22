package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Herbalism, third ability: Spider's Parlour webs what a perfect guard or a blocked shot came from. */
class SpidersParlourTest {
  private static final Id COBWEB = Id.minecraft("cobweb");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "herbalism", SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aPerfectGuardWebsTheMeleeAttackerAtItsFeet() {
    shield.ability(AbilitySlot.THIRD, 1, SpidersParlour.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(2);

    assertThat(web(0, 2)).isTrue();
  }

  @Test
  void anOrdinaryBlockedMeleeHitSpinsNoWeb() {
    shield.ability(AbilitySlot.THIRD, 1, SpidersParlour.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.bench.advance(2);

    assertThat(webs()).isZero();
  }

  @Test
  void theMeleeWebHoldsTwoSecondsAtLevelOneAndFourAtLevelThree() {
    shield.ability(AbilitySlot.THIRD, 1, SpidersParlour.class);
    shield.parry(shield.zombie(0.5D, 2.5D));
    shield.bench.advance(30);
    assertThat(web(0, 2)).isTrue();
    shield.bench.advance(15);
    assertThat(web(0, 2)).isFalse();
  }

  @Test
  void theMeleeWebHoldsLongerAtTheTopLevel() {
    shield.ability(AbilitySlot.THIRD, 3, SpidersParlour.class);
    shield.parry(shield.zombie(0.5D, 2.5D));
    shield.bench.advance(70);
    assertThat(web(0, 2)).isTrue();
    shield.bench.advance(15);
    assertThat(web(0, 2)).isFalse();
  }

  @Test
  void aBlockedShotWebsAnArcherInsideTheLevelRange() {
    shield.ability(AbilitySlot.THIRD, 1, SpidersParlour.class);
    FakeLiving archer = shield.zombie(0.5D, 20.5D);

    shoot(archer);
    shield.bench.advance(2);

    assertThat(web(0, 20)).isTrue();
  }

  @Test
  void anArcherBeyondTheLevelRangeIsLeftAlone() {
    shield.ability(AbilitySlot.THIRD, 1, SpidersParlour.class);
    FakeLiving archer = shield.zombie(0.5D, 28.5D);

    shoot(archer);
    shield.bench.advance(2);

    assertThat(webs()).isZero();
  }

  @Test
  void theRangeGrowsWithTheLevel() {
    shield.ability(AbilitySlot.THIRD, 2, SpidersParlour.class);
    FakeLiving archer = shield.zombie(0.5D, 28.5D);

    shoot(archer);
    shield.bench.advance(2);

    assertThat(web(0, 28)).isTrue();
  }

  @Test
  void aPlayerIsOnlySlowedNeverWebbed() {
    shield.ability(AbilitySlot.THIRD, 1, SpidersParlour.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 2.5D);

    shield.parry(rival);
    shield.bench.advance(2);

    assertThat(webs()).isZero();
    assertThat(rival.hasEffect(SLOWNESS)).isTrue();
    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(2);
  }

  @Test
  void theSameAttackerIsNotWebbedAgainForFourSeconds() {
    shield.ability(AbilitySlot.THIRD, 1, SpidersParlour.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.parry(attacker);
    shield.bench.advance(50);
    assertThat(webs()).isZero();

    shield.parry(attacker);
    shield.bench.advance(2);
    assertThat(webs()).isZero();

    shield.bench.advance(40);
    shield.parry(attacker);
    shield.bench.advance(2);
    assertThat(webs()).isEqualTo(1);
  }

  @Test
  void aWebDropsNothingWhenBroken() {
    shield.ability(AbilitySlot.THIRD, 1, SpidersParlour.class);
    shield.parry(shield.zombie(0.5D, 2.5D));
    shield.bench.advance(2);

    BlockBreakEvent broken = shield.bench.adapt.post(new BlockBreakEvent(shield.bench.player,
        shield.bench.world.blockAt(0, Y, 2), true, 0));

    assertThat(broken.dropItems()).isFalse();
  }

  @Test
  void aProtectedAttackerIsNotWebbed() {
    shield.ability(AbilitySlot.THIRD, 1, SpidersParlour.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    attacker.setInvulnerable(true);

    shield.parry(attacker);
    shield.bench.advance(2);

    assertThat(webs()).isZero();
  }

  private void shoot(FakeLiving archer) {
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, Y + 1D, 1.5D)));
    arrow.setShooter(archer);
    arrow.setVelocity(new Vec3(0, 0, -1));
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, arrow, archer, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
  }

  private boolean web(int x, int z) {
    return shield.bench.world.blockAt(x, Y, z).type().equals(COBWEB);
  }

  private int webs() {
    int count = 0;
    for (int x = -3; x <= 3; x++) {
      for (int z = 0; z <= 40; z++) {
        count += web(x, z) ? 1 : 0;
      }
    }
    return count;
  }
}
