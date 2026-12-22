package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Chronos, second ability: the first bite on a sent target roots it. */
class FrozenQuarryTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillChronos.class, "chronos", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void theRootSendsAClockTimedToTheRoot() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("chronos", FrozenMoment.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 5.5D, 0.5D);
    send(zombie);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      pets.bite(wolf, zombie, 2D);

      TamingCueSpy.Sent sent = cues.named("frozen_quarry").getFirst();
      assertThat(sent.args().integer("ticks", 0)).isEqualTo(20);
      assertThat(sent.at()).isEqualTo(zombie.location());
    }
  }

  @Test
  void theFirstBiteOnTheSentTargetRootsIt() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("chronos", FrozenMoment.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 5.5D, 0.5D);
    send(zombie);

    pets.bite(wolf, zombie, 2D);

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(20);
    zombie.removeEffect(Id.minecraft("slowness"));
    pets.bite(wolf, zombie, 2D);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  @Test
  void anUnsentTargetIsNotRooted() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("chronos", FrozenMoment.class, 1);
    PetMob zombie = pets.enemy("zombie", 5.5D, 0.5D);

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  private void send(PetMob target) {
    pets.player.holding(pets.whistle());
    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, target, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }
}
