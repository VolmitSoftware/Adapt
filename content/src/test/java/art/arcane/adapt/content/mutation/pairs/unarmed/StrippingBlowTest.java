package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Enchanting, first ability: Stripping Blow strips experience out of a mob with the finisher. */
class StrippingBlowTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillEnchanting.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private StrippingBlow learn(int level) {
    bench.ability("unarmed", "enchanting", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "enchanting", AbilitySlot.FIRST, StrippingBlow.class);
  }

  private int experience() {
    return bench.world.experience().stream().mapToInt(Integer::intValue).sum();
  }

  @Test
  void aFinisherOnAPlainMobDropsFiveExperienceAtTheFirstLevel() {
    learn(1);

    moves.finish(zombie, 1);

    assertThat(experience()).isEqualTo(5);
  }

  @Test
  void theTopLevelDropsFifteen() {
    learn(3);

    moves.finish(zombie, 1);

    assertThat(experience()).isEqualTo(15);
  }

  @Test
  void anOrdinaryComboHitDropsNothing() {
    learn(3);

    moves.combo(zombie, 1, 3);

    assertThat(bench.world.experience()).isEmpty();
  }

  @Test
  void aSecondFinisherOnTheSameMobDropsNothing() throws ReflectiveOperationException {
    learn(1);
    moves.finish(zombie, 1);
    UnbrokenCombo combo = bench.upgrade("unarmed", UnbrokenCombo.class, 1);
    Field finisherCooldown = UnbrokenCombo.class.getDeclaredField("finisherCooldown");
    finisherCooldown.setAccessible(true);
    ((Cooldowns) finisherCooldown.get(combo)).clear(bench.player.uuid());

    moves.finish(zombie, 1);

    assertThat(experience()).isEqualTo(5);
  }

  @Test
  void aFarmedMobDropsNothing() {
    learn(3);
    bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.SPAWNER));

    moves.finish(zombie, 1);

    assertThat(bench.world.experience()).isEmpty();
  }

  @Test
  void theStrippedExperienceIsMarkedWhereTheBlowLanded() {
    learn(1);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      moves.finish(zombie, 1);

      assertThat(spy.named("stripping")).singleElement().satisfies((UnarmedCueSpy.Sent strip) -> {
        assertThat(strip.at()).isEqualTo(FxAnchors.contact(zombie, bench.player.location()));
        assertThat(strip.args().has("direction")).isTrue();
      });
    }
  }
}
