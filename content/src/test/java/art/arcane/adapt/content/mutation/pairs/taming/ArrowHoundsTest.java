package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Ranged, second ability: wolves fetch your missed arrows. */
class ArrowHoundsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillRanged.class, "ranged", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void anIdleWolfBringsBackAStuckArrow() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 8.5D, 61D, 0.5D);
    FakeProjectile arrow = stuck(spot);
    arrow.setShooter(pets.player);

    pets.handler(ArrowHounds.class).onTick();
    pets.bench.advance(1);
    trip(wolf, spot);

    assertThat(arrow.isValid()).isFalse();
    assertThat(arrow.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
    assertThat(pets.player.inventory().contains(Id.minecraft("arrow"), 1)).isTrue();
  }

  @Test
  void someoneElsesArrowStays() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    stuck(new Loc(pets.bench.world, 8.5D, 61D, 0.5D)).setShooter(pets.enemy("skeleton", 9.5D, 0.5D));

    pets.handler(ArrowHounds.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }

  private FakeProjectile stuck(Loc spot) {
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), spot));
    arrow.setInBlock(true);
    return arrow;
  }

  private void trip(PetMob wolf, Loc spot) {
    wolf.moveTo(spot);
    pets.bench.advance(5);
    wolf.moveTo(pets.player.location());
    pets.bench.advance(5);
  }
}
