package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Taming, first ability: Fetch the Hatchet sends a wolf for a thrown axe and marks its target. */
class FetchTheHatchetTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void bitesBuildShredAndTheNextBitePinsTheTarget() {
    axes.bench.ability("axes", "taming", AbilitySlot.FIRST, 3);
    axes.bench.kit.learn("axes", "taming", AbilitySlot.SECOND, 3);
    axes.learn("axes", Worldsplitter.ID, Worldsplitter.class, 1);
    SunderingCleave cleave = axes.learn("axes", SunderingCleave.ID, SunderingCleave.class, 3);
    AxesMob wolf = AxesMob.pet(axes.bench.platform, axes.bench.player, 2.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 12D);
    assertThat(bite(wolf, zombie)).isEqualTo(5D);
    assertThat(cleave.stacks(axes.bench.player, zombie)).isEqualTo(1);
    assertThat(bite(wolf, zombie)).isGreaterThanOrEqualTo(6D);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(bite(wolf, zombie)).isEqualTo(8.75D);
  }

  private double bite(AxesMob wolf, FakeLiving target) {
    return axes.bench.adapt.post(new EntityDamageByEntityEvent(target, wolf, wolf, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 5D, false, FinalDamage.IDENTITY)).damage();
  }

  @Test
  void aWolfFetchesTheAxeAndHuntsWhatItHit() {
    axes.bench.ability("axes", "taming", AbilitySlot.FIRST, 1);
    AxesMob wolf = AxesMob.pet(axes.bench.platform, axes.bench.player, 2.5D, 0.5D);
    AxesMob cat = AxesMob.pet(axes.bench.platform, axes.bench.player, -4.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 8.5D);

    axes.land(axes.stamped(8D), zombie);

    assertThat(cat.target()).isSameAs(zombie);
    assertThat(wolf.pathedTo()).isNotNull();
    axes.bench.advance(100);
    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_axe"));
  }

  @Test
  void theFallbackMarkIsAGlowingEffectThatExpiresByItself() {
    axes.bench.ability("axes", "taming", AbilitySlot.FIRST, 1);
    AxesMob.pet(axes.bench.platform, axes.bench.player, 2.5D, 0.5D);
    AxesMob.pet(axes.bench.platform, axes.bench.player, -4.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 8.5D);

    axes.land(axes.stamped(8D), zombie);

    assertThat(zombie.isGlowing()).isFalse();
    assertThat(zombie.effect(Id.minecraft("glowing")).durationTicks()).isEqualTo(80);
  }

  @Test
  void aWolfBeyondTheFirstLevelRangeStaysPut() {
    axes.bench.ability("axes", "taming", AbilitySlot.FIRST, 1);
    AxesMob wolf = AxesMob.pet(axes.bench.platform, axes.bench.player, 14.5D, 0.5D);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aStrangersWolfIgnoresTheAxe() {
    axes.bench.ability("axes", "taming", AbilitySlot.FIRST, 3);
    AxesMob wolf = AxesMob.animal(axes.bench.platform, Id.minecraft("wolf"), 2.5D, 0.5D);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));

    assertThat(wolf.pathedTo()).isNull();
  }
}
