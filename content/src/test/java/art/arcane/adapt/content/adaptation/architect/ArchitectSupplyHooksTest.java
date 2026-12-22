package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArchitectSupplyHooksTest {
  private static final Id SOURCE = Id.adapt("test/supply_source");
  private static final Id CUTTER = Id.adapt("test/short_cutter");

  @TempDir
  Path data;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    ArchitectSupplyPayment.removeSource(SOURCE);
    ArchitectSupplyLine.removeShort(CUTTER);
    bench.close();
  }

  @Test
  void anAddedSourcePaysOnlyAfterTheInventoryRunsDry() {
    Stash stash = new Stash(2);
    ArchitectSupplyPayment.addSource(SOURCE, (PlayerRef player, ItemRef unit) -> stash);
    FakeItem held = FakeItem.of("stone");
    bench.player.holding(held);
    ArchitectSupplyPayment payment = new ArchitectSupplyPayment(bench.player, null);

    assertThat(payment.take(FakeItem.of("stone"))).isNotNull();
    assertThat(stash.left).isEqualTo(2);
    ItemRef fromStash = payment.take(FakeItem.of("stone"));

    assertThat(fromStash).isNotNull();
    assertThat(stash.left).isEqualTo(1);
    payment.giveBack(fromStash);
    assertThat(stash.left).isEqualTo(2);
  }

  @Test
  void aSourceWithNothingForThePlayerIsSkippedAndARemovedSourceIsNeverAsked() {
    ArchitectSupplyPayment.addSource(SOURCE, (PlayerRef player, ItemRef unit) -> null);
    assertThat(new ArchitectSupplyPayment(bench.player, null).take(FakeItem.of("stone"))).isNull();

    Stash stash = new Stash(1);
    ArchitectSupplyPayment.addSource(SOURCE, (PlayerRef player, ItemRef unit) -> stash);
    ArchitectSupplyPayment.removeSource(SOURCE);
    assertThat(new ArchitectSupplyPayment(bench.player, null).take(FakeItem.of("stone"))).isNull();
    assertThat(stash.left).isEqualTo(1);
  }

  @Test
  void aShortCutterFillsARefillNothingElseCould() {
    List<Id> asked = new ArrayList<>();
    ArchitectSupplyLine.onShort(CUTTER, (PlayerRef player, ItemRef template) -> {
      asked.add(template.type());
      return FakeItem.of("stone_stairs");
    });

    ItemRef cut = ArchitectSupplyLine.cutShort(bench.player, FakeItem.of("stone_stairs"));

    assertThat(cut).isNotNull();
    assertThat(cut.type()).isEqualTo(Id.minecraft("stone_stairs"));
    assertThat(asked).containsExactly(Id.minecraft("stone_stairs"));
    ArchitectSupplyLine.removeShort(CUTTER);
    assertThat(ArchitectSupplyLine.cutShort(bench.player, FakeItem.of("stone_stairs"))).isNull();
  }

  @Test
  void theLastOfAStackIsReadableFromOtherPackages() {
    assertThat(ArchitectSupplyLine.consumesLastOfStack(FakeItem.of("stone"))).isTrue();
  }

  private static final class Stash implements BuildPayment {
    private int left;

    private Stash(int left) {
      this.left = left;
    }

    @Override
    public @Nullable ItemRef take(ItemRef unit) {
      if (left <= 0) {
        return null;
      }
      left--;
      return unit.copyWithAmount(1);
    }

    @Override
    public void giveBack(ItemRef taken) {
      left++;
    }
  }
}
