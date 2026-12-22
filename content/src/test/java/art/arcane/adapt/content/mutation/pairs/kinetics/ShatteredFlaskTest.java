package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Brewing, second ability: Shattered Flask breaks a hotbar potion across the crater of a smash. */
class ShatteredFlaskTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving target;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "brewing", SkillBrewing.class);
    k.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    k.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    k.bench.platform.host().effect(Brews.INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
    k.holdMace();
    target = k.zombie(1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aLandedSmashSpendsOneFlaskAndGivesItsFullEffectAroundTheImpact() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(3, flask("splash", 2, POISON, 600, 1));
    FakeLiving near = k.zombie(3.5D, 0.5D);

    k.smash(target, 4F);

    assertThat(k.bench.player.inventory().item(3).amount()).isEqualTo(1);
    assertThat(target.effect(POISON).durationTicks()).isEqualTo(600);
    assertThat(near.effect(POISON).durationTicks()).isEqualTo(600);
    assertThat(near.effect(POISON).amplifier()).isEqualTo(1);
  }

  @Test
  void aLastFlaskLeavesTheSlotEmpty() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(3, flask("splash", 1, POISON, 600, 0));

    k.smash(target, 4F);

    assertThat(k.bench.player.inventory().item(3).isEmpty()).isTrue();
  }

  @Test
  void theRadiusGrowsByOneBlockPerTwoBlocksFallenAndStopsAtTheLevelCap() {
    ShatteredFlask flask = k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);

    assertThat(flask.radius(0D, 1)).isCloseTo(4D, within(1.0E-9D));
    assertThat(flask.radius(2D, 1)).isCloseTo(5D, within(1.0E-9D));
    assertThat(flask.radius(60D, 1)).isCloseTo(6D, within(1.0E-9D));
    assertThat(flask.radius(60D, 2)).isCloseTo(8D, within(1.0E-9D));
    assertThat(flask.radius(60D, 3)).isCloseTo(10D, within(1.0E-9D));
    assertThat(flask.radius(10D, 3)).isCloseTo(9D, within(1.0E-9D));
  }

  @Test
  void aShortFallDoesNotReachFiveAndAHalfBlocksOut() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("splash", 4, POISON, 600, 0));
    FakeLiving far = k.zombie(7.0D, 0.5D);

    k.smash(target, 2F);

    assertThat(far.hasEffect(POISON)).isFalse();
  }

  @Test
  void aLongFallReachesFiveAndAHalfBlocksOut() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("splash", 4, POISON, 600, 0));
    FakeLiving far = k.zombie(7.0D, 0.5D);

    k.smash(target, 8F);

    assertThat(far.hasEffect(POISON)).isTrue();
  }

  @Test
  void aHigherLevelReachesFurtherStill() {
    k.learn(AbilitySlot.SECOND, 3, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("splash", 4, POISON, 600, 0));
    FakeLiving far = k.zombie(9.0D, 0.5D);

    k.smash(target, 20F);

    assertThat(far.hasEffect(POISON)).isTrue();
  }

  @Test
  void aCreatureOutsideTheRadiusIsLeftAlone() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("splash", 4, POISON, 600, 0));
    FakeLiving out = k.zombie(12.0D, 0.5D);

    k.smash(target, 20F);

    assertThat(out.hasEffect(POISON)).isFalse();
  }

  @Test
  void aHarmingFlaskHitsTheWholeRadiusAtFullStrength() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("splash", 1, Brews.INSTANT_DAMAGE, 1, 0));
    FakeLiving edge = k.zombie(7.0D, 0.5D);

    k.smash(target, 8F);

    assertThat(edge.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void theFlaskIsThrownAsThePlayer() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("splash", 1, POISON, 600, 0));

    k.smash(target, 4F);

    assertThat(BrewHits.lastHit(target, k.bench.player.uuid())).isNotNull();
  }

  @Test
  void aSecondSmashInsideTheTwoSecondCooldownSpendsNothing() {
    ShatteredFlask flask = k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("splash", 3, POISON, 600, 0));

    k.smash(target, 4F);
    k.smash(target, 4F);

    assertThat(flask.cooldownMillis(1)).isEqualTo(2_000L);
    assertThat(k.bench.ready(flask)).isFalse();
    assertThat(k.bench.player.inventory().item(1).amount()).isEqualTo(2);
  }

  @Test
  void onlyTheHotbarIsSearched() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(20, flask("splash", 2, POISON, 600, 0));

    k.smash(target, 4F);

    assertThat(k.bench.player.inventory().item(20).amount()).isEqualTo(2);
    assertThat(target.hasEffect(POISON)).isFalse();
  }

  @Test
  void aDrinkablePotionIsNotBroken() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("potion", 2, POISON, 600, 0));

    k.smash(target, 4F);

    assertThat(k.bench.player.inventory().item(1).amount()).isEqualTo(2);
  }

  @Test
  void aShortFallBreaksNothing() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("splash", 2, POISON, 600, 0));

    k.smash(target, 1F);

    assertThat(k.bench.player.inventory().item(1).amount()).isEqualTo(2);
  }

  @Test
  void protectionStopsHarmfulEffectsButTheFlaskStillBreaks() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("splash", 2, POISON, 600, 0));
    Protector pve = new Denial();
    AdaptApi.protection().register(pve);
    try {
      k.smash(target, 4F);
    } finally {
      AdaptApi.protection().unregister(pve);
    }

    assertThat(target.hasEffect(POISON)).isFalse();
    assertThat(k.bench.player.inventory().item(1).amount()).isEqualTo(1);
  }

  @Test
  void aHelpfulFlaskStillReachesAProtectedCreature() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("splash", 2, SPEED, 600, 0));
    Protector pve = new Denial();
    AdaptApi.protection().register(pve);
    try {
      k.smash(target, 4F);
    } finally {
      AdaptApi.protection().unregister(pve);
    }

    assertThat(target.hasEffect(SPEED)).isTrue();
  }

  @Test
  void aLingeringFlaskIsSpentAndLeavesItsEffectToTheCloud() {
    k.learn(AbilitySlot.SECOND, 1, ShatteredFlask.class);
    k.bench.player.inventory().setItem(1, flask("lingering", 2, POISON, 600, 0));

    k.smash(target, 4F);

    assertThat(k.bench.player.inventory().item(1).amount()).isEqualTo(1);
    assertThat(target.hasEffect(POISON)).isFalse();
  }

  private static ItemRef flask(String kind, int amount, Id effect, int ticks, int amplifier) {
    Potions.Type type = switch (kind) {
      case "splash" -> Potions.Type.SPLASH;
      case "lingering" -> Potions.Type.LINGERING;
      default -> Potions.Type.REGULAR;
    };
    ItemRef item = Potions.of(type).addEffect(EffectInstance.of(effect, ticks, amplifier)).build();
    item.setAmount(amount);
    return item;
  }

  /** Refuses every PvE and PvP check, as a protected region does. */
  private static final class Denial implements Protector {
    @Override
    public String name() {
      return "region";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVE && check != ProtectionCheck.PVP;
    }
  }
}
