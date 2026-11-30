package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Taming, first ability: Pack Combo shares combo stacks with your pets. */
class PackComboTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillTaming.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private PackCombo learn(int level) {
    bench.ability("unarmed", "taming", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "taming", AbilitySlot.FIRST, PackCombo.class);
  }

  private FakeLiving wolf() {
    FakeLiving wolf = bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));
    wolf.setTameOwner(bench.player.uuid());
    return wolf;
  }

  private double bite(FakeLiving wolf) {
    return bench.adapt.post(new EntityDamageByEntityEvent(zombie, wolf, wolf, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY)).damage();
  }

  @Test
  void threeStacksLiftAPetsBiteTwelvePercentAtTheFirstLevel() {
    learn(1);
    FakeLiving wolf = wolf();

    moves.combo(zombie, 1, 3);

    assertThat(bite(wolf)).isCloseTo(11.2D, within(1.0E-6D));
  }

  @Test
  void theTopLevelLiftsTenPercentAStack() {
    learn(3);
    FakeLiving wolf = wolf();

    moves.combo(zombie, 1, 2);

    assertThat(bite(wolf)).isCloseTo(12D, within(1.0E-6D));
  }

  @Test
  void withoutPetsNearbyNothingIsLifted() {
    learn(3);
    FakeLiving stray = bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));

    moves.combo(zombie, 1, 3);

    assertThat(bite(stray)).isEqualTo(10D);
  }
}
