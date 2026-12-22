package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Seaborne leading Trag'oul, second ability: Cursed Ink curses monsters Ink Veil blinds. */
class CursedInkTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillTragOul.class, "tragoul");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void monstersTheVeilBlindsAreCursed() {
    sea.ability(AbilitySlot.SECOND, 1, CursedInk.class);
    FakeLiving zombie = sea.monster(2D);

    hurt();

    assertThat(zombie.hasEffect(Id.minecraft("blindness"))).isTrue();
    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isTrue();
  }

  @Test
  void withoutTheAbilityTheyAreOnlyBlinded() {
    sea.mutateOnly();
    FakeLiving zombie = sea.monster(2D);

    hurt();

    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isFalse();
  }

  @Test
  void eachBlindedMonsterCarriesItsOwnHazeUntilTheCurseEnds() {
    sea.ability(AbilitySlot.SECOND, 1, CursedInk.class);
    FakeLiving first = sea.monster(2D);
    FakeLiving second = sea.monster(3D);

    try (SeaborneCueSpy spy = new SeaborneCueSpy()) {
      hurt();

      List<SeaborneCueSpy.Sent> hazes = spy.named("cursed_ink");
      assertThat(hazes).extracting(SeaborneCueSpy.Sent::entity).containsExactlyInAnyOrder(first, second);
      assertThat(hazes).filteredOn((SeaborneCueSpy.Sent haze) -> haze.args().flag("first")).hasSize(1);
      assertThat(hazes).allSatisfy((SeaborneCueSpy.Sent haze) -> assertThat(haze.args().integer("ticks", 0)).isEqualTo(80));
      assertThat(hazes).noneSatisfy((SeaborneCueSpy.Sent haze) -> assertThat(haze.attach().ended()).isTrue());

      sea.bench.advance(76);
      assertThat(hazes).noneSatisfy((SeaborneCueSpy.Sent haze) -> assertThat(haze.attach().ended()).isTrue());
      sea.bench.advance(4);

      assertThat(hazes).allSatisfy((SeaborneCueSpy.Sent haze) -> assertThat(haze.attach().ended()).isTrue());
    }
  }

  private void hurt() {
    sea.inWater(true);
    sea.bench.adapt.post(new EntityDamageEvent(sea.bench.player, DamageCause.DROWNING, Id.minecraft("drown"), 1D,
        FinalDamage.IDENTITY));
    sea.bench.advance(3);
  }
}
