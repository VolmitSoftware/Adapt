package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Pickaxe, third ability: Miner's Lunch gives Haste for glow berries eaten underground. */
class MinersLunchTest {
  private static final Id HASTE = Id.minecraft("haste");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void glowBerriesBelowSeaLevelGiveHasteOne() {
    learn(1);

    HerbalismG3Tests.eat(bench, "glow_berries", 2);

    assertThat(bench.player.effect(HASTE).amplifier()).isZero();
    assertThat(bench.player.effect(HASTE).durationTicks()).isEqualTo(900);
    assertThat(bench.player.heardSounds()).doesNotContain(Id.minecraft("block.amethyst_block.chime"));
  }

  @Test
  void hasteIsGrantedWithoutParticles() {
    learn(1);

    HerbalismG3Tests.eat(bench, "glow_berries", 2);

    assertThat(bench.player.effect(HASTE).particles()).isFalse();
  }

  @Test
  void theCueIsOnThePlayerEntityAndAMainHandBerrySendsNoPick() {
    learn(1);

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      HerbalismG3Tests.eat(bench, "glow_berries", 2);

      assertThat(spy.named("miners_lunch")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        assertThat(sent.entity()).isSameAs(bench.player);
        assertThat(sent.args().flag("off")).isFalse();
        assertThat(sent.args().has("pick")).isFalse();
      });
    }
  }

  @Test
  void offHandBerryWithPickaxeSendsPick() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      bench.adapt.post(new PlayerItemConsumeEvent(bench.player, new FakeItem(Id.minecraft("glow_berries"), 1),
          Hand.OFF_HAND, null));
      bench.advance(4);

      assertThat(spy.named("miners_lunch")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        assertThat(sent.args().flag("off")).isTrue();
        assertThat(sent.args().id("pick", null)).isEqualTo(Id.minecraft("iron_pickaxe"));
      });
      assertThat(bench.player.heardSounds()).contains(Id.minecraft("block.stone.hit"));
    }
  }

  @Test
  void theTopLevelGivesHasteTwoForLonger() {
    learn(3);

    HerbalismG3Tests.eat(bench, "glow_berries", 2);

    assertThat(bench.player.effect(HASTE).amplifier()).isEqualTo(1);
    assertThat(bench.player.effect(HASTE).durationTicks()).isEqualTo(3600);
  }

  @Test
  void aboveSeaLevelOrOtherFoodGivesNothing() {
    learn(3);
    HerbalismG3Tests.eat(bench, "bread", 2);
    bench.player.moveTo(new Loc(bench.world, 0.5D, 80D, 0.5D));
    HerbalismG3Tests.eat(bench, "glow_berries", 2);

    assertThat(bench.player.hasEffect(HASTE)).isFalse();
  }

  private void learn(int level) {
    bench.ability("herbalism", "pickaxe", AbilitySlot.THIRD, level);
    assertThat(bench.handler("herbalism", "pickaxe", AbilitySlot.THIRD, MinersLunch.class)).isNotNull();
    bench.upgrade("herbalism", IronStomach.class, 1);
  }
}
