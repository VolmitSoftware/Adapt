package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Nether, first ability: Cinder Cyclone sets the slashed ground alight for a moment. */
class CinderCycloneTest {
  private static final Id FIRE = Id.minecraft("fire");

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillNether.class));
    swords.floor(6);
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);
    zombie.setHealth(200D);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void theSlashLightsTheGroundAndItGoesOutAfterTwoSeconds() {
    swords.bench.ability("swords", "nether", AbilitySlot.FIRST, 1);
    assertThat(swords.bench.handler("swords", "nether", AbilitySlot.FIRST, CinderCyclone.class)).isNotNull();
    swords.fillFlow(zombie);

    swords.crit(zombie);
    assertThat(fires()).isPositive();
    swords.bench.advance(40);

    assertThat(fires()).isZero();
  }

  @Test
  void yourOwnCindersDoNotBurnYou() {
    swords.bench.ability("swords", "nether", AbilitySlot.FIRST, 3);
    swords.fillFlow(zombie);
    swords.crit(zombie);
    swords.bench.player.teleport(zombie.location(), null);

    EntityDamageEvent burn = swords.bench.adapt.post(new EntityDamageEvent(swords.bench.player, DamageCause.FIRE,
        Id.minecraft("in_fire"), 1D, FinalDamage.IDENTITY));

    assertThat(burn.isCancelled()).isTrue();
  }

  @Test
  void aCriticalHitWithoutAFullFlowLightsNothing() {
    swords.bench.ability("swords", "nether", AbilitySlot.FIRST, 3);

    swords.crit(zombie);

    assertThat(fires()).isZero();
  }

  private int fires() {
    int fires = 0;
    for (int x = -6; x <= 6; x++) {
      for (int z = -6; z <= 6; z++) {
        for (int y = 61; y <= 62; y++) {
          fires += FIRE.equals(swords.bench.world.blockAt(x, y, z).type()) ? 1 : 0;
        }
      }
    }
    return fires;
  }
}
