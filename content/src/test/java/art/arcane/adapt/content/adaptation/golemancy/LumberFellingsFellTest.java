package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/** {@link LumberFellings#fell}: the whole natural tree as the owner, with a replant. */
class LumberFellingsFellTest extends AdaptTestBase {
  private static final Id LOG = Id.minecraft("oak_log");
  private static final Id LEAVES = Id.minecraft("oak_leaves");
  private static final Id SAPLING = Id.minecraft("oak_sapling");
  private static final int TOP = 68;

  private final CropField field = new CropField();
  private final PlayerRef owner = mock(PlayerRef.class);
  private final Adaptation<?> policy = mock(Adaptation.class);
  private MockedStatic<GolemancyRuntime> runtime;
  private boolean breaks = true;

  @BeforeEach
  void setUp() {
    lenient().when(policy.canBlockBreak(any(PlayerRef.class), any(Loc.class))).thenAnswer(invocation -> breaks);
    lenient().when(policy.canBlockPlace(any(PlayerRef.class), any(Loc.class))).thenReturn(true);
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::protectionPolicy).thenAnswer(invocation -> Optional.of(policy));
    field.drops(LOG, () -> CropField.stacks(LOG, 1));
    field.drops(LEAVES, () -> CropField.stacks(SAPLING, 1, Id.minecraft("stick"), 1));
    field.set(0, 63, 0, Id.minecraft("grass_block"));
    for (int y = 64; y <= TOP; y++) {
      field.set(0, y, 0, LOG);
    }
    for (int y = TOP; y <= TOP + 1; y++) {
      for (int x = -1; x <= 1; x++) {
        for (int z = -1; z <= 1; z++) {
          if (Id.minecraft("air").equals(field.type(x, y, z))) {
            field.set(x, y, z, LEAVES, CropField.leaves(false, 1));
          }
        }
      }
    }
  }

  @AfterEach
  void close() {
    runtime.close();
  }

  @Test
  void fellClearsTrunkAndLeavesAndReplantsOneSapling() {
    List<ItemRef> drops = new ArrayList<>();

    assertThat(LumberFellings.fell(owner, field.block(0, 64, 0), 64, drops::addAll)).isTrue();

    for (int y = 65; y <= TOP + 1; y++) {
      assertThat(field.type(0, y, 0)).isEqualTo(Id.minecraft("air"));
    }
    assertThat(field.type(1, TOP, 1)).isEqualTo(Id.minecraft("air"));
    assertThat(field.type(0, 64, 0)).isEqualTo(SAPLING);
    assertThat(count(drops, LOG)).isEqualTo(TOP - 63);
    assertThat(count(drops, SAPLING)).isEqualTo(count(drops, Id.minecraft("stick")) - 1);
  }

  @Test
  void aTreeTheOwnerMayNotBreakOrOverTheCapStands() {
    List<ItemRef> drops = new ArrayList<>();

    assertThat(LumberFellings.fell(owner, field.block(0, 64, 0), 2, drops::addAll)).isFalse();
    breaks = false;
    assertThat(LumberFellings.fell(owner, field.block(0, 64, 0), 64, drops::addAll)).isFalse();

    assertThat(field.type(0, 66, 0)).isEqualTo(LOG);
    assertThat(drops).isEmpty();
  }

  private static int count(List<ItemRef> items, Id type) {
    int total = 0;
    for (ItemRef item : items) {
      if (item.type().equals(type)) {
        total += item.amount();
      }
    }
    return total;
  }
}
