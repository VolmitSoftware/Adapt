package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Pickaxes leading Trag'oul, second ability: Fossil Raise raises a servant from a bone block. */
class FossilRaiseTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<PairAbility> owned;
  private TragoulSkeletalServant servants;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillTragOul.class));
    bench.kit.mutate("pickaxe", "tragoul");
    PickaxeKit.pickaxe(bench);
    servants = mock(TragoulSkeletalServant.class);
    when(servants.isEnabled()).thenReturn(true);
    when(servants.raise(any(PlayerRef.class), any(Loc.class), anyInt(), anyInt())).thenAnswer(invocation ->
        bench.world.add(new PickaxeMob(Id.minecraft("skeleton"), invocation.getArgument(1))));
    owned = mockStatic(PairAbility.class, CALLS_REAL_METHODS);
    owned.when(() -> PairAbility.owned(eq(TragoulSkeletalServant.ID), eq(TragoulSkeletalServant.class))).thenReturn(servants);
  }

  @AfterEach
  void stop() {
    owned.close();
    bench.close();
  }

  @Test
  void ordinaryOreBuildsToOneGuardian() {
    bench.kit.learn("pickaxe", "tragoul", AbilitySlot.SECOND, 3);
    for (int x = 2; x <= 7; x++) {
      PickaxeKit.mine(bench, bench.world.set(x, 60, 2, "iron_ore").blockAt(x, 60, 2));
    }
    verify(servants).raise(eq(bench.player), any(Loc.class), anyInt(), eq(1800));
  }

  @Test
  void aBoneBlockRaisesOneServantForThirtySeconds() {
    bench.kit.learn("pickaxe", "tragoul", AbilitySlot.SECOND, 1);

    bench.breakBlock(bench.world.set(2, 60, 2, "bone_block").blockAt(2, 60, 2));
    bench.breakBlock(bench.world.set(3, 60, 2, "bone_block").blockAt(3, 60, 2));

    verify(servants).raise(eq(bench.player), any(Loc.class), anyInt(), eq(600));
  }

  @Test
  void otherBlocksRaiseNothing() {
    bench.kit.learn("pickaxe", "tragoul", AbilitySlot.SECOND, 3);

    bench.breakBlock(bench.world.set(2, 60, 2, "stone").blockAt(2, 60, 2));

    verify(servants, never()).raise(any(PlayerRef.class), any(Loc.class), anyInt(), anyInt());
  }
}
