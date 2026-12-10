package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Stealth, second ability: pets steal from raiders. */
class CutpurseHoundTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillStealth.class, "stealth", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetsFirstBiteOnAPillagerStealsForYou() {
    pets.learn(3);
    pets.upgrade("stealth", DeathMark.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob pillager = pets.enemy("pillager", 2.5D, 0.5D);
    pets.bench.platform.host().animals().setLoot(pillager, List.of(FakeItem.of("emerald")));

    pets.bite(wolf, pillager, 2D);
    wolf.moveTo(pets.player.location());
    pets.bench.advance(11);

    assertThat(pets.player.inventory().contains(Id.minecraft("emerald"), 1)).isTrue();
  }

  @Test
  void aBiteInsideTheWolfsGoalTickSendsItHomeOnceTheTickIsOver() {
    pets.learn(3);
    pets.upgrade("stealth", DeathMark.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob pillager = pets.enemy("pillager", 2.5D, 0.5D);
    pets.bench.platform.host().animals().setLoot(pillager, List.of(FakeItem.of("emerald")));
    PetGoals goals = (PetGoals) wolf.goals();

    goals.tick(() -> pets.bite(wolf, pillager, 2D));
    pets.bench.advance(1);
    assertThat(goals.has(Id.minecraft("follow_owner"))).isFalse();
    wolf.moveTo(pets.player.location());
    pets.bench.advance(11);

    assertThat(pets.player.inventory().contains(Id.minecraft("emerald"), 1)).isTrue();
    assertThat(goals.has(Id.minecraft("follow_owner"))).isTrue();
  }

  @Test
  void aZombieHasNothingToSteal() {
    pets.learn(3);
    pets.upgrade("stealth", DeathMark.class, 1);
    PetMob zombie = pets.enemy("zombie", 2.5D, 0.5D);
    pets.bench.platform.host().animals().setLoot(zombie, List.of(FakeItem.of("emerald")));

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);
    pets.bench.advance(5);

    assertThat(pets.player.inventory().contains(Id.minecraft("emerald"), 1)).isFalse();
  }
}
