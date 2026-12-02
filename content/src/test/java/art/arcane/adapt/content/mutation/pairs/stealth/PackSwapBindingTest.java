package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.StealthDeclarations;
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

/** Pack Swap on a modded client: the swap key gesture while the binding follows it, the binding alone once rebound. */
class PackSwapBindingTest {
  @TempDir
  Path data;

  private FakeBindings keys;
  private SignatureBench bench;
  private FakeLiving pet;

  @BeforeEach
  void start() {
    keys = FakeBindings.install();
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillTaming.class));
    bench.ability("stealth", "taming", AbilitySlot.SECOND, 1);
    pet = MutationKit.zombie(bench.world, 10.5D, SignatureBench.Y, 0.5D);
    pet.setTameOwner(bench.player.uuid());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFollowingBindingLeavesTheSneakSwapGestureAsItIs() {
    keys.press(bench.player, StealthDeclarations.PACK_SWAP);
    bench.advance(1);
    assertThat(bench.player.location().x()).as("key alone").isCloseTo(0.5D, within(1.0E-9D));

    bench.player.setSneaking(true);
    assertThat(swap().isCancelled()).isTrue();
    assertThat(bench.player.location().x()).isCloseTo(10.5D, within(1.0E-9D));
  }

  @Test
  void aReboundBindingSwapsOnItsOwnKeyWithoutSneaking() {
    keys.rebind(StealthDeclarations.PACK_SWAP);
    keys.press(bench.player, StealthDeclarations.PACK_SWAP);
    bench.advance(1);

    assertThat(bench.player.location().x()).isCloseTo(10.5D, within(1.0E-9D));
    assertThat(pet.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aReboundBindingNoLongerAnswersTheSwapHandsKey() {
    keys.rebind(StealthDeclarations.PACK_SWAP);
    bench.player.setSneaking(true);

    assertThat(swap().isCancelled()).isFalse();
    assertThat(bench.player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  private PlayerSwapHandItemsEvent swap() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }
}
