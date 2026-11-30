package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Pickaxe, third ability: pet kills below ground build Stone Skin. */
class DenStrengthTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillPickaxes.class, "pickaxe", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void twoPetKillsBelowGroundGiveResistance() {
    pets.learn(1);
    pets.upgrade("pickaxe", EternalPick.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    pets.kill(deep(), wolf);
    assertThat(pets.player.hasEffect(Id.minecraft("resistance"))).isFalse();
    pets.kill(deep(), wolf);

    assertThat(pets.player.hasEffect(Id.minecraft("resistance"))).isTrue();
  }

  @Test
  void killsAtTheSurfaceDoNothing() {
    pets.learn(3);
    pets.upgrade("pickaxe", EternalPick.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), wolf);
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), wolf);

    assertThat(pets.player.hasEffect(Id.minecraft("resistance"))).isFalse();
  }

  private PetMob deep() {
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    zombie.moveTo(new Loc(pets.bench.world, 3.5D, 20D, 0.5D));
    return zombie;
  }
}
