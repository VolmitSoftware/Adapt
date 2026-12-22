package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Crafting, second ability: Bone Block Marrow breaks a bone block into nine stronger charges. */
class BoneBlockMarrowTest {
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Deathless armor;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillCrafting.class));
    armor = OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    bench.player.inventory().addItem(AdaptApi.platform().host().items().create(BONE_BLOCK, 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBoneBlockBreaksIntoChargesThatSoakMore() {
    bench.ability("tragoul", "crafting", AbilitySlot.SECOND, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    assertThat(bench.handler("tragoul", "crafting", AbilitySlot.SECOND, BoneBlockMarrow.class)).isNotNull();

    EntityDamageByEntityEvent hit = OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 10D);

    assertThat(hit.damage()).isCloseTo(10D * (1D - (armor.getAbsorbPercent(3) + 0.15D)), within(1.0E-9D));
    assertThat(bench.count(BONE_BLOCK)).isZero();
    assertThat(BoneBlockMarrow.charges(bench.player)).isEqualTo(8);
  }

  @Test
  void aDecoratedBlockDoesNotGiveChargesWhenItCannotBeSpent() {
    bench.ability("tragoul", "crafting", AbilitySlot.SECOND, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    bench.player.inventory().removeItem(BONE_BLOCK, 1);
    ItemRef keepsake = AdaptApi.platform().host().items().create(BONE_BLOCK, 1);
    keepsake.setDisplayName("Keepsake");
    bench.player.inventory().addItem(keepsake);

    EntityDamageByEntityEvent hit = OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 10D);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(BoneBlockMarrow.charges(bench.player)).isZero();
    assertThat(bench.count(BONE_BLOCK)).isOne();
  }

  @Test
  void looseBonesGoFirst() {
    bench.ability("tragoul", "crafting", AbilitySlot.SECOND, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    bench.player.inventory().addItem(AdaptApi.platform().host().items().create(MarrowSpends.BONE, 1));

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 10D);

    assertThat(bench.count(BONE_BLOCK)).isEqualTo(1);
    assertThat(BoneBlockMarrow.charges(bench.player)).isZero();
  }

  @Test
  void aPlayerWhoHasNotLearnedItKeepsTheBlock() {
    bench.kit.mutate("tragoul", "crafting");
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);

    EntityDamageByEntityEvent hit = OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 10D);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(bench.count(BONE_BLOCK)).isEqualTo(1);
  }
}
