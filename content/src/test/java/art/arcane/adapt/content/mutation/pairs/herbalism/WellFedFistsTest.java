package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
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

/** Herbalism leading Unarmed, first ability: Well Fed Fists turns food eaten past full into bare hand damage. */
class WellFedFistsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void breadPastFullAddsDamageToBareHandsAtTheFirstLevel() {
    learn(1);
    bench.player.holding(FakeItem.empty());
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    double base = bench.kit.hit(bench.player, zombie, 2D, false).damage();
    bench.player.setFoodLevel(18);
    eat();

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isCloseTo(base + 0.75D, within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelCountsAllFivePointsFromBread() {
    learn(3);
    bench.player.holding(FakeItem.empty());
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    double base = bench.kit.hit(bench.player, zombie, 2D, false).damage();
    bench.player.setFoodLevel(20);
    eat();

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isCloseTo(base + 2.5D, within(1.0E-9D));
  }

  @Test
  void aMealThatFitsOrAnArmedHandAddsNothing() {
    learn(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    bench.player.holding(FakeItem.empty());
    double bare = bench.kit.hit(bench.player, zombie, 2D, false).damage();
    bench.player.setFoodLevel(10);
    eat();
    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isEqualTo(bare);

    bench.player.holding(FakeItem.tool("iron_sword", 250));
    double armed = bench.kit.hit(bench.player, zombie, 2D, false).damage();
    bench.player.setFoodLevel(20);
    eat();

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isEqualTo(armed);
  }

  @Test
  void aBoostedBareHandHitSendsWarmKnuckleAtTheContactPoint() {
    learn(1);
    bench.player.holding(FakeItem.empty());
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    bench.player.setFoodLevel(18);
    eat();

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      bench.kit.hit(bench.player, zombie, 2D, false);

      assertThat(spy.named("warm_knuckle")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        assertThat(sent.at().y()).isCloseTo(zombie.location().y() + zombie.height() * 0.6D, within(1E-9D));
        assertThat(sent.at().x()).isLessThan(zombie.location().x());
      });
    }
  }

  @Test
  void anArmedHitSendsNothing() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    bench.player.setFoodLevel(18);
    eat();
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      bench.kit.hit(bench.player, zombie, 2D, false);

      assertThat(spy.sent("warm_knuckle")).isFalse();
    }
  }

  @Test
  void warmFlushIsAttachedForTheBuffAndReleasedWhenTheChargeExpires() {
    learn(1);
    bench.player.setFoodLevel(18);
    Glow glow = new Glow();

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      spy.attachWith(glow);
      eat();

      assertThat(spy.named("warm_flush")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        assertThat(sent.attached()).isTrue();
        assertThat(sent.entity()).isSameAs(bench.player);
        assertThat(sent.args().integer("ticks", 0)).isEqualTo(400);
      });
      bench.advance(399);
      assertThat(glow.ended).isFalse();
      bench.advance(2);
      assertThat(glow.ended).isTrue();
    }
  }

  private static final class Glow implements FxAttach {
    private boolean ended;

    @Override
    public void update(FxArgs args) {
    }

    @Override
    public void end() {
      ended = true;
    }

    @Override
    public boolean active() {
      return !ended;
    }
  }

  private void learn(int level) {
    bench.ability("herbalism", "unarmed", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "unarmed", AbilitySlot.FIRST, WellFedFists.class)).isNotNull();
    bench.upgrade("herbalism", IronStomach.class, 1);
  }

  private void eat() {
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, new FakeItem(Id.minecraft("bread"), 1), Hand.MAIN_HAND, null));
  }
}
