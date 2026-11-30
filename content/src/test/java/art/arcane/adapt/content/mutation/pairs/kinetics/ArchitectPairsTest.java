package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Featherweight;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Architect: Shrapnel Smash, Stepping Hop and Wall Shove. */
class ArchitectPairsTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "architect", SkillArchitect.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void shrapnelSmashThrowsOffHandBlocksThatHitHarderFromHigher() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.holdMace();
    k.bench.player.inventory().setOffHand(FakeItem.of("stone").copyWithAmount(5));
    FakeLiving far = k.zombie(0.5D, 5.5D);

    k.smash(k.zombie(1.5D, 0.5D), 8F);

    assertThat(far.damageTaken()).isGreaterThanOrEqualTo(4D);
    assertThat(k.bench.player.inventory().offHand().amount()).isEqualTo(3);
  }

  @Test
  void shrapnelSmashNeedsWindburstsHeight() {
    k.learn(AbilitySlot.FIRST, 1, ShrapnelSmash.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.holdMace();
    k.bench.player.inventory().setOffHand(FakeItem.of("stone").copyWithAmount(5));

    k.smash(k.zombie(1.5D, 0.5D), 1F);

    assertThat(k.bench.player.inventory().offHand().amount()).isEqualTo(5);
  }

  @Test
  void steppingHopPlacesABlockUnderYouThatComesBack() {
    k.learn(AbilitySlot.SECOND, 1, SteppingHop.class);
    k.bench.upgrade("kinetics", Featherweight.class, 1);
    k.bench.upgrade("architect", Skyhook.class, 1);
    k.bench.player.holding(FakeItem.of("stone").copyWithAmount(5));
    k.bench.player.setSneaking(true);

    k.bench.adapt.post(new PlayerJumpEvent(k.bench.player, k.bench.player.location()));
    k.bench.advance(9);
    Id stepped = k.bench.world.blockAt(0, Y - 1, 0).type();
    k.bench.advance(101);

    assertThat(stepped).isEqualTo(STONE);
    assertThat(k.bench.world.blockAt(0, Y - 1, 0).isAir()).isTrue();
    assertThat(k.bench.count(STONE)).isEqualTo(5);
  }

  @Test
  void steppingHopNeedsASneak() {
    k.learn(AbilitySlot.SECOND, 1, SteppingHop.class);
    k.bench.upgrade("kinetics", Featherweight.class, 1);
    k.bench.upgrade("architect", Skyhook.class, 1);
    k.bench.player.holding(FakeItem.of("stone").copyWithAmount(5));

    k.bench.adapt.post(new PlayerJumpEvent(k.bench.player, k.bench.player.location()));
    k.bench.advance(9);

    assertThat(k.bench.world.blockAt(0, Y - 1, 0).isAir()).isTrue();
  }

  @Test
  void wallShoveSlamsAnAttackerIntoAWallYouBuilt() {
    k.learn(AbilitySlot.THIRD, 1, WallShove.class);
    k.holdSpear();
    k.bench.world.set(0, Y, 3, "stone");
    k.bench.adapt.post(new BlockPlaceEvent(k.bench.player, k.bench.world.blockAt(0, Y, 3), FakeBlockState.of("air"),
        k.bench.world.blockAt(0, Y - 1, 3), FakeItem.of("stone"), Hand.MAIN_HAND));
    FakeLiving zombie = k.zombie(0.5D, 2D);

    hitBy(zombie);
    k.bench.advance(10);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(2D);
  }

  @Test
  void wallShoveIgnoresWallsYouDidNotBuild() {
    k.learn(AbilitySlot.THIRD, 1, WallShove.class);
    k.holdSpear();
    k.bench.world.set(0, Y, 3, "stone");
    FakeLiving zombie = k.zombie(0.5D, 2D);

    hitBy(zombie);
    k.bench.advance(10);

    assertThat(zombie.damageTaken()).isZero();
  }

  private void hitBy(FakeLiving attacker) {
    k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
  }
}
