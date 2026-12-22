package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Agility, second ability: Hook Slide trips what a Slipstream slide runs into. */
class HookSlideTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double HEALTH = 20D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private HookSlide hook;
  private SeismicThrow grapple;
  private final List<AdaptEffectEvent> cues = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillAgility.class));
    bench.player.holding(FakeItem.empty());
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && HookSlide.CUE.equals(event.cue())) {
        cues.add(event);
      }
    });
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSlideIntoAMobPunchesAndKnocksItDownOnce() {
    learn(1);
    FakeMob zombie = mob(0.5D, 1.5D);

    slide();
    bench.advance(3);

    assertThat(zombie.health()).isLessThan(HEALTH);
    assertThat(Roots.dazed(zombie)).isTrue();
    assertThat(cues).hasSize(1);
    assertThat(bench.ready(hook)).isFalse();
  }

  @Test
  void theFirstLevelKnockdownEndsAfterASecond() {
    learn(1);
    FakeMob zombie = mob(0.5D, 1.5D);

    slide();
    bench.advance(21);

    assertThat(Roots.dazed(zombie)).isFalse();
  }

  @Test
  void theTopLevelKnockdownLastsTwoSeconds() {
    learn(3);
    FakeMob zombie = mob(0.5D, 1.5D);

    slide();
    bench.advance(21);

    assertThat(Roots.dazed(zombie)).isTrue();
  }

  @Test
  void theFirstLevelTripsOneOfACrowd() {
    learn(1);
    List<FakeMob> crowd = crowd();

    slide();
    bench.advance(2);

    assertThat(crowd.stream().filter(Roots::dazed).count()).isEqualTo(1L);
  }

  @Test
  void theTopLevelTripsThreeOfACrowd() {
    learn(3);
    List<FakeMob> crowd = crowd();

    slide();
    bench.advance(2);

    assertThat(crowd.stream().filter(Roots::dazed).count()).isEqualTo(3L);
    assertThat(cues).hasSize(3);
  }

  @Test
  void fromLevelTwoTheFirstMobEndsTheSlideInTheGrip() {
    learn(2);
    grapple = bench.upgrade("unarmed", SeismicThrow.class, 3);
    FakeMob zombie = mob(0.5D, 1.5D);
    slide();
    bench.advance(1);
    assertThat(grapple.held(bench.player.uuid())).isNull();

    standUp();
    bench.advance(40);

    assertThat(grapple.held(bench.player.uuid())).isSameAs(zombie);
  }

  @Test
  void theFirstLevelNeverGrabs() {
    learn(1);
    grapple = bench.upgrade("unarmed", SeismicThrow.class, 3);
    mob(0.5D, 1.5D);
    slide();
    bench.advance(1);

    standUp();
    bench.advance(40);

    assertThat(grapple.held(bench.player.uuid())).isNull();
  }

  @Test
  void bossesAreSlowedForHalfAsLongAndNeverGrabbed() {
    learn(3);
    grapple = bench.upgrade("unarmed", SeismicThrow.class, 3);
    FakeMob boss = mob(0.5D, 1.5D);
    boss.trait(EntityTrait.BOSS);
    slide();
    bench.advance(1);

    standUp();
    bench.advance(40);

    assertThat(Roots.dazed(boss)).isFalse();
    assertThat(boss.effect(SLOWNESS).durationTicks()).isEqualTo(20);
    assertThat(boss.effect(SLOWNESS).amplifier()).isEqualTo(3);
    assertThat(grapple.held(bench.player.uuid())).isNull();
  }

  @Test
  void theCooldownBlocksASecondSlide() {
    learn(3);
    mob(0.5D, 1.5D);
    slide();
    bench.advance(1);
    standUp();
    bench.advance(40);
    FakeMob next = mob(-0.5D, 0.5D);

    slide();
    bench.advance(1);

    assertThat(next.health()).isEqualTo(HEALTH);
    assertThat(cues).hasSize(1);
  }

  @Test
  void aSlideWithNoCreatureOrOverAJumperDoesNothing() {
    learn(3);
    FakeMob jumper = mob(0.5D, 1.5D);
    jumper.moveTo(jumper.location().add(0D, 1.2D, 0D));
    jumper.setOnGround(false);

    slide();
    bench.advance(3);

    assertThat(jumper.health()).isEqualTo(HEALTH);
    assertThat(cues).isEmpty();
    assertThat(bench.ready(hook)).isTrue();
  }

  @Test
  void ownPetsAreNeverTripped() {
    learn(3);
    FakeMob pet = mob(0.5D, 1.5D);
    pet.setTameOwner(bench.player.uuid());

    slide();
    bench.advance(3);

    assertThat(pet.health()).isEqualTo(HEALTH);
    assertThat(cues).isEmpty();
  }

  private void learn(int level) {
    bench.ability("unarmed", "agility", AbilitySlot.SECOND, level);
    bench.upgrade("agility", Slipstream.class, 1);
    bench.upgrade("unarmed", TitanFists.class, 1);
    hook = bench.handler("unarmed", "agility", AbilitySlot.SECOND, HookSlide.class);
  }

  private FakeMob mob(double x, double z) {
    FakeMob mob = FakeMob.at(bench.world, Id.minecraft("zombie"), x, SignatureBench.Y, z);
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0D);
    mob.setAttributeBase(Attributes.MAX_HEALTH, HEALTH);
    mob.setHealth(HEALTH);
    return mob;
  }

  private List<FakeMob> crowd() {
    return List.of(mob(0.5D, 1.5D), mob(1.5D, 0.5D), mob(-0.5D, 0.5D), mob(0.5D, -0.5D));
  }

  /** A sprint, then a sneak: Slipstream's slide. */
  private void slide() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private void standUp() {
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    bench.player.setSprinting(false);
  }
}
