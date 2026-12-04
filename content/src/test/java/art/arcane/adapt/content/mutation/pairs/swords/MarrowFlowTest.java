package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Trag'Oul, third ability: Marrow Flow keeps Blade Flow through a hit the bones take. */
class MarrowFlowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAbsorbedHitKeepsOneStackAtTheFirstLevel() {
    bench.ability("swords", "tragoul", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("swords", "tragoul", AbilitySlot.THIRD, MarrowFlow.class)).isNotNull();
    flowWithBones(true);

    hurt();
    bench.advance(2);

    assertThat(SwordsKit.flowStacks(bench.player)).isEqualTo(1);
  }

  @Test
  void theTopLevelKeepsEveryStack() {
    bench.ability("swords", "tragoul", AbilitySlot.THIRD, 3);
    flowWithBones(true);

    hurt();
    bench.advance(2);

    assertThat(SwordsKit.flowStacks(bench.player)).isEqualTo(3);
  }

  @Test
  void aHitTheBonesDidNotTakeEndsTheFlow() {
    bench.ability("swords", "tragoul", AbilitySlot.THIRD, 3);
    flowWithBones(false);

    hurt();
    bench.advance(2);

    assertThat(SwordsKit.flowStacks(bench.player)).isZero();
  }

  @Test
  void itNamesMarrowArmorAsWhatItNeeds() {
    bench.ability("swords", "tragoul", AbilitySlot.THIRD, 1);

    assertThat(bench.handler("swords", "tragoul", AbilitySlot.THIRD, MarrowFlow.class).getRequired())
        .contains(TragoulMarrowArmor.ID);
  }

  private void flowWithBones(boolean bones) {
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.upgrade("swords", TempestFlow.class, 1);
    bench.upgrade("tragoul", Deathless.class, 1);
    if (bones) {
      bench.player.inventory().addItem(new FakeItem(Id.minecraft("bone"), 8));
    }
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);
    for (int i = 0; i < 3; i++) {
      bench.kit.hit(bench.player, foe, 2D, false);
    }
    assertThat(SwordsKit.flowStacks(bench.player)).isEqualTo(3);
  }

  private void hurt() {
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 6D,
        FinalDamage.IDENTITY));
  }
}
