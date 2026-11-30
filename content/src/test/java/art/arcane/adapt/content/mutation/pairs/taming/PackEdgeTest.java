package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Axes, second ability: a pet kill readies an extra cleave. */
class PackEdgeTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAxes.class, "axes", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void afterAPetsKillTheNextAxeHitCleavesANeighbour() {
    pets.learn(1);
    pets.upgrade("axes", SunderingCleave.class, 1);
    pets.player.holding(FakeItem.of("iron_axe"));
    pets.kill(pets.enemy("zombie", 6.5D, 0.5D), pets.wolf(1.5D, 0.5D));
    PetMob struck = pets.enemy("zombie", 2.5D, 0.5D);
    PetMob beside = pets.enemy("zombie", 3.5D, 0.5D);

    swing(struck, 8D);

    assertThat(beside.health()).isEqualTo(16D);
    swing(struck, 8D);
    assertThat(beside.health()).isEqualTo(16D);
  }

  @Test
  void withoutAPetsKillTheHitStaysSingle() {
    pets.learn(3);
    pets.upgrade("axes", SunderingCleave.class, 1);
    pets.player.holding(FakeItem.of("iron_axe"));
    PetMob struck = pets.enemy("zombie", 2.5D, 0.5D);
    PetMob beside = pets.enemy("zombie", 3.5D, 0.5D);

    swing(struck, 8D);

    assertThat(beside.health()).isEqualTo(20D);
  }

  private void swing(PetMob target, double damage) {
    pets.bench.adapt.post(new EntityDamageByEntityEvent(target, pets.player, pets.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
