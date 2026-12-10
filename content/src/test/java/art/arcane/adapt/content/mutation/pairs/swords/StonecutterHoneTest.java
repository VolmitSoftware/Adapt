package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectStonecutterSavant;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Architect, third ability: Stonecutter Hone grinds the ritual on a carried stonecutter. */
class StonecutterHoneTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillArchitect.class);
    swords.bench.player.setLevel(10);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSneakingUseInTheAirSharpensForAnExtraLevel() {
    swords.ability("architect", AbilitySlot.THIRD, 1);
    swords.bench.handler("swords", "architect", AbilitySlot.THIRD, StonecutterHone.class);
    SwordsWhetstoneRitual ritual = swords.ritual(1);
    savant();

    use();

    assertThat(ritual.sharpened(swords.bench.player)).isTrue();
    assertThat(swords.bench.player.level()).isEqualTo(7);
  }

  @Test
  void theTopLevelSharpensLonger() {
    swords.ability("architect", AbilitySlot.THIRD, 3);
    SwordsWhetstoneRitual ritual = swords.ritual(1);
    savant();
    long own = ritual.getBuffDurationTicks(1) * 50L;

    use();

    assertThat(ritual.sharpUntil.get(swords.bench.player.uuid()) - System.currentTimeMillis()).isGreaterThan(own);
  }

  @Test
  void withoutAStonecutterCarriedNothingHappens() {
    swords.ability("architect", AbilitySlot.THIRD, 3);
    SwordsWhetstoneRitual ritual = swords.ritual(1);
    swords.learn("architect", ArchitectStonecutterSavant.ID, ArchitectStonecutterSavant.class, 1);

    use();

    assertThat(ritual.sharpened(swords.bench.player)).isFalse();
    assertThat(swords.bench.player.level()).isEqualTo(10);
  }

  @Test
  void aSneakingUsePaperPostsOnADeniedBlockStillSharpens() {
    swords.ability("architect", AbilitySlot.THIRD, 1);
    SwordsWhetstoneRitual ritual = swords.ritual(1);
    savant();
    swords.bench.player.setSneaking(true);

    swords.bench.adapt.post(Clicks.onDeniedBlock(swords.bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

    assertThat(ritual.sharpened(swords.bench.player)).isTrue();
  }

  @Test
  void aDeniedItemUseOnADeniedBlockDoesNotSharpen() {
    swords.ability("architect", AbilitySlot.THIRD, 1);
    SwordsWhetstoneRitual ritual = swords.ritual(1);
    savant();
    swords.bench.player.setSneaking(true);

    swords.bench.adapt.post(Clicks.onDeniedBlock(swords.bench.player, Hand.MAIN_HAND, UseResult.DENY));

    assertThat(ritual.sharpened(swords.bench.player)).isFalse();
  }

  private void savant() {
    swords.learn("architect", ArchitectStonecutterSavant.ID, ArchitectStonecutterSavant.class, 1);
    swords.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("stonecutter"), 1));
  }

  private void use() {
    swords.bench.player.setSneaking(true);
    swords.bench.adapt.post(new PlayerInteractEvent(swords.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        swords.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
