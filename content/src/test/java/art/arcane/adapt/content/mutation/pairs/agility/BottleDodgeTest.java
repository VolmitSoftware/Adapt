package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.testkit.FakeProjectile;
import java.util.HashMap;
import java.util.Map;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Brewing, third ability: Bottle Dodge dodges thrown potions while sprinting. */
class BottleDodgeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSprintingPlayerDodgesSomeSplashes() {
    learn(1);
    bench.player.setSprinting(true);

    int dodged = 0;
    for (int splash = 0; splash < 400; splash++) {
      dodged += splash().isCancelled() ? 1 : 0;
    }

    assertThat(dodged).isBetween(50, 150);
  }

  @Test
  void aWalkingPlayerTakesEverySplash() {
    learn(3);

    for (int splash = 0; splash < 50; splash++) {
      assertThat(splash().isCancelled()).isFalse();
    }
  }

  private PotionSplashEvent splash() {
    FakeProjectile bottle = bench.world.add(new FakeProjectile(Id.minecraft("splash_potion"), bench.player.location()));
    Map<LivingRef, Double> affected = new HashMap<>();
    affected.put(bench.player, 1D);
    return bench.adapt.post(new PotionSplashEvent(bottle, FakeItem.of("splash_potion"),
        List.of(EffectInstance.of(Id.minecraft("slowness"), 100, 0)), affected));
  }

  private void learn(int level) {
    bench.ability("agility", "brewing", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
