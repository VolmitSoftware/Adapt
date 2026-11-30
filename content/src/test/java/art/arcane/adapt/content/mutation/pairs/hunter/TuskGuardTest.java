package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Blocking, second ability: Tusk Guard steadies your shield against big game. */
class TuskGuardTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "blocking", SkillBlocking.class);
    hunter.bench.player.setBlocking(true);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void blockingARavagerTakesNoKnockbackAndHalfTheWear() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hunter.bench.upgrade("hunter", ApexPredator.class, 1);

    hunter.struckBy(hunter.mob("ravager", 0.5D, 2.5D, EntityTrait.MONSTER), 6D);

    assertThat(knockback().isCancelled()).isTrue();
    assertThat(wear(10)).isEqualTo(5);
  }

  @Test
  void theTopLevelCutsNineTenthsOfTheWear() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("hunter", ApexPredator.class, 1);

    hunter.struckBy(hunter.mob("ravager", 0.5D, 2.5D, EntityTrait.MONSTER), 6D);

    assertThat(wear(10)).isEqualTo(1);
  }

  @Test
  void blockingAZombieChangesNothing() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("hunter", ApexPredator.class, 1);

    hunter.struckBy(hunter.zombie(0.5D, 2.5D), 6D);

    assertThat(knockback().isCancelled()).isFalse();
    assertThat(wear(10)).isEqualTo(10);
  }

  private EntityKnockbackEvent knockback() {
    return hunter.bench.adapt.post(new EntityKnockbackEvent(hunter.bench.player, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0D, 0.4D, -0.6D)));
  }

  private int wear(int damage) {
    return hunter.bench.adapt.post(new PlayerItemDamageEvent(hunter.bench.player, FakeItem.of("shield"), damage, damage))
        .damage();
  }
}
