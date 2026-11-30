package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Enchanting leading Golemancy, second ability: Siphoning Golems pays you for your golem's kills on enchanted mobs. */
class SiphoningGolemsTest {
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
  void aGolemKillOnTwoEnchantmentsPaysThreeTenthsAtTheFirstLevel() {
    bench.ability("enchanting", "golemancy", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "golemancy", AbilitySlot.SECOND, SiphoningGolems.class)).isNotNull();

    killBy(golem());

    assertThat(bench.player.totalExperience()).isEqualTo(7);
  }

  @Test
  void theTopLevelPaysSevenTenths() {
    bench.ability("enchanting", "golemancy", AbilitySlot.SECOND, 3);

    killBy(golem());

    assertThat(bench.player.totalExperience()).isEqualTo(17);
  }

  @Test
  void aKillByAnythingElsePaysNothing() {
    bench.ability("enchanting", "golemancy", AbilitySlot.SECOND, 3);
    golem();

    killBy(TestMob.spawn(bench.platform, "skeleton", 3D, 0D));

    assertThat(bench.player.totalExperience()).isZero();
  }

  private void killBy(EntityRef killer) {
    TestMob victim = TestMob.spawn(bench.platform, "zombie", 4D, 0D);
    victim.setEquipment(EquipmentSlot.HEAD, FakeItem.tool("iron_helmet", 165).enchant("protection", 2));
    victim.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250).enchant("sharpness", 1));
    victim.setLastDamage(new LastDamage() {
      @Override
      public DamageCause cause() {
        return DamageCause.ENTITY_ATTACK;
      }

      @Override
      public EntityRef damager() {
        return killer;
      }

      @Override
      public double finalDamage() {
        return 5D;
      }
    });
    bench.adapt.post(new EntityDeathEvent(victim, null, killer, killer, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 5));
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
}
