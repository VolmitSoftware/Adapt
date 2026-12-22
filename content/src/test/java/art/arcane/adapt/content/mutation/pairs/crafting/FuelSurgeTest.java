package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Crafting leading Golemancy, third ability: Fuel Surge overclocks your golems nearby for iron nuggets. */
class FuelSurgeTest {
  private static final Id NUGGET = Id.minecraft("iron_nugget");

  @TempDir
  Path data;

  private CraftingBench craft;
  private MockedStatic<GolemancyRuntime> runtime;
  private final List<GolemHandle> golems = new ArrayList<>();

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillGolemancy.class, "golemancy");
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(any(UUID.class))).thenAnswer(invocation -> {
      UUID owner = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle h) -> owner.equals(h.owner())).toList();
    });
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef entity = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle h) -> h.entity() == entity).findFirst();
    });
    craft.bench.player.holding(GolemItems.crook());
    craft.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    runtime.close();
    craft.close();
  }

  @Test
  void onlyYourGolemsWithinSixteenBlocksSurgeForTwoNuggetsEach() {
    learn(1);
    FakeMob near = golem(craft.bench.player.uuid(), 3D);
    FakeMob alsoNear = golem(craft.bench.player.uuid(), 10D);
    FakeMob far = golem(craft.bench.player.uuid(), 20D);
    FakeMob theirs = golem(UUID.randomUUID(), 2D);
    nuggets(10);

    PlayerInteractEvent e = press();

    assertThat(e.isCancelled()).isTrue();
    assertThat(craft.bench.count(NUGGET)).isEqualTo(6);
    assertThat(damage(near)).isCloseTo(16D, within(1.0E-6D));
    assertThat(damage(alsoNear)).isCloseTo(16D, within(1.0E-6D));
    assertThat(damage(far)).isCloseTo(10D, within(1.0E-6D));
    assertThat(damage(theirs)).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void aSurgingGolemHealsAFifthAndCannotBeKnockedBack() {
    learn(1);
    FakeMob golem = golem(craft.bench.player.uuid(), 3D);
    golem.setHealth(50D);
    nuggets(2);

    press();

    assertThat(golem.health()).isCloseTo(70D, within(1.0E-6D));
    assertThat(AdaptAttributeService.get().value(golem, Attributes.KNOCKBACK_RESISTANCE)).isGreaterThanOrEqualTo(1D);
  }

  @Test
  void withoutNuggetsNothingHappensAndNoCooldownStarts() {
    learn(1);
    FakeMob golem = golem(craft.bench.player.uuid(), 3D);

    press();
    assertThat(damage(golem)).isCloseTo(10D, within(1.0E-6D));

    nuggets(2);
    craft.bench.advance(10);
    press();

    assertThat(damage(golem)).isCloseTo(16D, within(1.0E-6D));
  }

  @Test
  void levelThreeDoublesDamageAndAGolemsWorkRate() {
    learn(3);
    FakeMob golem = golem(craft.bench.player.uuid(), 3D);
    nuggets(2);

    press();

    assertThat(damage(golem)).isCloseTo(20D, within(1.0E-6D));
    assertThat(GolemWorkSpeed.intervalMultiplier(golems.get(0))).isCloseTo(0.5D, within(1.0E-6D));
  }

  @Test
  void theBoostWearsOffWhenTheSurgeEnds() {
    learn(1);
    FakeMob golem = golem(craft.bench.player.uuid(), 3D);
    nuggets(2);
    press();

    craft.bench.advance(190);
    assertThat(damage(golem)).isCloseTo(16D, within(1.0E-6D));
    craft.bench.advance(20);

    assertThat(damage(golem)).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void shortOfNuggetsOnlyTheGolemsPaidForSurge() {
    learn(1);
    FakeMob first = golem(craft.bench.player.uuid(), 3D);
    FakeMob second = golem(craft.bench.player.uuid(), 6D);
    nuggets(3);

    press();

    assertThat(damage(first)).isCloseTo(16D, within(1.0E-6D));
    assertThat(damage(second)).isCloseTo(10D, within(1.0E-6D));
    assertThat(craft.bench.count(NUGGET)).isEqualTo(1);
  }

  private void learn(int level) {
    craft.ability(AbilitySlot.THIRD, level, FuelSurge.class);
  }

  private void nuggets(int amount) {
    craft.bench.player.inventory().addItem(new FakeItem(NUGGET, amount));
  }

  private double damage(FakeMob golem) {
    return AdaptAttributeService.get().value(golem, Attributes.ATTACK_DAMAGE);
  }

  private FakeMob golem(UUID owner, double x) {
    FakeMob mob = craft.bench.world.add(new FakeMob(GolemBody.IRON.entityType(),
        new Loc(craft.bench.world, x, SignatureBench.Y, 0.5D)) {
      @Override
      public double maxHealth() {
        return 100D;
      }
    });
    mob.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    mob.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    mob.setAttributeBase(Attributes.ATTACK_SPEED, 1D);
    mob.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0D);
    mob.setHealth(100D);
    craft.bench.platform.host().track(mob);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.owner()).thenReturn(owner);
    when(handle.entity()).thenReturn(mob);
    when(handle.body()).thenReturn(GolemBody.IRON);
    golems.add(handle);
    return mob;
  }

  private PlayerInteractEvent press() {
    return craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        craft.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
