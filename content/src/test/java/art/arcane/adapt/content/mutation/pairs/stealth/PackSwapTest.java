package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Taming, second ability: Pack Swap trades places with your pet. */
class PackSwapTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theSwapKeyWhileSneakingTradesPlacesWithYourPet() {
    bench.ability("stealth", "taming", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "taming", AbilitySlot.SECOND, PackSwap.class)).isNotNull();
    FakeLiving pet = pet(10.5D);
    bench.player.setSneaking(true);

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(bench.player.location().x()).isCloseTo(10.5D, within(1.0E-9D));
    assertThat(pet.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aPetPastTheReachOrStandingUpSwapsNothing() {
    bench.ability("stealth", "taming", AbilitySlot.SECOND, 1);
    pet(20.5D);
    bench.player.setSneaking(true);
    assertThat(swap().isCancelled()).as("far").isFalse();

    bench.kit.learn("stealth", "taming", AbilitySlot.SECOND, 3);
    bench.player.setSneaking(false);
    assertThat(swap().isCancelled()).as("standing").isFalse();
  }

  private PlayerSwapHandItemsEvent swap() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }

  private FakeLiving pet(double x) {
    FakeLiving pet = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    pet.setTameOwner(bench.player.uuid());
    return pet;
  }
}
