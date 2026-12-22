package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeStoneSkin;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Pickaxe, second ability: Deep Kill hardens you with Stone Skin stacks on hits and kills underground. */
class DeepKillTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean mutated;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillPickaxes.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    PickaxeStoneSkin.spend(bench.player);
    bench.close();
  }

  @Test
  void aSwordHitUndergroundAddsOneStack() {
    learn(1);

    bench.kit.hit(bench.player, Kills.zombie(bench, 2.5D, 0.5D), 4D, false);

    assertThat(PickaxeStoneSkin.stacks(bench.player)).isEqualTo(1);
  }

  @Test
  void hitsAboveGroundAddNothing() {
    learn(3);
    bench.player.moveTo(new Loc(bench.world, 0.5D, 90D, 0.5D));

    bench.kit.hit(bench.player, Kills.zombie(bench, 2.5D, 0.5D), 4D, false);
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 1.5D));

    assertThat(PickaxeStoneSkin.stacks(bench.player)).isZero();
  }

  @Test
  void aPickaxeHitWithoutPickbladeAddsNothing() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));

    bench.kit.hit(bench.player, Kills.zombie(bench, 2.5D, 0.5D), 4D, false);

    assertThat(PickaxeStoneSkin.stacks(bench.player)).isZero();
  }

  @Test
  void aKillAddsTheLevelsStacks() {
    learn(1);
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    assertThat(PickaxeStoneSkin.stacks(bench.player)).isEqualTo(3);

    PickaxeStoneSkin.spend(bench.player);
    learn(3);
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 1.5D));

    assertThat(PickaxeStoneSkin.stacks(bench.player)).isEqualTo(7);
  }

  @Test
  void theTierReachesResistanceTwoAtLevelTwoWhateverStoneSkinIs() {
    learn(3);

    for (int i = 0; i < 3; i++) {
      Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D + i));
    }

    assertThat(PickaxeStoneSkin.tier(bench.player)).isEqualTo(2);
    assertThat(bench.player.effect(RESISTANCE).amplifier()).isEqualTo(1);
  }

  @Test
  void theFirstLevelStopsAtResistanceOne() {
    learn(1);

    for (int i = 0; i < 6; i++) {
      Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D + i));
    }

    assertThat(PickaxeStoneSkin.tier(bench.player)).isEqualTo(1);
    assertThat(bench.player.effect(RESISTANCE).amplifier()).isZero();
  }

  @Test
  void aFarmedKillAddsNothing() {
    learn(3);
    FakeLiving farmed = Kills.zombie(bench, 2.5D, 0.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    Kills.kill(bench, farmed);

    assertThat(PickaxeStoneSkin.stacks(bench.player)).isZero();
  }

  @Test
  void anArmorStandAddsNothing() {
    learn(3);
    FakeLiving stand = Kills.healthy(new FakeLiving(Id.minecraft("armor_stand"), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    bench.world.add(stand);

    bench.kit.hit(bench.player, stand, 4D, false);

    assertThat(PickaxeStoneSkin.stacks(bench.player)).isZero();
  }

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("swords", "pickaxe", AbilitySlot.SECOND, level);
    } else {
      bench.ability("swords", "pickaxe", AbilitySlot.SECOND, level);
      mutated = true;
    }
    assertThat(bench.handler("swords", "pickaxe", AbilitySlot.SECOND, DeepKill.class)).isNotNull();
  }
}
