package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Taming, third ability: Bottled Recovery heals your pet with stored time. */
class BottledRecoveryTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBottleHealsYourPetAtFiveSecondsAHealth() {
    bench.ability("chronos", "taming", AbilitySlot.THIRD, 1);
    WatchBench.learnTimeLord(bench);
    FakeLiving wolf = pet(bench.player.uuid());
    AuraBench.bottle(bench, 20D);

    click(wolf);

    assertThat(wolf.health()).isEqualTo(wolf.maxHealth() - 6D);
    assertThat(AuraBench.stored(bench)).isZero();
  }

  @Test
  void someoneElsesPetIsNotHealed() {
    bench.ability("chronos", "taming", AbilitySlot.THIRD, 3);
    WatchBench.learnTimeLord(bench);
    FakeLiving wolf = pet(java.util.UUID.randomUUID());
    AuraBench.bottle(bench, 20D);

    click(wolf);

    assertThat(wolf.health()).isEqualTo(wolf.maxHealth() - 10D);
  }

  private FakeLiving pet(java.util.UUID owner) {
    FakeLiving wolf = bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner);
    wolf.setHealth(wolf.maxHealth() - 10D);
    return wolf;
  }

  private void click(FakeLiving pet) {
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, pet, Hand.MAIN_HAND, null));
  }
}
