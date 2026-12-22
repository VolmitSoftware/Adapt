package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRegen;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** What the reworked Hunter effects send: where each cue sits and the arguments its drawing reads. */
class HunterRowCuesTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private HunterGolems golems;

  @AfterEach
  void stop() {
    if (golems != null) {
      golems.close();
    }
    if (hunter != null) {
      hunter.close();
    }
  }

  private void floor(int x, int z) {
    hunter.bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("stone"));
  }

  @Test
  void aBoostedBigGameHitRidesTheBodyWithItsNearFace() {
    hunter = new HunterBench(data, "ranged", SkillRanged.class);
    hunter.parent("hunter", HunterBigGameHunter.ID, HunterBigGameHunter.class, 3);
    List<AdaptEffectEvent> hits = hunter.cues(HunterFidelity.CUE_BIG_GAME);
    HunterMob ravager = hunter.mob("ravager", 0.5D, 3.5D);

    hunter.hit(ravager, 2D);

    assertThat(hits).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.entity()).isSameAs(ravager);
      FxArgs args = event.args();
      assertThat(args.number("mid", 0D)).isCloseTo(ravager.height() * 0.5D, within(1.0E-9D));
      assertThat(args.number("half_width", 0D)).isCloseTo(ravager.width() * 0.5D, within(1.0E-9D));
      assertThat(args.vector("direction", Vec3.ZERO)).isEqualTo(new Vec3(0D, 0D, 3D));
    });
  }

  @Test
  void aBigGameKillFallsOnceOnTheGroundUnderTheCarcass() {
    hunter = new HunterBench(data, "ranged", SkillRanged.class);
    hunter.parent("hunter", HunterBigGameHunter.ID, HunterBigGameHunter.class, 3);
    floor(0, 3);
    List<AdaptEffectEvent> falls = hunter.cues(HunterFidelity.CUE_BIG_GAME_FALL);
    HunterMob ravager = hunter.mob("ravager", 0.5D, 3.5D);

    hunter.kill(ravager);

    assertThat(falls).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.type()).isEqualTo(AdaptEffectEvent.Type.CUE);
      assertThat(event.location()).isNotNull();
      assertThat(event.location().y()).isEqualTo(SignatureBench.Y);
    });
  }

  @Test
  void regenIsACueOnTheHealedPlayer() {
    hunter = new HunterBench(data, "ranged", SkillRanged.class);
    hunter.parent("hunter", HunterRegen.ID, HunterRegen.class, 1);
    List<AdaptEffectEvent> regens = hunter.cues(HunterFidelity.CUE_REGEN);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(regens).singleElement().satisfies((AdaptEffectEvent event) -> assertThat(event.entity()).isSameAs(hunter.bench.player));
    assertThat(hunter.bench.player.effect(Id.minecraft("regeneration")).particles()).isFalse();
  }

  @Test
  void aSharedInstinctLightsEachGolemForTheShareTimeAndClicksForTheFirstThree() {
    hunter = new HunterBench(data, "golemancy", SkillGolemancy.class);
    golems = new HunterGolems(hunter);
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    for (int index = 0; index < 4; index++) {
      golems.golem(2.5D + index, 0.5D, GolemCoreType.GUARDIAN);
    }
    List<AdaptEffectEvent> lit = hunter.cues(HunterPairCues.SHARED_INSTINCT);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(lit).hasSize(4);
    assertThat(lit).allSatisfy((AdaptEffectEvent event) -> {
      assertThat(event.args().integer("ticks", 0)).isEqualTo(70);
      assertThat(event.args().text("body", "")).isEqualTo("iron");
    });
    assertThat(lit.stream().filter((AdaptEffectEvent event) -> event.args().flag("quiet")).count()).isEqualTo(1L);
  }

  @Test
  void theEdgedArrowCarriesItsTrailAndThePinStandsTheShaftOnTheShootersSide() {
    hunter = new HunterBench(data, "ranged", SkillRanged.class);
    hunter.learn(AbilitySlot.SECOND, 1);
    floor(0, 8);
    List<AdaptEffectEvent> shots = hunter.cues(HunterPairCues.SPOOKED_SHOT);
    List<AdaptEffectEvent> pins = hunter.cues(HunterPairCues.SPOOKED_PIN);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    FakeProjectile arrow = hunter.arrow(new Vec3(0D, 0D, 2D));
    hunter.bench.adapt.post(new ProjectileLaunchEvent(arrow));
    FakeProjectile plain = hunter.arrow(new Vec3(0D, 0D, 2D));
    hunter.bench.adapt.post(new ProjectileLaunchEvent(plain));
    HunterMob zombie = hunter.zombie(0.5D, 8.5D);

    hunter.shoot(arrow, zombie, 4D);

    assertThat(shots).singleElement().satisfies((AdaptEffectEvent event) -> assertThat(event.entity()).isSameAs(arrow));
    assertThat(pins).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.entity()).isSameAs(zombie);
      assertThat(event.args().integer("ticks", 0)).isEqualTo(40);
      assertThat(event.args().vector("direction", Vec3.ZERO).z()).isPositive();
      assertThat(event.args().vector("ground", Vec3.ZERO).y()).isEqualTo(SignatureBench.Y);
    });
  }

  @Test
  void aDesperateBleedSendsTheNearFaceAndTheGroundUnderTheTarget() {
    hunter = new HunterBench(data, "swords", art.arcane.adapt.content.skill.SkillSwords.class);
    hunter.bench.player.holding(art.arcane.adapt.testkit.FakeItem.tool("iron_sword", 250));
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.upgrade("swords", art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade.class, 1);
    hunter.bench.player.setHealth(2D);
    floor(0, 2);
    List<AdaptEffectEvent> bleeds = hunter.cues(HunterPairCues.DESPERATE_BLEED);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    hunter.hit(zombie, 2D);

    assertThat(bleeds).singleElement().satisfies((AdaptEffectEvent event) -> {
      FxArgs args = event.args();
      assertThat(args.integer("drips", 0)).isEqualTo(5);
      assertThat(args.vector("direction", Vec3.ZERO)).isEqualTo(new Vec3(0D, 0D, 2D));
      assertThat(args.number("half_width", 0D)).isCloseTo(zombie.width() * 0.5D, within(1.0E-9D));
      assertThat(args.vector("ground", Vec3.ZERO).y()).isEqualTo(SignatureBench.Y);
    });
  }

  @Test
  void theWoundDarkensFromTheHuntersBloodAsHealthFalls() {
    assertThat(DesperateBleed.woundTint(0D)).isEqualTo(art.arcane.adapt.api.fx.SkillMaterial.HUNTER_BLOOD);
    assertThat(DesperateBleed.woundTint(1D).red()).isLessThan(art.arcane.adapt.api.fx.SkillMaterial.HUNTER_BLOOD.red());
  }
}
