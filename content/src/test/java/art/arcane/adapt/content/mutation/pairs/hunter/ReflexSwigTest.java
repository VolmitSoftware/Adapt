package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static art.arcane.adapt.content.mutation.pairs.hunter.BrewingHunterKit.REGENERATION;
import static art.arcane.adapt.content.mutation.pairs.hunter.BrewingHunterKit.SLOWNESS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;

/** Hunter leading Brewing, second ability: Reflex Swig drinks the first protective hotbar potion on a hit that takes you low. */
class ReflexSwigTest {
  private static final Id BOTTLE = Id.minecraft("glass_bottle");
  private static final Id POTION = Id.minecraft("potion");

  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "brewing", SkillBrewing.class);
    BrewingHunterKit.registries(hunter.bench.platform);
    hunter.bench.player.setHealth(12D);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private ItemRef bottle(String potion) {
    FakeItem item = new FakeItem(POTION, 1);
    item.setPotionContents(PotionContents.of(Id.minecraft(potion)));
    return item;
  }

  private ItemRef custom(EffectInstance... effects) {
    return BrewingHunterKit.potion(Potions.Type.REGULAR, effects);
  }

  private void hotbar(int slot, ItemRef item) {
    hunter.bench.player.inventory().setItem(slot, item);
  }

  private void mobHit(double damage) {
    hunter.struckBy(hunter.zombie(0.5D, 2.5D), damage);
  }

  private Id typeAt(int slot) {
    return hunter.bench.player.inventory().item(slot).type();
  }

  private int regenTicks() {
    EffectInstance regen = hunter.bench.player.effect(REGENERATION);
    return regen == null ? 0 : regen.durationTicks();
  }

  @Test
  void aHitBelowTheThresholdDrinksTheLeftmostProtectivePotionAtOnce() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hotbar(0, bottle("night_vision"));
    hotbar(1, bottle("healing"));
    hotbar(2, bottle("regeneration"));

    mobHit(4D);

    assertThat(hunter.bench.player.health()).isGreaterThan(8D);
    assertThat(typeAt(1)).isEqualTo(BOTTLE);
    assertThat(typeAt(0)).isEqualTo(POTION);
    assertThat(typeAt(2)).isEqualTo(POTION);
  }

  @Test
  void turtleMasterIsNeverDrunk() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hotbar(0, custom(EffectInstance.of(BrewingHunterKit.RESISTANCE, 400, 3), EffectInstance.of(SLOWNESS, 400, 3)));
    hotbar(1, bottle("regeneration"));

    mobHit(4D);

    assertThat(hunter.bench.player.hasEffect(SLOWNESS)).isFalse();
    assertThat(typeAt(0)).isEqualTo(POTION);
    assertThat(typeAt(1)).isEqualTo(BOTTLE);
    assertThat(hunter.bench.player.hasEffect(REGENERATION)).isTrue();
  }

  @Test
  void aShallowHitGivesASmallBoost() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hotbar(0, bottle("regeneration"));

    mobHit(4D);

    assertThat(regenTicks()).isEqualTo((int) Math.round(900 * (1D + 0.25D * (1D - 8D / 20D))));
  }

  @Test
  void aDeepHitGivesALargerBoost() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hotbar(0, bottle("regeneration"));
    hunter.bench.player.setHealth(6D);

    mobHit(4D);

    int deep = regenTicks();
    assertThat(deep).isEqualTo((int) Math.round(900 * (1D + 0.25D * (1D - 2D / 20D))));
    assertThat(deep).isGreaterThan((int) Math.round(900 * (1D + 0.25D * (1D - 8D / 20D))));
  }

  @Test
  void aHigherLevelScalesTheBoostUp() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hotbar(0, bottle("regeneration"));
    hunter.bench.player.setHealth(6D);

    mobHit(4D);

    assertThat(regenTicks()).isEqualTo((int) Math.round(900 * (1D + 1D * (1D - 2D / 20D))));
  }

  @Test
  void aHitFromAPlayerDrinksThePotionAsBrewedAndDoublesTheCooldown() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hotbar(0, bottle("regeneration"));
    hunter.bench.player.setHealth(6D);
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D,
        SignatureBench.Y, 2.5D)));

    try (MockedStatic<HudStatus> hud = mockStatic(HudStatus.class)) {
      hunter.bench.adapt.post(new EntityDamageByEntityEvent(hunter.bench.player, rival, rival,
          DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));

      assertThat(regenTicks()).isEqualTo(900);
      hud.verify(() -> HudStatus.cooldown(eq(hunter.bench.player), any(), eq(80_000L)));
    }
  }

  @Test
  void aHitFromAMobStartsTheNormalCooldown() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hotbar(0, bottle("regeneration"));

    try (MockedStatic<HudStatus> hud = mockStatic(HudStatus.class)) {
      mobHit(4D);

      hud.verify(() -> HudStatus.cooldown(eq(hunter.bench.player), any(), eq(20_000L)));
    }
  }

  @Test
  void aSecondHitInsideTheCooldownDrinksNothing() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hotbar(0, bottle("regeneration"));
    hotbar(1, bottle("regeneration"));
    mobHit(4D);
    hunter.bench.player.setHealth(12D);

    mobHit(4D);

    assertThat(typeAt(1)).isEqualTo(POTION);
  }

  @Test
  void aLethalHitDoesNothing() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hotbar(0, bottle("regeneration"));

    mobHit(40D);

    assertThat(typeAt(0)).isEqualTo(POTION);
  }

  @Test
  void aLightHitDrinksNothing() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hunter.bench.player.setHealth(20D);
    hotbar(0, bottle("regeneration"));

    mobHit(1D);

    assertThat(typeAt(0)).isEqualTo(POTION);
  }

  @Test
  void fireResistanceIsDrunkOnlyAgainstFire() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hotbar(0, bottle("fire_resistance"));

    mobHit(4D);
    assertThat(hunter.bench.player.hasEffect(BrewingHunterKit.FIRE_RESISTANCE)).isFalse();

    hunter.struck(DamageCause.FIRE_TICK, "on_fire", 4D);
    assertThat(hunter.bench.player.hasEffect(BrewingHunterKit.FIRE_RESISTANCE)).isTrue();
  }

  @Test
  void theReadySwirlShowsWhileReadyAndStopsOnCooldown() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hunter.bench.player.setHealth(20D);
    hotbar(0, bottle("regeneration"));
    List<AdaptEffectEvent> ready = hunter.cues(HunterPairCues.REFLEX_READY);

    hunter.tick(AbilitySlot.SECOND);
    int whileReady = ready.size();
    hunter.bench.player.setHealth(12D);
    mobHit(4D);
    hotbar(0, bottle("regeneration"));
    hunter.tick(AbilitySlot.SECOND);

    assertThat(whileReady).isEqualTo(1);
    assertThat(ready).hasSize(1);
    assertThat(ready.get(0).cause()).isEqualTo(hunter.bench.player);
  }

  @Test
  void theGulpSendsItsOwnCue() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hotbar(0, bottle("regeneration"));
    List<AdaptEffectEvent> gulp = hunter.cues(HunterFidelity.CUE_REFLEX_SWIG);

    mobHit(4D);

    assertThat(gulp).hasSize(1);
  }
}
