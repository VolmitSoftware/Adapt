package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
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

/** Swords leading Brewing, first ability: Coated Edge puts an off-hand potion on the blade for many hits. */
class CoatedEdgeTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id HARMING = Id.minecraft("instant_damage");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillBrewing.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    for (Id harmful : new Id[]{POISON, SLOWNESS, BLINDNESS}) {
      bench.platform.host().effect(harmful, EffectCategory.HARMFUL, false);
    }
    bench.platform.host().effect(HARMING, EffectCategory.HARMFUL, true);
    bench.platform.host().effect(REGENERATION, EffectCategory.BENEFICIAL, false);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingWithAPotionInTheOffHandCoatsTheBladeAndReturnsTheBottle() {
    learn(1);
    offHand(Potions.Type.SPLASH, EffectInstance.of(POISON, 900, 1));

    coat();

    CoatedEdge.Coat coat = bench.player.inventory().mainHand().data().get(CoatedEdge.COAT);
    assertThat(coat).isNotNull();
    assertThat(coat.hitsLeft()).isEqualTo(30);
    assertThat(coat.owner()).isEqualTo(bench.player.uuid());
    assertThat(coat.effects()).extracting((EffectInstance effect) -> effect.type()).containsExactly(POISON);
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
    assertThat(bench.count(Id.minecraft("glass_bottle"))).isEqualTo(1);
  }

  @Test
  void aCoatedHitLandsTheEffectAtFullAmplifierForThreeSecondsAtLevelOne() {
    learn(1);
    offHand(Potions.Type.REGULAR, EffectInstance.of(POISON, 900, 1));
    coat();
    FakeLiving zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(60);
    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(bench.player.inventory().mainHand().data().get(CoatedEdge.COAT).hitsLeft()).isEqualTo(29);
  }

  @Test
  void theLevelScalesTheCoatLengthAndTheHitCount() {
    learn(3);
    offHand(Potions.Type.REGULAR, EffectInstance.of(POISON, 900, 0));
    coat();
    FakeLiving zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(100);
    assertThat(bench.player.inventory().mainHand().data().get(CoatedEdge.COAT).hitsLeft()).isEqualTo(59);
  }

  @Test
  void theSameCreatureTakesTheCoatOnlyOnceInTwoSeconds() {
    learn(1);
    offHand(Potions.Type.REGULAR, EffectInstance.of(POISON, 900, 0));
    coat();
    FakeLiving zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);
    zombie.removeEffect(POISON);
    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.hasEffect(POISON)).isFalse();
    assertThat(bench.player.inventory().mainHand().data().get(CoatedEdge.COAT).hitsLeft()).isEqualTo(29);
  }

  @Test
  void theSameSwordInAnotherPlayersHandAppliesNothing() {
    learn(3);
    offHand(Potions.Type.REGULAR, EffectInstance.of(POISON, 900, 0));
    coat();
    ItemRef coated = bench.player.inventory().mainHand();
    FakePlayer thief = bench.world.add(new FakePlayer("Thief", new Loc(bench.world, 3D, SignatureBench.Y, 0.5D)));
    thief.holding(coated);
    FakeLiving zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.adapt.post(new EntityDamageByEntityEvent(zombie, thief, thief, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));

    assertThat(zombie.hasEffect(POISON)).isFalse();
    assertThat(coated.data().get(CoatedEdge.COAT).hitsLeft()).isEqualTo(60);
  }

  @Test
  void aBlindnessCoatNeverBlindsAPlayerButOtherEffectsLandAtHalfLength() {
    learn(2);
    offHand(Potions.Type.REGULAR, EffectInstance.of(BLINDNESS, 900, 0), EffectInstance.of(SLOWNESS, 900, 1));
    coat();
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));

    bench.kit.hit(bench.player, rival, 2D, false);

    assertThat(rival.hasEffect(BLINDNESS)).isFalse();
    assertThat(rival.effect(SLOWNESS).durationTicks()).isEqualTo(40);
    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void aSlownessCoatWaitsEightSecondsBeforeLandingOnTheSamePlayerAgain() {
    learn(1);
    offHand(Potions.Type.REGULAR, EffectInstance.of(SLOWNESS, 900, 0));
    coat();
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));

    bench.kit.hit(bench.player, rival, 2D, false);
    rival.removeEffect(SLOWNESS);
    bench.kit.hit(bench.player, rival, 2D, false);

    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aBlockedHitSpendsNoCharge() {
    learn(1);
    offHand(Potions.Type.REGULAR, EffectInstance.of(POISON, 900, 0));
    coat();
    FakeLiving zombie = TargetingMob.monster(bench, 1.5D, 0.5D);

    bench.adapt.post(new EntityDamageByEntityEvent(zombie, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY, (double base) -> base));

    assertThat(zombie.hasEffect(POISON)).isFalse();
    assertThat(bench.player.inventory().mainHand().data().get(CoatedEdge.COAT).hitsLeft()).isEqualTo(30);
  }

  @Test
  void aNewCoatReplacesTheOldOne() {
    learn(1);
    offHand(Potions.Type.REGULAR, EffectInstance.of(POISON, 900, 0));
    coat();
    offHand(Potions.Type.REGULAR, EffectInstance.of(SLOWNESS, 900, 0));
    coat();

    CoatedEdge.Coat coat = bench.player.inventory().mainHand().data().get(CoatedEdge.COAT);
    assertThat(coat.effects()).extracting((EffectInstance effect) -> effect.type()).containsExactly(SLOWNESS);
    assertThat(coat.hitsLeft()).isEqualTo(30);
  }

  @Test
  void aHelpfulPotionCoatsNothing() {
    learn(1);
    offHand(Potions.Type.REGULAR, EffectInstance.of(REGENERATION, 900, 0));

    coat();

    assertThat(bench.player.inventory().mainHand().data().get(CoatedEdge.COAT)).isNull();
    assertThat(bench.player.inventory().offHand().isEmpty()).isFalse();
  }

  @Test
  void anInstantHarmingCoatDealsItsDamageOnce() {
    learn(1);
    offHand(Potions.Type.REGULAR, EffectInstance.of(HARMING, 1, 0));
    coat();
    FakeLiving zombie = TargetingMob.monster(bench, 1.5D, 0.5D);
    double before = zombie.health();

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(2);

    assertThat(zombie.health()).isEqualTo(before - 6D);
    assertThat(bench.player.inventory().mainHand().data().get(CoatedEdge.COAT).hitsLeft()).isEqualTo(29);
  }

  private void offHand(Potions.Type type, EffectInstance... effects) {
    Potions.Builder builder = Potions.of(type);
    for (EffectInstance effect : effects) {
      builder.addEffect(effect);
    }
    bench.player.inventory().setOffHand(builder.build());
  }

  private void coat() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    bench.player.setSneaking(false);
  }

  private void learn(int level) {
    bench.ability("swords", "brewing", AbilitySlot.FIRST, level);
    assertThat(bench.handler("swords", "brewing", AbilitySlot.FIRST, CoatedEdge.class)).isNotNull();
  }
}
