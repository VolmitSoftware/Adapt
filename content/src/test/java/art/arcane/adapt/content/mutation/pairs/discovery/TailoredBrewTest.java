package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Brewing, third ability: Tailored Brew makes thrown potions hit studied species harder and right. */
class TailoredBrewTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final Id SKELETON = Id.minecraft("skeleton");
  private static final Id SPIDER = Id.minecraft("spider");
  private static final Id PIG = Id.minecraft("pig");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBrewing.class));
    BrewBench.registries(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("discovery", "brewing", AbilitySlot.THIRD, level);
    assertThat(bench.handler("discovery", "brewing", AbilitySlot.THIRD, TailoredBrew.class)).isNotNull();
    bench.upgrade("discovery", ExplorersLuck.class, 1);
  }

  private void study(Id species) {
    SpeciesNotes.record(PlayerApi.profile(bench.profile), species, 0.1D, 1000D);
  }

  private FakeLiving mob(Id type, boolean undead, double x) {
    FakeLiving mob = bench.world.add(new FakeLiving(type, new Loc(bench.world, x, SignatureBench.Y, 0.5D)));
    mob.trait(EntityTrait.MONSTER);
    if (undead) {
      mob.trait(EntityTrait.UNDEAD);
    }
    mob.setAttributeBase(Attributes.MAX_HEALTH, 40D);
    mob.setHealth(40D);
    bench.platform.host().track(mob);
    return mob;
  }

  private void throwAt(FakeItem potion, LivingRef... targets) {
    BrewBench.splash(bench, potion, new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D), targets);
    bench.advance(2);
  }

  @Test
  void aStudiedSpeciesGetsOneLevelMoreAndTheLongerEffect() {
    learn(1);
    study(ZOMBIE);
    FakeLiving zombie = mob(ZOMBIE, true, 2.5D);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "tailored_brew");

    throwAt(BrewBench.bottle("splash_potion", EffectInstance.of(BrewBench.WEAKNESS, 1800, 0)), zombie);

    assertThat(zombie.effect(BrewBench.WEAKNESS)).satisfies((EffectInstance effect) -> {
      assertThat(effect.amplifier()).isEqualTo(1);
      assertThat(effect.durationTicks()).isEqualTo(2700);
    });
    assertThat(cues).hasSize(2);
  }

  @Test
  void anUnstudiedSpeciesIsLeftToTheVanillaSplash() {
    learn(1);
    study(ZOMBIE);
    FakeLiving pig = mob(PIG, false, 2.5D);

    throwAt(BrewBench.bottle("splash_potion", EffectInstance.of(BrewBench.WEAKNESS, 1800, 0)), pig);

    assertThat(pig.hasEffect(BrewBench.WEAKNESS)).isFalse();
  }

  @Test
  void theDurationGrowsWithTheLevelAndTheAmplifierStopsAtThree() {
    learn(3);
    study(ZOMBIE);
    FakeLiving zombie = mob(ZOMBIE, true, 2.5D);

    throwAt(BrewBench.bottle("splash_potion", EffectInstance.of(BrewBench.WEAKNESS, 1800, 2)), zombie);

    assertThat(zombie.effect(BrewBench.WEAKNESS)).satisfies((EffectInstance effect) -> {
      assertThat(effect.amplifier()).isEqualTo(2);
      assertThat(effect.durationTicks()).isEqualTo(3600);
    });
  }

  @Test
  void healingHurtsAStudiedUndeadCreature() {
    learn(1);
    study(SKELETON);
    FakeLiving skeleton = mob(SKELETON, true, 2.5D);

    throwAt(BrewBench.bottle("splash_potion", EffectInstance.of(BrewBench.INSTANT_HEALTH, 1, 0)), skeleton);

    assertThat(skeleton.health()).isLessThan(40D);
  }

  @Test
  void harmingNeverHealsAStudiedUndeadCreature() {
    learn(1);
    study(SKELETON);
    FakeLiving skeleton = mob(SKELETON, true, 2.5D);
    skeleton.setHealth(30D);

    throwAt(BrewBench.bottle("splash_potion", EffectInstance.of(BrewBench.INSTANT_DAMAGE, 1, 0)), skeleton);

    assertThat(skeleton.health()).isLessThan(30D);
  }

  @Test
  void poisonBecomesWitherOnAStudiedImmuneCreatureAtTheTopLevel() {
    learn(3);
    study(SPIDER);
    FakeLiving spider = mob(SPIDER, false, 2.5D);

    throwAt(BrewBench.bottle("splash_potion", EffectInstance.of(BrewBench.POISON, 900, 0)), spider);

    assertThat(spider.effect(BrewBench.WITHER)).isNotNull();
    assertThat(spider.effect(BrewBench.WITHER).amplifier()).isEqualTo(1);
  }

  @Test
  void poisonStaysPoisonBelowTheTopLevel() {
    learn(2);
    study(SPIDER);
    FakeLiving spider = mob(SPIDER, false, 2.5D);

    throwAt(BrewBench.bottle("splash_potion", EffectInstance.of(BrewBench.POISON, 900, 0)), spider);

    assertThat(spider.hasEffect(BrewBench.WITHER)).isFalse();
    assertThat(spider.effect(BrewBench.POISON).amplifier()).isEqualTo(1);
  }

  @Test
  void playersNeverGetTheBonus() {
    learn(1);
    study(Id.minecraft("player"));
    FakePlayer rival = bench.platform.player("Rival", 2.5D, SignatureBench.Y, 0.5D);

    throwAt(BrewBench.bottle("splash_potion", EffectInstance.of(BrewBench.WEAKNESS, 1800, 0)), rival);

    assertThat(rival.hasEffect(BrewBench.WEAKNESS)).isFalse();
  }
}
