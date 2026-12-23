package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.tragoul.EffectTints;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Brewing, second ability: Witch's Blood coats your hits and thorns with the potion you threw. */
class WitchsBloodTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");

  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillBrewing.class, "brewing");
    for (Id harmful : List.of(SLOWNESS, WEAKNESS, POISON, BLINDNESS, LEVITATION)) {
      hits.bench.platform.host().effect(harmful, EffectCategory.HARMFUL, false);
    }
    hits.bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
    hits.bench.platform.host().effect(RESISTANCE, EffectCategory.BENEFICIAL, false);
    hits.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  private WitchsBlood learn(int level) {
    hits.learn(AbilitySlot.SECOND, level);
    hits.tide(1);
    return (WitchsBlood) hits.bench.kit.adaptation("tragoul", "brewing", AbilitySlot.SECOND).getSignature();
  }

  private FakeProjectile toss(String type, EffectInstance... effects) {
    ItemRef potion = FakeItem.of(type);
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(effects)));
    FakeProjectile thrown = new FakeProjectile(potion.type(), hits.bench.player.eyeLocation());
    thrown.setShooter(hits.bench.player);
    thrown.setItem(potion);
    hits.bench.world.add(thrown);
    hits.bench.adapt.post(new ProjectileLaunchEvent(thrown));
    return thrown;
  }

  private void melee(FakeLiving target) {
    melee(target, FinalDamage.IDENTITY);
  }

  private void melee(FakeLiving target, FinalDamage reduction) {
    hits.bench.adapt.post(new EntityDamageByEntityEvent(target, hits.bench.player, hits.bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 4D, false, reduction));
    hits.bench.advance(2);
  }

  @Test
  void aThrownHarmfulPotionCoatsYourNextMeleeHit() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 1));
    FakeLiving zombie = hits.zombie(2.5D);

    melee(zombie);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(60);
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void aDoseShowsItsSwirlsAndAGlassRingInThePotionsColour() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 1));
    FakeLiving zombie = hits.zombie(2.5D);
    int before = hits.bench.world.blockDisplays().size();

    melee(zombie);

    assertThat(zombie.effect(SLOWNESS).particles()).isTrue();
    assertThat(hits.bench.world.blockDisplays().stream().skip(before)
        .filter((FakeWorld.DisplayRequest part) -> part.block().type().equals(GearRigs.glass(EffectTints.of(SLOWNESS))))).isNotEmpty();
  }

  @Test
  void aLingeringPotionCoatsToo() {
    learn(1);
    toss("lingering_potion", EffectInstance.of(WEAKNESS, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);

    melee(zombie);

    assertThat(zombie.hasEffect(WEAKNESS)).isTrue();
  }

  @Test
  void aHarmlessPotionCoatsNothing() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SPEED, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);

    melee(zombie);

    assertThat(zombie.hasEffect(SPEED)).isFalse();
  }

  @Test
  void aDrunkPotionOrAnyOtherThrownItemCoatsNothing() {
    learn(1);
    toss("snowball");
    toss("potion", EffectInstance.of(SLOWNESS, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);

    melee(zombie);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void onlyTheHarmfulComponentsAreCoated() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 3), EffectInstance.of(RESISTANCE, 400, 2));
    FakeLiving zombie = hits.zombie(2.5D);

    melee(zombie);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(3);
    assertThat(zombie.hasEffect(RESISTANCE)).isFalse();
  }

  @Test
  void aNewThrowReplacesTheCoating() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 0));
    toss("splash_potion", EffectInstance.of(WEAKNESS, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);

    melee(zombie);

    assertThat(zombie.hasEffect(WEAKNESS)).isTrue();
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aThrowOfAHarmlessPotionKeepsTheCoating() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 0));
    toss("splash_potion", EffectInstance.of(SPEED, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);

    melee(zombie);

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void theTopLevelDosesLongerAndCoatsForLonger() {
    learn(3);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);
    hits.bench.advance(500);

    melee(zombie);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(100);
  }

  @Test
  void theCoatingRunsOutAfterItsTime() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);
    hits.bench.advance(401);

    melee(zombie);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void instantDamageBecomesTwoDamagePerHit() {
    learn(1);
    toss("splash_potion", EffectInstance.of(INSTANT_DAMAGE, 1, 1));
    FakeLiving zombie = hits.zombie(2.5D);

    melee(zombie);

    assertThat(zombie.damageTaken()).isCloseTo(2D, within(1.0E-9D));
    assertThat(zombie.hasEffect(INSTANT_DAMAGE)).isFalse();
  }

  @Test
  void levitationLastsOneSecond() {
    learn(3);
    toss("splash_potion", EffectInstance.of(LEVITATION, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);

    melee(zombie);

    assertThat(zombie.effect(LEVITATION).durationTicks()).isEqualTo(20);
  }

  @Test
  void theSameMobCatchesOneDoseASecond() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);
    melee(zombie);
    zombie.removeEffect(SLOWNESS);

    melee(zombie);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();

    hits.bench.advance(20);
    melee(zombie);
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aBlockedHitAppliesNothing() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);

    melee(zombie, (double base) -> 0D);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aNamedMobIsLeftAlone() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 0));
    FakeLiving pet = hits.zombie(2.5D);
    pet.setCustomName("Rex", true);

    melee(pet);

    assertThat(pet.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void anAttackerYourThornsStrikeCatchesTheCoating() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 0));
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 2D);

    assertThat(attacker.hasEffect(SLOWNESS)).isTrue();
    assertThat(attacker.effect(SLOWNESS).durationTicks()).isEqualTo(60);
  }

  @Test
  void anAttackerCatchesNothingWithoutACoating() {
    learn(1);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 2D);

    assertThat(attacker.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void anotherPlayerCatchesAtMostALevelOneHalfSecondDose() {
    learn(3);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 3), EffectInstance.of(BLINDNESS, 400, 0));
    FakePlayer rival = hits.bench.world.add(new FakePlayer("Rival", new Loc(hits.bench.world, 0.5D, SignatureBench.Y, 2.5D)));
    hits.bench.adapt.post(new EntityDamageByEntityEvent(rival, hits.bench.player, hits.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));
    hits.bench.advance(2);

    assertThat(rival.effect(SLOWNESS)).isNotNull();
    assertThat(rival.effect(SLOWNESS).amplifier()).isZero();
    assertThat(rival.effect(SLOWNESS).durationTicks()).isEqualTo(30);
    assertThat(rival.hasEffect(BLINDNESS)).isFalse();
  }

  @Test
  void aPlayerCatchesADoseOnlyOnceEveryThreeSeconds() {
    learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 0));
    FakePlayer rival = hits.bench.world.add(new FakePlayer("Rival", new Loc(hits.bench.world, 0.5D, SignatureBench.Y, 2.5D)));
    Runnable hit = () -> {
      hits.bench.adapt.post(new EntityDamageByEntityEvent(rival, hits.bench.player, hits.bench.player,
          DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));
      hits.bench.advance(2);
    };
    hit.run();
    rival.removeEffect(SLOWNESS);

    hits.bench.advance(30);
    hit.run();
    assertThat(rival.hasEffect(SLOWNESS)).isFalse();

    hits.bench.advance(40);
    hit.run();
    assertThat(rival.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void theCoatedHandsDripAndEachDoseSplashes() {
    WitchsBlood ability = learn(1);
    toss("splash_potion", EffectInstance.of(SLOWNESS, 400, 0));
    FakeLiving zombie = hits.zombie(2.5D);

    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      ability.drip(hits.bench.player);
      melee(zombie);

      assertThat(spy.named("witchs_blood").stream().filter((TragoulCueSpy.Sent s) -> s.args().integer("phase", -1) == 0))
          .hasSize(1);
      assertThat(spy.named("witchs_blood").stream().filter((TragoulCueSpy.Sent s) -> s.args().integer("phase", -1) == 1))
          .hasSize(1);
    }
  }

  @Test
  void anUncoatedPlayerDripsNothing() {
    WitchsBlood ability = learn(1);

    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      ability.drip(hits.bench.player);

      assertThat(spy.named("witchs_blood")).isEmpty();
    }
  }
}
