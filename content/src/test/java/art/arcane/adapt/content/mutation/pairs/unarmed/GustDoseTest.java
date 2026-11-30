package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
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

/** Unarmed leading Brewing, third ability: Gust Dose blows a potion cloud forward. */
class GustDoseTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillBrewing.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private GustDose learn(int level) {
    bench.ability("unarmed", "brewing", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "brewing", AbilitySlot.THIRD, GustDose.class);
  }

  private FakeEntity cloud(String potion) {
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"),
        new Loc(bench.world, 0.5D, SignatureBench.Y, 1.5D)));
    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft(potion), List.of(), List.of()));
    return cloud;
  }

  @Test
  void aClapBlowsTheCloudForwardAndDosesTheThrownMobAtTheFirstLevel() {
    learn(1);
    FakeEntity cloud = cloud("poison");

    moves.clap();
    bench.advance(3);

    assertThat(cloud.location().z()).isGreaterThan(5D);
    assertThat(zombie.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(60);
  }

  @Test
  void theTopLevelDosesForEightSeconds() {
    learn(3);
    cloud("long_weakness");

    moves.clap();
    bench.advance(3);

    assertThat(zombie.effect(Id.minecraft("weakness")).durationTicks()).isEqualTo(160);
  }

  @Test
  void withoutACloudNothingIsBlown() {
    learn(3);

    moves.clap();
    bench.advance(3);

    assertThat(zombie.hasEffect(Id.minecraft("poison"))).isFalse();
    assertThat(bench.player.heardSounds()).isEmpty();
  }
}
