package art.arcane.adapt.bukkit.platform.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import com.destroystokyo.paper.entity.ai.MobGoals;
import org.bukkit.Bukkit;
import org.bukkit.entity.Piglin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class BukkitAnimalOpsForgetAggroTest {
  private final Piglin piglin = mock(Piglin.class);
  private final EntityRef ref = mock(EntityRef.class);
  private MockedStatic<Bukkit> bukkit;
  private MockedStatic<BukkitBrainTargets> brainTargets;

  @BeforeEach
  void setUp() {
    MobGoals goals = mock(MobGoals.class);
    when(goals.getRunningGoals(any(), any())).thenReturn(List.of());
    bukkit = mockStatic(Bukkit.class);
    bukkit.when(Bukkit::getMobGoals).thenReturn(goals);
    brainTargets = mockStatic(BukkitBrainTargets.class);
    when(ref.unwrap()).thenReturn(piglin);
  }

  @AfterEach
  void tearDown() {
    brainTargets.close();
    bukkit.close();
  }

  /** Piglins hold their attack target in brain memory, which the Bukkit setTarget never touches. */
  @Test
  void forgettingAggroClearsTheBrainTarget() {
    new BukkitAnimalOps().forgetAggro(ref);

    brainTargets.verify(() -> BukkitBrainTargets.setTarget(piglin, null));
  }
}
