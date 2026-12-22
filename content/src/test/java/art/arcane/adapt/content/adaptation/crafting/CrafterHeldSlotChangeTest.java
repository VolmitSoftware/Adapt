package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A marked item that lands in the selected slot without a slot switch still starts the held effect. */
class CrafterHeldSlotChangeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillCrafting.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMarkedItemGivenIntoTheSelectedSlotHoldsWithoutASlotSwitch() {
    bench.ability("crafting", "axes", AbilitySlot.FIRST, 1);
    PairAbility<?> owner = (PairAbility<?>) bench.kit.adaptation("crafting", "axes", AbilitySlot.FIRST).getSignature();
    List<String> calls = new ArrayList<>();
    Subscription tracked = CrafterHeld.track(owner, (ItemRef item) -> item.type().equals(Id.minecraft("iron_axe")),
        (PlayerRef p, ItemRef item) -> calls.add("hold"), (PlayerRef p) -> calls.add("release"));
    CrafterHeld.Listener listener = new CrafterHeld.Listener();
    try {
      ItemRef axe = FakeItem.tool("iron_axe", 250);
      bench.player.holding(axe);
      bench.advance(1);
      Forging.stamp(axe, bench.player);
      int held = bench.player.inventory().heldSlot();

      listener.on(new PlayerInventorySlotChangeEvent(bench.player, 9, (held + 1) % 9, FakeItem.empty(), axe));
      bench.advance(1);
      assertThat(calls).isEmpty();

      listener.on(new PlayerInventorySlotChangeEvent(bench.player, 36 + held, held, FakeItem.empty(), axe));
      bench.advance(1);
      assertThat(calls).containsExactly("hold");
    } finally {
      tracked.cancel();
    }
  }
}
