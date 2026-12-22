package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReplayedRunesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private SecondChance chance;
  private FakeLiving target;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillChronos.class));
    assertThat(bench.ability("enchanting", "chronos", AbilitySlot.SECOND, 3).getSignature())
        .isInstanceOf(ReplayedRunes.class);
    chance = bench.upgrade("chronos", SecondChance.class, 1);
    target = MutationKit.zombie(bench.world, 0.5D, 61D, 2.5D);
    bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("sharpness", 3));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstHitReplaysOnlyTheRecordedEnchantmentBonusOnce() throws ReflectiveOperationException {
    assertThat(hit()).isEqualTo(4D);
    rewind(true, 0L, Long.MAX_VALUE);
    assertThat(hit()).isEqualTo(8D);
    assertThat(hit()).isEqualTo(6D);
  }

  @Test
  void aFailedRewindCannotOpenTheDamageWindow() throws ReflectiveOperationException {
    hit();
    rewind(false, 0L, Long.MAX_VALUE);
    assertThat(hit()).isEqualTo(4D);
  }

  @Test
  void damageBeforeTheMarkIsNotReplayed() throws ReflectiveOperationException {
    hit();
    rewind(true, 0L, 0L);
    assertThat(hit()).isEqualTo(6D);
  }

  private double hit() {
    return bench.kit.hit(bench.player, target, 4D, false).damage();
  }

  private void rewind(boolean landed, long mark, long cast) throws ReflectiveOperationException {
    Method notify = SecondChance.class.getDeclaredMethod("notifyObservers", PlayerRef.class, SecondChance.Return.class,
        boolean.class);
    notify.setAccessible(true);
    Loc here = bench.player.location();
    notify.invoke(chance, bench.player, new SecondChance.Return(here, here, cast, mark, false), landed);
  }
}
