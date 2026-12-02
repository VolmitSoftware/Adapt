package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Brewing, first ability: Flask Axe carries an off hand potion on a throw. */
class FlaskAxeTest {
  private static final Id AXE = Id.minecraft("iron_axe");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aThrowTakesOnePotionAndAddsToTheThrowCooldown() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 1);
    axes.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("splash_potion"), 2));

    throwAxe();

    assertThat(axes.bench.player.inventory().offHand().amount()).isEqualTo(1);
    assertThat(axes.bench.player.cooldownTicks(AXE)).isEqualTo(40);
  }

  @Test
  void theTopLevelAddsNoCooldownAndKeepsTheFullTime() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 3);
    axes.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("lingering_potion"), 1));

    throwAxe();

    assertThat(axes.bench.player.inventory().offHand().isEmpty()).isTrue();
    assertThat(axes.bench.player.cooldownTicks(AXE)).isZero();
  }

  @Test
  void aCarriedPotionsOwnEffectsAreShortened() {
    ItemRef potion = FakeItem.of("splash_potion");
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(Id.minecraft("speed"), 200, 1))));

    ItemRef carried = FlaskAxe.shortened(potion, 0.5D);

    assertThat(carried.potionContents().orElseThrow().customEffects().get(0).durationTicks()).isEqualTo(100);
  }

  @Test
  void aThrowWithoutAPotionTakesNothing() {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 1);
    axes.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("potion"), 1));

    throwAxe();

    assertThat(axes.bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @Test
  void aThrowThatNeverLandsHandsThePotionBack() throws Exception {
    axes.bench.ability("axes", "brewing", AbilitySlot.FIRST, 1);
    axes.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("splash_potion"), 1));

    ProjectileRef ball = throwAxe();
    assertThat(axes.bench.player.inventory().offHand().isEmpty()).isTrue();
    ball.remove();
    axes.bench.advance(20);

    assertThat(axes.bench.count(Id.minecraft("splash_potion"))).isEqualTo(1);
    assertThat(Tracked.size(axes.bench.handler("axes", "brewing", AbilitySlot.FIRST, FlaskAxe.class), "flasks")).isZero();
  }

  private ProjectileRef throwAxe() {
    ProjectileRef ball = axes.thrown("iron_axe");
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    return ball;
  }
}
