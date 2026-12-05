package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRepairXp;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.PlacedAdaptations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

class GolemFieldRepairTest extends AdaptTestBase {
  private static final Id COPPER_INGOT = Id.minecraft("copper_ingot");
  private static final Id IRON_INGOT = Id.minecraft("iron_ingot");
  private static final double MAX_HEALTH = 100D;

  private final AtomicReference<Double> health = new AtomicReference<>(10D);
  private final AtomicReference<Double> healCap = new AtomicReference<>(Double.MAX_VALUE);
  private MockedStatic<AdaptApi> scheduling;
  private WorldRef world;
  private PlayerRef player;
  private FakeInventory inventory;
  private MobRef golem;
  private GolemMending mending;

  @BeforeEach
  void construct() {
    GolemRepairXp.setSink(GolemRepairXp.Sink.NONE);
    AdaptScheduler adaptScheduler = mock(AdaptScheduler.class);
    lenient().when(adaptScheduler.owns(any(EntityRef.class))).thenReturn(true);
    scheduling = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    scheduling.when(AdaptApi::scheduler).thenReturn(adaptScheduler);
    world = mock(WorldRef.class);
    lenient().when(world.uid()).thenReturn(UUID.randomUUID());
    inventory = new FakeInventory();
    player = mock(PlayerRef.class);
    lenient().when(player.isOnline()).thenReturn(true);
    lenient().when(player.location()).thenReturn(new Loc(world, 0.5D, 64D, 0.5D));
    lenient().when(player.gameMode()).thenReturn(GameMode.SURVIVAL);
    lenient().when(player.inventory()).thenReturn(inventory);
    golem = mock(MobRef.class);
    lenient().when(golem.isValid()).thenReturn(true);
    lenient().when(golem.location()).thenReturn(new Loc(world, 4.5D, 64D, 0.5D));
    lenient().when(golem.attributeValue(Attributes.MAX_HEALTH)).thenReturn(MAX_HEALTH);
    lenient().when(golem.health()).thenAnswer(invocation -> health.get());
    lenient().when(golem.regainHealth(anyDouble(), any(EntityRegainHealthEvent.Reason.class))).thenAnswer(invocation -> {
      double healed = Math.min(Math.min(invocation.<Double>getArgument(0), healCap.get()), MAX_HEALTH - health.get());
      health.set(health.get() + healed);
      return healed;
    });
    mending = spy(PlacedAdaptations.on(SkillGolemancy.ID, GolemMending::new));
    lenient().doReturn(5).when(mending).ownerLevel(any(GolemHandle.class));
    lenient().doNothing().when(mending).fieldRepairFx(any(), any(), any());
  }

  @AfterEach
  void close() {
    scheduling.close();
    GolemRepairXp.setSink(GolemRepairXp.Sink.NONE);
  }

  @Test
  void aBadlyHurtCopperGolemHealsFortyPercentForTheIngotsThatHealingCosts() {
    give(COPPER_INGOT, 64);

    mending.fieldRepair(player, golem, handle(GolemBody.COPPER));

    assertThat(health.get()).isCloseTo(50D, offset(1.0E-9));
    assertThat(count(COPPER_INGOT)).isEqualTo(59);
  }

  @Test
  void fewerItemsThanNeededHealOnlyWhatTheyPayFor() {
    give(COPPER_INGOT, 3);

    mending.fieldRepair(player, golem, handle(GolemBody.COPPER));

    assertThat(health.get()).isCloseTo(34D, offset(1.0E-9));
    assertThat(count(COPPER_INGOT)).isZero();
  }

  @Test
  void aCutShortHealStillCostsAtLeastTheItemsForWhatItHealed() {
    give(COPPER_INGOT, 64);
    healCap.set(20D);

    mending.fieldRepair(player, golem, handle(GolemBody.COPPER));

    assertThat(health.get()).isCloseTo(30D, offset(1.0E-9));
    assertThat(count(COPPER_INGOT)).isEqualTo(61);
  }

  @Test
  void anIronGolemUsesIronIngotsAtTheirUsualHeal() {
    give(IRON_INGOT, 4);

    mending.fieldRepair(player, golem, handle(GolemBody.IRON));

    assertThat(health.get()).isCloseTo(50D, offset(1.0E-9));
    assertThat(count(IRON_INGOT)).isEqualTo(3);
  }

  @Test
  void eachGolemWaitsOutItsCooldownAndHealthyOrFarGolemsAreLeftAlone() {
    give(COPPER_INGOT, 64);
    GolemHandle handle = handle(GolemBody.COPPER);
    mending.fieldRepair(player, golem, handle);
    health.set(10D);

    mending.fieldRepair(player, golem, handle);
    assertThat(health.get()).isEqualTo(10D);

    health.set(40D);
    mending.fieldRepair(player, golem, handle(GolemBody.COPPER));
    assertThat(health.get()).isEqualTo(40D);

    health.set(10D);
    when(golem.location()).thenReturn(new Loc(world, 40.5D, 64D, 0.5D));
    mending.fieldRepair(player, golem, handle(GolemBody.COPPER));
    assertThat(health.get()).isEqualTo(10D);
    assertThat(count(COPPER_INGOT)).isEqualTo(59);
  }

  @Test
  void withoutRepairItemsNothingHappensAndArmorSlotsAreNeverSpent() {
    inventory.setItem(36, new FakeItem(COPPER_INGOT, 64));

    mending.fieldRepair(player, golem, handle(GolemBody.COPPER));

    assertThat(health.get()).isEqualTo(10D);
    assertThat(inventory.item(36).amount()).isEqualTo(64);
  }

  @Test
  void theNumbersComeFromConfig() {
    GolemMending.Config config = new GolemMending.Config();
    assertThat(config.masterworkFieldRepairThreshold).isEqualTo(0.30D);
    assertThat(config.masterworkFieldRepairFraction).isEqualTo(0.40D);
    assertThat(config.masterworkFieldRepairCooldownSeconds).isEqualTo(30);
    assertThat(config.masterworkFieldRepairRadius).isEqualTo(16D);
    GolemMending placed = PlacedAdaptations.on(SkillGolemancy.ID, GolemMending::new);
    assertThat(ComponentHost.of(placed).reloadConfigSnapshot("masterworkFieldRepairFraction = 2.0\nmasterworkFieldRepairCooldownSeconds = 0\n",
        dataFolder.toPath().resolve("field.toml").toFile(), false)).isTrue();
    assertThat(placed.getConfig().masterworkFieldRepairFraction).isEqualTo(1D);
    assertThat(placed.getConfig().masterworkFieldRepairCooldownSeconds).isEqualTo(1);
    assertThat(placed.fieldRepairValues()).containsEntry("threshold", "30%").containsEntry("heal", "100%").containsEntry("cooldown", "1 seconds");
  }

  @Test
  void itemCountsRoundUpSoARepairNeverCostsLess() {
    assertThat(MendingRules.itemsFor(40D, 8D)).isEqualTo(5);
    assertThat(MendingRules.itemsFor(41D, 8D)).isEqualTo(6);
    assertThat(MendingRules.itemsFor(20D, 8D)).isEqualTo(3);
    assertThat(MendingRules.itemsFor(0D, 8D)).isZero();
    assertThat(MendingRules.repairItem(GolemBody.FROST)).isEqualTo(Id.minecraft("snow_block"));
    assertThat(MendingRules.repairPerItem(GolemBody.IRON, new GolemMending.Config(), 5)).isEqualTo(50D);
    assertThat(MendingRules.repairPerItem(GolemBody.COPPER, new GolemMending.Config(), 0)).isZero();
  }

  private GolemHandle handle(GolemBody body) {
    GolemHandle handle = mock(GolemHandle.class);
    lenient().when(handle.id()).thenReturn(UUID.randomUUID());
    lenient().when(handle.body()).thenReturn(body);
    return handle;
  }

  private void give(Id type, int amount) {
    inventory.addItem(new FakeItem(type, amount));
  }

  private int count(Id type) {
    int total = 0;
    for (ItemRef stack : inventory.contents()) {
      if (!stack.isEmpty() && stack.type().equals(type)) {
        total += stack.amount();
      }
    }
    return total;
  }
}
