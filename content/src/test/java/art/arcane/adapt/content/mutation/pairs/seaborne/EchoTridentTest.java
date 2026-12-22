package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Chronos, first ability: Echo Trident repeats a thrown hit a moment later. */
class EchoTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void theEchoHitsForThirtyPercentAtTheFirstLevel() {
    sea.ability(AbilitySlot.FIRST, 1, EchoTrident.class);
    FakeLiving zombie = sea.zombie(3D);

    sea.tridentHit(sea.throwTrident(), zombie, 10D);
    double before = zombie.health();
    sea.bench.advance(10);

    assertThat(before - zombie.health()).isEqualTo(3D, within(1.0E-6D));
  }

  @Test
  void theEchoHitsForFiftyPercentAtTheThirdLevel() {
    sea.ability(AbilitySlot.FIRST, 3, EchoTrident.class);
    FakeLiving zombie = sea.zombie(3D);

    sea.tridentHit(sea.throwTrident(), zombie, 10D);
    double before = zombie.health();
    sea.bench.advance(10);

    assertThat(before - zombie.health()).isEqualTo(5D, within(1.0E-6D));
  }

  @Test
  void theEchoLandsThroughTheHurtCooldownTheThrowLeft() {
    sea.ability(AbilitySlot.FIRST, 3, EchoTrident.class);
    HurtCooldownZombie zombie = sea.bench.world.add(new HurtCooldownZombie(
        new Loc(sea.bench.world, 3.5D, SignatureBench.Y, 0.5D)));

    sea.tridentHit(sea.throwTrident(), zombie, 8D);
    zombie.hurtBy(8D);
    double before = zombie.health();
    sea.bench.advance(10);

    assertThat(before - zombie.health()).isEqualTo(4D, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityNoEchoFollows() {
    sea.mutateOnly();
    FakeLiving zombie = sea.zombie(3D);

    sea.tridentHit(sea.throwTrident(), zombie, 10D);
    double before = zombie.health();
    sea.bench.advance(10);

    assertThat(zombie.health()).isEqualTo(before);
  }

  /** A zombie that drops a hit inside its hurt cooldown unless it beats the last one, as the server does. */
  private static final class HurtCooldownZombie extends FakeLiving {
    private double lastHurt;

    HurtCooldownZombie(Loc location) {
      super(Id.minecraft("zombie"), location);
    }

    /** The hit the server just applied: health taken off and the cooldown started. */
    void hurtBy(double amount) {
      setHealth(health() - amount);
      lastHurt = amount;
      setNoDamageTicks(maxNoDamageTicks());
    }

    @Override
    public void damage(double amount, EntityRef source) {
      if (noDamageTicks() > maxNoDamageTicks() / 2 && amount <= lastHurt) {
        return;
      }
      super.damage(amount, source);
    }
  }
  @Test
  void theShadeFliesInBeforeTheEchoAndTheStrikeMarksALivingTarget() {
    sea.ability(AbilitySlot.FIRST, 1, EchoTrident.class);
    FakeLiving zombie = sea.zombie(3D);

    try (SeaborneCueSpy spy = new SeaborneCueSpy()) {
      sea.tridentHit(sea.throwTrident(), zombie, 10D);
      sea.bench.advance(10);

      SeaborneCueSpy.Sent shade = spy.named("echo_trident").getFirst();
      assertThat(shade.entity()).isSameAs(zombie);
      assertThat(shade.args().integer("pre", 0)).isEqualTo(EchoTrident.APPROACH);
      assertThat(spy.named("echo_strike")).hasSize(1);
    }
  }

}
