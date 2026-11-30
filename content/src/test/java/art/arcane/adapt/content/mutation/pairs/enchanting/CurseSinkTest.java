package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Enchanting leading Golemancy, third ability: Curse Sink moves curses from an item onto your golem. */
class CurseSinkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private MockedStatic<GolemancyRuntime> runtime;

  @AfterEach
  void release() {
    if (runtime != null) {
      runtime.close();
    }
  }

  @Test
  void oneCurseMovesAtTheFirstLevelAndTradesToughnessForAttack() {
    bench.ability("enchanting", "golemancy", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "golemancy", AbilitySlot.THIRD, CurseSink.class)).isNotNull();
    TestMob golem = golem();

    use(golem, cursedSword());

    assertThat(curses(bench.player.inventory().mainHand())).isEqualTo(1);
    assertThat(bench.player.inventory().mainHand().enchantments()).containsKey(Id.minecraft("sharpness"));
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);
    assertThat(Moves.hit(bench, golem, zombie, 5D).damage()).isCloseTo(7D, within(1.0E-9D));
    assertThat(Moves.hurt(bench, golem, DamageCause.MAGIC, "magic", 10D).damage()).isCloseTo(11D, within(1.0E-9D));
  }

  @Test
  void theTopLevelTakesEveryCurse() {
    bench.ability("enchanting", "golemancy", AbilitySlot.THIRD, 3);
    TestMob golem = golem();

    use(golem, cursedSword());

    assertThat(curses(bench.player.inventory().mainHand())).isZero();
  }

  @Test
  void anItemWithoutCursesStaysAsItIs() {
    bench.ability("enchanting", "golemancy", AbilitySlot.THIRD, 3);
    TestMob golem = golem();

    use(golem, FakeItem.tool("iron_sword", 250).enchant("sharpness", 2));

    assertThat(Moves.hurt(bench, golem, DamageCause.MAGIC, "magic", 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  private static ItemRef cursedSword() {
    return FakeItem.tool("iron_sword", 250).enchant("sharpness", 2).enchant("binding_curse", 1).enchant("vanishing_curse", 1);
  }

  private static int curses(ItemRef item) {
    int count = 0;
    for (Id enchant : item.enchantments().keySet()) {
      if (enchant.path().endsWith("_curse")) {
        count++;
      }
    }
    return count;
  }

  private TestMob golem() {
    TestMob golem = TestMob.spawn(bench.platform, "iron_golem", 2D, 0D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.state()).thenReturn(mock(GolemState.class));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(golem)).thenReturn(Optional.of(handle));
    return golem;
  }

  private void use(TestMob target, ItemRef item) {
    bench.player.inventory().setMainHand(item);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, target, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }
}
