package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Kinetics, second ability: Long Touch roots with spear hits. */
class LongTouchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id SLOWNESS = Id.minecraft("slowness");

  @Test
  void temporalEchoDoesNotCountAsAnotherSpearJab() {
    bench.ability("chronos", "kinetics", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", FrozenMoment.class, 3);
    bench.player.holding(FakeItem.tool("wooden_spear", 50));
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 3.5D, SignatureBench.Y, .5D)) {
      @Override
      public void damage(double amount, EntityRef source) {
        bench.kit.hit(bench.player, this, amount, false);
        super.damage(amount, source);
      }
    });

    bench.kit.hit(bench.player, cow, 1, false);
    double health = cow.health();
    AbilityDamage.deal(cow, .45, bench.player);
    assertThat(cow.health()).isLessThan(health);
    assertThat(cow.hasEffect(SLOWNESS)).isFalse();
    bench.kit.hit(bench.player, cow, 1, false);
    assertThat(cow.effect(SLOWNESS).amplifier()).isEqualTo(10);
  }

  @Test
  void threeSpearHitsRootAtTheFirstLevel() {
    bench.ability("chronos", "kinetics", AbilitySlot.SECOND, 1);
    bench.upgrade("chronos", FrozenMoment.class, 1);
    bench.player.holding(FakeItem.tool("iron_spear", 250));
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    bench.kit.hit(bench.player, zombie, 0.1D, false);
    bench.kit.hit(bench.player, zombie, 0.1D, false);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    bench.kit.hit(bench.player, zombie, 0.1D, false);

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void swordHitsDoNotCount() {
    bench.ability("chronos", "kinetics", AbilitySlot.SECOND, 3);
    bench.upgrade("chronos", FrozenMoment.class, 1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    for (int hit = 0; hit < 6; hit++) {
      bench.kit.hit(bench.player, zombie, 0.1D, false);
    }

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }
}
