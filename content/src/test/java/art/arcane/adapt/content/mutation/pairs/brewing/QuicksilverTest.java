package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.AgilityRecharge;
import art.arcane.adapt.content.adaptation.agility.AgilityRollLanding;
import art.arcane.adapt.content.adaptation.agility.AgilitySlipstreamSlide;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Agility, first ability: Quicksilver speeds every Agility recharge while your own Speed brew runs. */
class QuicksilverTest {
  private static final long COOLDOWN = 1000L;
  private static final List<Id> MOVES = List.of(AgilityAirDash.ID, AgilityWallJump.ID, AgilitySlipstreamSlide.ID,
      AgilityRollLanding.ID, AgilityVault.ID, AgilitySuperJump.ID);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAgility.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void quicksilver(int level) {
    bench.ability("brewing", "agility", AbilitySlot.FIRST, level);
  }

  /** Skyrunner at level 1: a mutated Agility line's air dash, which fuses Air Dash. */
  private int skyrunner() {
    return bench.upgrade("agility", Skyrunner.class, 1).getMidAirCharges(1);
  }

  /** How many air dash charges the player can spend before the next landing. */
  private int spendAll() {
    int spent = 0;
    while (spent < 20 && AgilityDash.spendAirCharge(bench.player)) {
      spent++;
    }
    return spent;
  }

  /** Drinks {@code potion} and puts its Speed on the player, as the server does after the drink event. */
  private void drink(ItemRef potion) {
    BrewTestKit.drink(bench, potion);
    for (EffectInstance effect : Brews.effects(potion)) {
      bench.player.addEffect(effect);
    }
    bench.advance(1);
  }

  private long scaled(Id move) {
    Adaptation<?> adaptation = bench.registry.getAdaptation(move);
    return AgilityRecharge.scale(adaptation, bench.player, COOLDOWN);
  }

  private void sprintJump() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    step();
    bench.player.setOnGround(false);
    step();
  }

  private void step() {
    Loc from = bench.player.location();
    Loc to = from.add(0D, 0D, 0.2D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private void speedEnds() {
    EffectInstance speed = bench.player.effect(BrewTestKit.SPEED);
    bench.player.removeEffect(BrewTestKit.SPEED);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, BrewTestKit.SPEED, speed, null,
        EntityPotionEffectEvent.Action.REMOVED, EntityPotionEffectEvent.Cause.MILK));
  }

  @Test
  void brewedSpeedScalesEveryListedMoveByThirtyPercentAtLevelOne() {
    quicksilver(1);

    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    for (Id move : MOVES) {
      assertThat(scaled(move)).as(move.toString()).isEqualTo(700L);
    }
  }

  @Test
  void levelThreeTakesSixtyPercentOffAndHoldsTwoExtraDashCharges() {
    quicksilver(3);
    int full = skyrunner();
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    sprintJump();

    for (Id move : MOVES) {
      assertThat(scaled(move)).as(move.toString()).isEqualTo(400L);
    }
    assertThat(scaled(Skyrunner.ID)).isEqualTo(400L);
    assertThat(spendAll()).isEqualTo(full + 2);
  }

  @Test
  void vanillaOrAnotherBrewersSpeedGivesNoBonus() {
    quicksilver(3);

    drink(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")));
    assertThat(scaled(AgilityAirDash.ID)).isEqualTo(COOLDOWN);

    ItemRef theirs = Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"));
    Brews.stamp(theirs, UUID.randomUUID());
    drink(theirs);
    assertThat(scaled(AgilityAirDash.ID)).isEqualTo(COOLDOWN);
  }

  @Test
  void extraAirDashChargesVanishWhenTheSpeedEndsMidAir() {
    quicksilver(1);
    int full = skyrunner();
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    sprintJump();
    assertThat(AgilityDash.spendAirCharge(bench.player)).isTrue();

    speedEnds();

    assertThat(spendAll()).isEqualTo(full - 1);
    assertThat(scaled(AgilityAirDash.ID)).isEqualTo(COOLDOWN);
  }

  @Test
  void extraDashChargesSurviveAWorldChangeOnTheGround() {
    quicksilver(3);
    int full = skyrunner();
    bench.player.setOnGround(true);
    step();
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    bench.adapt.post(new PlayerChangedWorldEvent(bench.player, bench.world));
    sprintJump();

    assertThat(spendAll()).isEqualTo(full + 2);
  }

  @Test
  void aSpeedThatBeganAndEndedMidAirGivesNothingOnTheNextTakeOff() {
    quicksilver(1);
    int full = skyrunner();
    sprintJump();
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    step();
    assertThat(AgilityDash.spendAirCharge(bench.player)).isTrue();

    speedEnds();
    sprintJump();

    assertThat(spendAll()).isEqualTo(full);
  }

  @Test
  void deathEndsTheBrewSoALaterVanillaSpeedGivesNothing() {
    quicksilver(1);
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.FALL, new ArrayList<>(), 0,
        false, false, 0, 0, 0));
    // A respawn on a mod loader drops the effects without an event.
    bench.player.removeEffect(BrewTestKit.SPEED);
    drink(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")));

    assertThat(scaled(AgilityAirDash.ID)).isEqualTo(COOLDOWN);
  }

  @Test
  void speedFromYourOwnLingeringCloudCounts() {
    quicksilver(2);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));
    Brews.stampCloud(cloud, bench.player.uuid());

    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("swiftness"), List.of(),
        List.of(bench.player)));
    bench.player.addEffect(EffectInstance.of(BrewTestKit.SPEED, 900, 0));

    assertThat(scaled(AgilityRollLanding.ID)).isEqualTo(550L);
  }

  @Test
  void aSplashOfYourOwnSpeedOnYouCounts() {
    quicksilver(1);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "swiftness"), bench.player.location(),
        bench.player);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.SPEED, 2700, 0));

    assertThat(scaled(AgilityWallJump.ID)).isEqualTo(700L);
  }

  @Test
  void theBonusEndsWithTheBrewsLength() {
    quicksilver(1);
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(BrewTestKit.SPEED, 40, 0)));
    assertThat(scaled(AgilityAirDash.ID)).isEqualTo(700L);

    bench.advance(45);

    assertThat(scaled(AgilityAirDash.ID)).isEqualTo(COOLDOWN);
  }

  @Test
  void sprintingUnderTheBrewCostsNoHungerAndTramplesNothing() {
    quicksilver(3);
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    bench.player.setFoodLevel(10);
    bench.player.setExhaustion(0F);

    for (int i = 0; i < 20; i++) {
      sprintJump();
    }

    assertThat(bench.player.foodLevel()).isEqualTo(10);
    assertThat(bench.player.exhaustion()).isZero();
    assertThat(bench.player.effects()).extracting(EffectInstance::type).containsExactly(BrewTestKit.SPEED);
  }
}
