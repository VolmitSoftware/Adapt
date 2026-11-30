package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Taming, first ability: Pet Tonic keeps your brews from hurting your pets and stretches helpful ones. */
class PetTonicTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillTaming.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aHarmfulSplashOfYoursGivesYourPetNothing() {
    bench.ability("brewing", "taming", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "taming", AbilitySlot.FIRST, PetTonic.class);
    FakeLiving wolf = BrewTestKit.pet(bench, 2.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), wolf.location(), wolf);
    EntityPotionEffectEvent poison = effect(wolf, EffectInstance.of(BrewTestKit.POISON, 900, 0));

    assertThat(poison.isCancelled()).isTrue();
  }

  @Test
  void aHelpfulSplashLastsThreeTimesAsLongOnYourPetAtTheTopLevel() {
    bench.ability("brewing", "taming", AbilitySlot.FIRST, 3);
    FakeLiving wolf = BrewTestKit.pet(bench, 2.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "swiftness"), wolf.location(), wolf);
    effect(wolf, EffectInstance.of(BrewTestKit.SPEED, 1000, 0));
    bench.advance(1);

    assertThat(wolf.effect(BrewTestKit.SPEED).durationTicks()).isEqualTo(3000);
  }

  @Test
  void aWildWolfIsLeftToTheSplash() {
    bench.ability("brewing", "taming", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);

    assertThat(effect(zombie, EffectInstance.of(BrewTestKit.POISON, 900, 0)).isCancelled()).isFalse();
  }

  private EntityPotionEffectEvent effect(FakeLiving target, EffectInstance effect) {
    return bench.adapt.post(new EntityPotionEffectEvent(target, effect.type(), null, effect,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_SPLASH));
  }
}
