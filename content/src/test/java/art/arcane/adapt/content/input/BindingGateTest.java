package art.arcane.adapt.content.input;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.adaptation.PressChain;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeChisel;
import art.arcane.adapt.content.mutation.pairs.pickaxe.ChiselShot;
import art.arcane.adapt.content.mutation.pairs.pickaxe.StoneSplinters;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** A binding press runs an ability only for a player who may use that ability now. */
class BindingGateTest {
  private static final Binding GATE = Binding.builder(Id.adapt("pickaxe/gate_test"), VanillaAction.USE)
      .category(Id.adapt("pickaxe")).owner(PickaxeChisel.ID)
      .owner(Signature.id(new MutationSlot(new SkillPair(Id.adapt("pickaxe"), Id.adapt("ranged")), AbilitySlot.SECOND)))
      .build();

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeBindings keys;
  private final AtomicInteger fired = new AtomicInteger();

  @BeforeEach
  void start() {
    keys = FakeBindings.install();
    keys.rebind(GATE);
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
    FakeBindings.uninstall();
  }

  @Test
  void anUnlearnedAdaptationIgnoresItsKeyAndALearnedOneFires() {
    PickaxeChisel chisel = chisel();
    Subscription key = BindingRoute.on(chisel, GATE, this::count);

    press();
    assertThat(fired).hasValue(0);

    bench.profile.getData().getSkillLine("pickaxe").setAdaptation(chisel, 1);
    press();
    assertThat(fired).hasValue(1);
    key.cancel();
  }

  @Test
  void aMutationAbilityFiresOnlyOnceItsSlotIsLearned() {
    bench.kit.mutate("pickaxe", "ranged");
    ChiselShot shot = bench.handler("pickaxe", "ranged", AbilitySlot.SECOND, ChiselShot.class);
    Subscription key = BindingRoute.on(shot, GATE, this::count);

    press();
    assertThat(fired).hasValue(0);

    bench.kit.learn("pickaxe", "ranged", AbilitySlot.SECOND, 1);
    press();
    assertThat(fired).hasValue(1);
    key.cancel();
  }

  @Test
  void aSignatureFiresOnlyWithItsOwnSlot() {
    bench.ability("pickaxe", "ranged", AbilitySlot.SECOND, 1);
    StoneSplinters first = bench.handler("pickaxe", "ranged", AbilitySlot.FIRST, StoneSplinters.class);
    Subscription key = BindingRoute.on(first, GATE, this::count);

    press();

    assertThat(fired).hasValue(0);
    key.cancel();
  }

  @Test
  void aSharedListenerNeedsOneOfTheBindingsOwners() {
    Subscription key = BindingRoute.on(GATE, this::count);

    press();
    assertThat(fired).hasValue(0);

    bench.ability("pickaxe", "ranged", AbilitySlot.SECOND, 1);
    press();
    assertThat(fired).hasValue(1);
    key.cancel();
  }

  @Test
  void aHoldStartsAndEndsOnlyForAPermittedPress() {
    PickaxeChisel chisel = chisel();
    AtomicInteger ended = new AtomicInteger();
    Subscription key = BindingRoute.hold(chisel, GATE, this::count,
        (PlayerRef player) -> ended.incrementAndGet());

    press();
    assertThat(fired).hasValue(0);
    assertThat(ended).hasValue(0);

    bench.profile.getData().getSkillLine("pickaxe").setAdaptation(chisel, 1);
    press();
    assertThat(fired).hasValue(1);
    assertThat(ended).hasValue(1);
    key.cancel();
  }

  @Test
  void aPressChainHookRunsOnlyForItsOwnersHolders() {
    PickaxeChisel chisel = chisel();
    bench.kit.mutate("pickaxe", "ranged");
    ChiselShot shot = bench.handler("pickaxe", "ranged", AbilitySlot.SECOND, ChiselShot.class);
    PressChain chain = new PressChain();
    AtomicInteger hooked = new AtomicInteger();
    chain.before(shot, (PlayerRef player) -> hooked.incrementAndGet());

    assertThat(chain.reaches(bench.player, chisel)).isFalse();
    chain.run(chisel, bench.player, this::count);
    assertThat(fired).hasValue(0);
    assertThat(hooked).hasValue(0);

    bench.kit.learn("pickaxe", "ranged", AbilitySlot.SECOND, 1);
    assertThat(chain.reaches(bench.player, chisel)).isTrue();
    chain.run(chisel, bench.player, this::count);
    assertThat(fired).hasValue(0);
    assertThat(hooked).hasValue(1);
  }

  private PickaxeChisel chisel() {
    for (Adaptation<?> adaptation : bench.registry.getSkill("pickaxe").getAdaptations()) {
      if (adaptation instanceof PickaxeChisel chisel) {
        return chisel;
      }
    }
    throw new IllegalStateException("Pickaxes has no Chisel");
  }

  private void press() {
    keys.press(bench.player, GATE);
    bench.advance(2);
    keys.release(bench.player, GATE);
    bench.advance(1);
  }

  private void count(PlayerRef player) {
    fired.incrementAndGet();
  }
}
