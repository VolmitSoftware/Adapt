package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Seaborne, second ability: Fish Bones lets Marrow Armor spend fish while you are wet. */
class FishBonesTest {
  private static final Id COD = Id.minecraft("cod");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Deathless armor;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillSeaborne.class));
    armor = OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    bench.player.inventory().addItem(AdaptApi.platform().host().items().create(COD, 2));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFishSoftensHalfAsMuchAsABoneAtTheFirstLevel() {
    bench.ability("tragoul", "seaborne", AbilitySlot.SECOND, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    assertThat(bench.handler("tragoul", "seaborne", AbilitySlot.SECOND, FishBones.class)).isNotNull();
    bench.player.setInWater(true);

    EntityDamageByEntityEvent hit = OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 10D);

    assertThat(hit.damage()).isCloseTo(10D * (1D - (armor.getAbsorbPercent(3) * 0.5D)), within(1.0E-9D));
    assertThat(bench.count(COD)).isEqualTo(1);
  }

  @Test
  void offhandFishCannotPayForAHitAndRemainInTheHand() {
    bench.ability("tragoul", "seaborne", AbilitySlot.SECOND, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    bench.player.setInWater(true);
    bench.player.inventory().removeItem(COD, 2);
    bench.player.inventory().setOffHand(AdaptApi.platform().host().items().create(COD, 1));

    EntityDamageByEntityEvent hit = OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 10D);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(bench.player.inventory().offHand().amount()).isOne();
  }

  @Test
  void aDryPlayerKeepsTheFish() {
    bench.ability("tragoul", "seaborne", AbilitySlot.SECOND, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);

    EntityDamageByEntityEvent hit = OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 10D);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(bench.count(COD)).isEqualTo(2);
  }

  @Test
  void bonesAreSpentBeforeFish() {
    bench.ability("tragoul", "seaborne", AbilitySlot.SECOND, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    bench.player.setInWater(true);
    bench.player.inventory().addItem(AdaptApi.platform().host().items().create(MarrowSpends.BONE, 1));

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 10D);

    assertThat(bench.count(COD)).isEqualTo(2);
    assertThat(bench.count(MarrowSpends.BONE)).isZero();
  }
}
