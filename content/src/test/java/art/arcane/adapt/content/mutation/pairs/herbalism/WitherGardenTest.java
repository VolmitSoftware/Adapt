package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WitherGardenTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private WitherGarden ability;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillNether.class));
    ability = (WitherGarden) bench.ability("herbalism", "nether", AbilitySlot.FIRST, 1).getSignature();
    bench.upgrade("nether", Brimstone.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBurningVictimLeavesThreeRosesAndTheOldTerrainReturns() {
    FakeLiving victim = prepare();
    victim.setFireTicks(60);
    kill(victim);
    assertThat(roses()).isEqualTo(3);
    assertThat(bench.world.blockAt(3, 61, 0).type()).isEqualTo(Id.minecraft("wither_rose"));
    bench.advance(205);
    assertThat(roses()).isZero();
    assertThat(bench.world.blockAt(3, 60, 0).type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void anOrdinaryKillDoesNotCreateARosePatch() {
    kill(prepare());
    assertThat(roses()).isZero();
  }

  @Test
  void aWitheredCreatureCanBloomWithoutBeingOnFire() {
    FakeLiving victim = prepare();
    victim.addEffect(EffectInstance.of(Id.minecraft("wither"), 60, 0));
    kill(victim);
    assertThat(roses()).isEqualTo(3);
  }

  private FakeLiving prepare() {
    for (int x = 1; x <= 5; x++) {
      for (int z = -2; z <= 2; z++) {
        bench.world.set(x, 60, z, "dirt");
      }
    }
    return MutationKit.zombie(bench.world, 3.5D, 61D, 0.5D);
  }

  private void kill(FakeLiving victim) {
    ability.on(new EntityDeathEvent(victim, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }

  private int roses() {
    int count = 0;
    for (int x = 1; x <= 5; x++) {
      for (int z = -2; z <= 2; z++) {
        if (bench.world.blockAt(x, 61, z).type().equals(Id.minecraft("wither_rose"))) {
          count++;
        }
      }
    }
    return count;
  }
}
