package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Unarmed, third ability: Planted Feet weakens knockback on soil. */
class PlantedFeetTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillUnarmed.class));
    ground("moss_block");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void knockbackOnMossIsThirtyPercentWeakerAtTheFirstLevel() {
    bench.ability("herbalism", "unarmed", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("herbalism", "unarmed", AbilitySlot.THIRD, PlantedFeet.class)).isNotNull();

    assertThat(knock().x()).isCloseTo(0.7D, within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelTakesSeventyPercent() {
    bench.ability("herbalism", "unarmed", AbilitySlot.THIRD, 3);

    assertThat(knock().x()).isCloseTo(0.3D, within(1.0E-9D));
  }

  @Test
  void stoneKeepsTheWholeKnockback() {
    bench.ability("herbalism", "unarmed", AbilitySlot.THIRD, 3);
    ground("stone");

    assertThat(knock().x()).isEqualTo(1D);
  }

  @Test
  void aHitAPvpPluginCancelsLeavesNoGuardThatPullsADroppedItemBackLater() {
    bench.ability("herbalism", "unarmed", AbilitySlot.THIRD, 1);
    ItemRef shield = FakeItem.tool("shield", 336);
    bench.player.inventory().setOffHand(shield);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    AtomicBoolean pvpDenied = new AtomicBoolean(true);
    bench.adapt.bus().register(pvpDenied, EntityDamageByEntityEvent.class, EventPriority.HIGHEST,
        (EntityDamageByEntityEvent hit) -> hit.setCancelled(pvpDenied.get()));

    EntityDamageByEntityEvent denied = struck(zombie);
    pvpDenied.set(false);
    bench.player.inventory().setOffHand(FakeItem.empty());
    ItemEntityRef dropped = bench.world.dropItem(bench.player.location().position(), shield.copy());
    struck(zombie);

    assertThat(denied.isCancelled()).isTrue();
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
    assertThat(dropped.isValid()).isTrue();
  }

  @Test
  void aReducedKnockbackSendsPlantedFeetFacingTheAttackerAndNoRootTendrilsLayer() {
    bench.ability("herbalism", "unarmed", AbilitySlot.THIRD, 1);

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      knock();

      assertThat(spy.named("planted_feet")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        Vec3 direction = sent.args().vector("direction", null);
        assertThat(direction.x()).isCloseTo(-1D, within(1.0E-9D));
        assertThat(direction.y()).isCloseTo(0D, within(1.0E-9D));
        assertThat(direction.z()).isCloseTo(0D, within(1.0E-9D));
      });
      assertThat(spy.sent("root_tendrils")).isFalse();
    }
  }

  @Test
  void plantedFeetIsThrottledToOnePerTenTicks() {
    bench.ability("herbalism", "unarmed", AbilitySlot.THIRD, 1);

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      knock();
      knock();
      knock();

      assertThat(spy.named("planted_feet")).hasSize(1);
    }
  }

  @Test
  void aDisarmSaveFliesTheItemBackToTheOffHandInSixTicks() {
    bench.ability("herbalism", "unarmed", AbilitySlot.THIRD, 1);
    ItemRef shield = FakeItem.tool("shield", 336);
    bench.player.inventory().setOffHand(shield);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    Object disarm = new Object();
    bench.adapt.bus().register(disarm, EntityDamageByEntityEvent.class, EventPriority.HIGHEST,
        (EntityDamageByEntityEvent hit) -> {
          bench.player.inventory().setOffHand(FakeItem.empty());
          bench.world.dropItem(bench.player.location().position().add(1D, 0D, 0D), shield.copy());
        });

    try (HerbalismFlightLog flights = new HerbalismFlightLog()) {
      struck(zombie);

      assertThat(bench.player.inventory().offHand().isEmpty()).isFalse();
      assertThat(flights.all()).singleElement().satisfies((HerbalismFlightLog.Flight flight) -> {
        assertThat(flight.target()).isSameAs(bench.player);
        assertThat(flight.spec().travelTicks()).isEqualTo(6);
        assertThat(flight.spec().end()).isEqualTo(FlyInSpec.FlightEnd.OFF_HAND);
      });
    }
  }

  private EntityDamageByEntityEvent struck(FakeLiving zombie) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
  }

  private void ground(String type) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(type));
  }

  private Vec3 knock() {
    return bench.adapt.post(new EntityKnockbackEvent(bench.player, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(1D, 0D, 0D))).knockback();
  }
}
