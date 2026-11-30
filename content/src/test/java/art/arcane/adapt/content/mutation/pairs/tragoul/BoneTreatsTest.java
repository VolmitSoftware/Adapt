package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Taming, second ability: Bone Treats heals your wolf with the bone Marrow Armor spends. */
class BoneTreatsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private OverflowHealMob wolf;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillTaming.class));
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    wolf = OverflowHealMob.pet(bench.platform, bench.player, 3D, 3D);
    wolf.setHealth(10D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSpentBoneHealsYourHurtWolfAtTheFirstLevel() {
    bench.ability("tragoul", "taming", AbilitySlot.SECOND, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    assertThat(bench.handler("tragoul", "taming", AbilitySlot.SECOND, BoneTreats.class)).isNotNull();
    bench.player.inventory().addItem(AdaptApi.platform().host().items().create(MarrowSpends.BONE, 4));

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 2D, 0.5D), 8D);

    assertThat(bench.count(MarrowSpends.BONE)).isEqualTo(3);
    assertThat(wolf.health()).isEqualTo(12D);
  }

  @Test
  void theTopLevelHealsMore() {
    bench.ability("tragoul", "taming", AbilitySlot.SECOND, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    bench.player.inventory().addItem(AdaptApi.platform().host().items().create(MarrowSpends.BONE, 4));

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 2D, 0.5D), 8D);

    assertThat(wolf.health()).isEqualTo(14D);
  }

  @Test
  void noBoneSpentMeansNoTreat() {
    bench.ability("tragoul", "taming", AbilitySlot.SECOND, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 2D, 0.5D), 8D);

    assertThat(wolf.health()).isEqualTo(10D);
  }

  @Test
  void aPlayerWhoHasNotLearnedItFeedsNoWolf() {
    bench.kit.mutate("tragoul", "taming");
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    bench.player.inventory().addItem(AdaptApi.platform().host().items().create(MarrowSpends.BONE, 4));

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 2D, 0.5D), 8D);

    assertThat(wolf.health()).isEqualTo(10D);
    assertThat(bench.count(Id.minecraft("bone"))).isEqualTo(3);
  }
}
