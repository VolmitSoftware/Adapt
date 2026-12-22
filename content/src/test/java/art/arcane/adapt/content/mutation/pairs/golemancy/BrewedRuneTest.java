package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BrewedRuneTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillBrewing.class;
  }

  @Override
  String partner() {
    return "brewing";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aPotionGivenToYourGolemStaysOnItNearYou() {
    learn(1);
    BrewedRune brewed = handler(BrewedRune.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.of(Id.minecraft("swiftness")));
    bench.player.holding(potion);
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(1.5D, 62D, 0.5D)));
    golem.mob().removeEffect(Id.minecraft("speed"));
    brewed.refresh(bench.player);
    bench.advance(2);

    assertThat(golem.mob().hasEffect(Id.minecraft("speed"))).isTrue();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void aPotionGolemsCannotKeepIsRefusedWithAReason() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.of(Id.minecraft("poison")));
    bench.player.holding(potion);
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(1.5D, 62D, 0.5D)));

    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Golems can't keep that potion"));
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("potion"));
  }

  @Test
  void aPlainClickBrewsNothing() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.of(Id.minecraft("swiftness")));
    bench.player.holding(potion);

    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(1.5D, 62D, 0.5D)));

    assertThat(golem.mob().hasEffect(Id.minecraft("speed"))).isFalse();
  }

  @Test
  void levelOneKeepsTheBrewAtEffectLevelOne() {
    assertThat(keptAmplifier(1)).isZero();
  }

  @Test
  void theTopLevelKeepsTheBrewAtEffectLevelTwo() {
    assertThat(keptAmplifier(3)).isEqualTo(1);
  }

  private int keptAmplifier(int level) {
    learn(level);
    BrewedRune brewed = handler(BrewedRune.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 0.5D);
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.of(Id.minecraft("strength")));
    bench.player.holding(potion);
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(1.5D, 62D, 0.5D)));
    golem.mob().removeEffect(Id.minecraft("strength"));
    brewed.refresh(bench.player);
    bench.advance(2);

    return golem.mob().effect(Id.minecraft("strength")).amplifier();
  }
}
