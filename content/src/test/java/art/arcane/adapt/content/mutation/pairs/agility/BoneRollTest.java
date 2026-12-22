package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Trag Oul, third ability: Bone Roll softens a long fall with a bone. */
class BoneRollTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLongFallSpendsABoneToSoftenIt() {
    learn(1);
    bench.player.inventory().setItem(0, new FakeItem(Id.minecraft("bone"), 4));

    EntityDamageEvent fall = AgilityParents.fall(bench, 20F);

    assertThat(fall.damage()).isCloseTo(17D * 0.75D, within(1.0E-9D));
    assertThat(bench.count(Id.minecraft("bone"))).isEqualTo(3);
  }

  @Test
  void aLongFallNoLongerNeedsSneak() {
    learn(3);
    bench.player.setSneaking(false);
    bench.player.inventory().setItem(0, new FakeItem(Id.minecraft("bone"), 1));

    assertThat(AgilityParents.fall(bench, 20F).damage()).isCloseTo(17D * 0.5D, within(1.0E-9D));
  }

  @Test
  void withoutBonesTheFallIsWhole() {
    learn(3);

    assertThat(AgilityParents.fall(bench, 20F).damage()).isEqualTo(17D);
  }

  @Test
  void aFallUntouchableRollsKeepsYourBones() {
    learn(3);
    bench.player.inventory().setItem(0, new FakeItem(Id.minecraft("bone"), 4));

    EntityDamageEvent fall = AgilityParents.fall(bench, 8F);

    assertThat(fall.isCancelled()).isTrue();
    assertThat(bench.count(Id.minecraft("bone"))).isEqualTo(4);
  }

  @Test
  void aRenamedBoneIsNotSpent() {
    learn(3);
    FakeItem named = new FakeItem(Id.minecraft("bone"), 4);
    named.setDisplayName("Lucky Bone");
    bench.player.inventory().setItem(0, named);

    EntityDamageEvent fall = AgilityParents.fall(bench, 20F);

    assertThat(fall.damage()).isEqualTo(17D);
    assertThat(bench.player.inventory().item(0).amount()).isEqualTo(4);
  }

  @Test
  void oneBonePerFall() {
    learn(3);
    bench.player.inventory().setItem(0, new FakeItem(Id.minecraft("bone"), 2));

    AgilityParents.fall(bench, 20F);

    assertThat(bench.count(Id.minecraft("bone"))).isEqualTo(1);
  }

  @Test
  void anExtraChargeOnlyCostsHealthWhenOutOfChargesAndStopsAtTheCap() {
    learn(1);
    Skyrunner sky = AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setHealth(12D);
    AgilityParents.sprintJump(bench);
    assertThat(swap()).isFalse();
    for (int i = 0; i < 2; i++) {
      sky.charges.put(bench.player.uuid(), 0);
      assertThat(swap()).isTrue();
      assertThat(AgilityMoves.airCharges(bench.player)).isOne();
    }
    sky.charges.put(bench.player.uuid(), 0);
    assertThat(swap()).isFalse();
    assertThat(bench.player.health()).isEqualTo(8D);
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
    AgilityParents.sprintJump(bench);
    sky.charges.put(bench.player.uuid(), 0);
    bench.player.setHealth(5D);
    assertThat(swap()).isFalse();
    assertThat(bench.player.health()).isEqualTo(5D);
    bench.player.setHealth(6D);
    assertThat(swap()).isTrue();
    assertThat(bench.player.health()).isEqualTo(4D);
  }

  private boolean swap() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, FakeItem.empty(), FakeItem.empty())).isCancelled();
  }

  private void learn(int level) {
    bench.ability("agility", "tragoul", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
