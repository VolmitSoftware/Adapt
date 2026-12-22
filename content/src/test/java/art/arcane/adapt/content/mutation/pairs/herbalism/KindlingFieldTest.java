package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.EntityCombustByEntityEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KindlingFieldTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private KindlingField ability;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillNether.class));
    ability = (KindlingField) bench.ability("herbalism", "nether", AbilitySlot.THIRD, 1).getSignature();
    bench.upgrade("nether", Brimstone.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void nearbyEnemiesInPlantsIgniteOnceWhileEnemiesOnStoneStaySafe() {
    FakeLiving source = mob(1, "crimson_nylium");
    FakeLiving near = mob(3, "warped_nylium");
    FakeLiving bare = mob(2, "stone");
    FakeLiving far = mob(7, "warped_nylium");
    ignite(source);
    assertThat(near.fireTicks()).isPositive();
    assertThat(near.health()).isEqualTo(near.maxHealth() - 2D);
    assertThat(bare.fireTicks()).isNotPositive();
    assertThat(far.fireTicks()).isNotPositive();

    ability.onTick();
    bench.advance(1);
    assertThat(near.health()).isEqualTo(near.maxHealth() - 2D);
  }

  @Test
  void burningOnBareStoneCannotStartAChain() {
    FakeLiving source = mob(1, "stone");
    FakeLiving near = mob(2, "warped_nylium");
    ignite(source);
    assertThat(near.fireTicks()).isNotPositive();
    assertThat(near.health()).isEqualTo(near.maxHealth());
  }

  private FakeLiving mob(int x, String ground) {
    bench.world.set(x, 60, 2, ground);
    FakeLiving victim = MutationKit.zombie(bench.world, x + 0.5D, 61D, 2.5D);
    victim.trait(EntityTrait.ENEMY);
    return victim;
  }

  private void ignite(FakeLiving source) {
    source.setFireTicks(80);
    ability.on(new EntityCombustByEntityEvent(source, bench.player, 80));
    ability.onTick();
    bench.advance(1);
  }
}
