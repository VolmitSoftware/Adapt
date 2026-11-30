package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Agility, first ability: Surface Breach keeps a jet flying out of the water and rolls its landing. */
class SurfaceBreachTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aJetOutOfTheWaterRollsTheLanding() {
    sea.ability(AbilitySlot.FIRST, 1, SurfaceBreach.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    breach();

    assertThat(fall(8F).isCancelled()).isTrue();
  }

  @Test
  void aFallHigherThanTheRollHurts() {
    sea.ability(AbilitySlot.FIRST, 1, SurfaceBreach.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    breach();

    assertThat(fall(14F).isCancelled()).isFalse();
  }

  @Test
  void aJetThatStaysUnderwaterGivesNoRoll() {
    sea.ability(AbilitySlot.FIRST, 3, SurfaceBreach.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.jet();
    sea.bench.advance(3);

    assertThat(fall(8F).isCancelled()).isFalse();
  }

  private void breach() {
    sea.jet();
    sea.bench.player.setInWater(false);
    sea.bench.player.setSwimming(false);
    sea.bench.player.setVelocity(new Vec3(0.5D, 0.8D, 0D));
    sea.bench.advance(2);
  }

  private EntityDamageEvent fall(float distance) {
    sea.bench.player.setFallDistance(distance);
    return sea.bench.adapt.post(new EntityDamageEvent(sea.bench.player, DamageCause.FALL, Id.minecraft("fall"), 4D,
        FinalDamage.IDENTITY));
  }
}
