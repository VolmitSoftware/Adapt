package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Axes, third ability: Honeyed Edge coats what the cleave hits and holds the heavily shredded. */
class HoneyedEdgeTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id COAT = Id.adapt("herbalism/honeyed_edge");

  @TempDir
  Path data;

  private HerbalismAxesBench pair;

  @BeforeEach
  void start() {
    pair = new HerbalismAxesBench(data);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  private static boolean coated(LivingRef mob) {
    return mob.modifier(Attributes.KNOCKBACK_RESISTANCE, COAT) != null;
  }

  @Test
  void aCleaveCoatsEveryCreatureItHitsAndSendsTheCue() {
    pair.learn(AbilitySlot.THIRD, 1, HoneyedEdge.class);
    FakeLiving primary = pair.zombie(0.5D, 2.5D);
    FakeLiving beside = pair.zombie(1.1D, 2.5D);

    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      pair.swing(primary);

      assertThat(cues.named(HoneyedEdge.CUE)).hasSize(2);
      assertThat(cues.named(HoneyedEdge.CUE).get(0).args().integer("ticks", 0)).isEqualTo(60);
    }
    for (FakeLiving mob : List.of(primary, beside)) {
      EffectInstance slow = mob.effect(SLOWNESS);
      assertThat(slow).isNotNull();
      assertThat(slow.amplifier()).isEqualTo(1);
      assertThat(slow.durationTicks()).isEqualTo(60);
      assertThat(coated(mob)).isTrue();
      assertThat(mob.attributeValue(Attributes.JUMP_STRENGTH)).isZero();
    }
  }

  @Test
  void theCoatLastsLongerAtTheThirdLevelAndWearsOff() {
    pair.learn(AbilitySlot.THIRD, 3, HoneyedEdge.class);
    FakeLiving zombie = pair.zombie(0.5D, 2.5D);

    pair.swing(zombie);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(100);

    pair.bench.advance(101);
    assertThat(coated(zombie)).isFalse();
    assertThat(zombie.attributeValue(Attributes.JUMP_STRENGTH)).isEqualTo(1D);
  }

  @Test
  void aMobAtThreeShredStacksIsStuckFastOncePerCoat() {
    pair.learn(AbilitySlot.THIRD, 1, HoneyedEdge.class);
    FakeLiving zombie = pair.zombie(0.5D, 2.5D);
    pair.cleave.applyStacks(pair.bench.player, zombie, 3, 400L);

    pair.swing(zombie);
    pair.bench.advance(1);
    assertThat(Roots.rooted(zombie)).isTrue();

    Roots.release(zombie);
    pair.swing(zombie);
    pair.bench.advance(1);
    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void aLightlyShreddedMobIsOnlySlowed() {
    pair.learn(AbilitySlot.THIRD, 3, HoneyedEdge.class);
    FakeLiving zombie = pair.zombie(0.5D, 2.5D);

    pair.swing(zombie);
    pair.bench.advance(1);

    assertThat(coated(zombie)).isTrue();
    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void bossesAreSlowedOnly() {
    pair.learn(AbilitySlot.THIRD, 3, HoneyedEdge.class);
    FakeLiving wither = pair.mob("wither", 0.5D, 2.5D, EntityTrait.MONSTER, EntityTrait.ENEMY, EntityTrait.BOSS);
    pair.cleave.applyStacks(pair.bench.player, wither, 3, 400L);

    pair.swing(wither);
    pair.bench.advance(1);

    assertThat(wither.effect(SLOWNESS).amplifier()).isZero();
    assertThat(coated(wither)).isFalse();
    assertThat(Roots.rooted(wither)).isFalse();
  }

  @Test
  void playersAreSlowedBrieflyAndCanStillJump() {
    pair.learn(AbilitySlot.THIRD, 3, HoneyedEdge.class);
    FakePlayer rival = pair.other("Rival", 0.5D, 2.5D);

    pair.swing((FakeLiving) rival);
    pair.bench.advance(1);

    EffectInstance slow = rival.effect(SLOWNESS);
    assertThat(slow).isNotNull();
    assertThat(slow.amplifier()).isZero();
    assertThat(slow.durationTicks()).isEqualTo(30);
    assertThat(coated(rival)).isFalse();
    assertThat(rival.modifier(Attributes.JUMP_STRENGTH, COAT)).isNull();
    assertThat(Roots.rooted(rival)).isFalse();
  }

  @Test
  void aCoatIsNotLaidAgainWithinTwoSeconds() {
    pair.learn(AbilitySlot.THIRD, 1, HoneyedEdge.class);
    FakeLiving zombie = pair.zombie(0.5D, 2.5D);
    pair.swing(zombie);
    zombie.removeEffect(SLOWNESS);

    pair.swing(zombie);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();

    pair.bench.advance(40);
    pair.swing(zombie);
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aVillagerInTheArcIsLeftAlone() {
    pair.learn(AbilitySlot.THIRD, 3, HoneyedEdge.class);
    FakeLiving villager = pair.mob("villager", 0.5D, 2.5D, EntityTrait.VILLAGER);

    pair.swing(villager);

    assertThat(villager.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void worldsplitterReturnStrikesCoat() {
    HoneyedEdge honey = pair.learn(AbilitySlot.THIRD, 2, HoneyedEdge.class);
    FakeLiving zombie = pair.zombie(5D, 6D);

    honey.struck(pair.bench.player, List.of(zombie));

    assertThat(coated(zombie)).isTrue();
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(80);
  }

  @Test
  void withoutAJumpAttributeTheSlowIsOneStepStronger() {
    pair.learn(AbilitySlot.THIRD, 1, HoneyedEdge.class);
    FakeLiving zombie = pair.zombie(0.5D, 2.5D);
    zombie.withoutAttributes(Attributes.JUMP_STRENGTH);

    pair.swing(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(2);
  }
}
