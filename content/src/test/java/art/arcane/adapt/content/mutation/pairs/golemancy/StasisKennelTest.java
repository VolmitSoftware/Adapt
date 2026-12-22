package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.GrandOverseer;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Taming, third ability: Stasis Kennel holds a pet in place with the Crook. */
class StasisKennelTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillTaming.class;
  }

  @Override
  String partner() {
    return "taming";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void theCrookHoldsYourPetInStasis() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(GolemItems.crook());
    FakeLiving wolf = pet(2.5D);

    PlayerInteractEntityEvent e = click(wolf);

    assertThat(e.isCancelled()).isTrue();
    assertThat(wolf.hasAi()).isFalse();
    assertThat(wolf.isInvulnerable()).isTrue();
  }

  @Test
  void aSecondClickWakesIt() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(GolemItems.crook());
    FakeLiving wolf = pet(2.5D);

    click(wolf);
    bench.advance((int) (UseDebounce.REPEAT_TICKS + UseDebounce.LATE_TICKS) + 1);
    click(wolf);

    assertThat(wolf.hasAi()).isTrue();
    assertThat(wolf.isInvulnerable()).isFalse();
  }

  @Test
  void clicksInTheTicksAfterTheFreezeLeaveThePetHeld() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(GolemItems.crook());
    FakeLiving wolf = pet(2.5D);

    click(wolf);
    for (int tick = 1; tick <= 4; tick++) {
      bench.advance(1);
      assertThat(click(wolf).isCancelled()).isTrue();
      assertThat(wolf.hasAi()).isFalse();
      assertThat(wolf.isInvulnerable()).isTrue();
    }
  }

  @Test
  void aHeldFreezeClickNeverWakesThePetAndAFreshClickDoes() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(GolemItems.crook());
    FakeLiving wolf = pet(2.5D);
    click(wolf);
    for (int tick = 4; tick <= 40; tick += 4) {
      bench.advance(4);
      click(wolf);
      assertThat(wolf.hasAi()).isFalse();
    }

    bench.advance((int) (UseDebounce.REPEAT_TICKS + UseDebounce.LATE_TICKS) + 1);
    click(wolf);

    assertThat(wolf.hasAi()).isTrue();
    assertThat(wolf.isInvulnerable()).isFalse();
  }

  @Test
  void theFirstLevelHoldsTwoPets() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(GolemItems.crook());
    FakeLiving first = pet(2.5D);
    FakeLiving second = pet(3.5D);

    FakeLiving third = pet(4.5D);
    click(first);
    click(second);
    click(third);

    assertThat(first.hasAi()).isFalse();
    assertThat(second.hasAi()).isFalse();
    assertThat(third.hasAi()).isTrue();
  }

  @Test
  void withoutTheCrookNothingHappens() {
    learn(3);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(FakeItem.of("stick"));
    FakeLiving wolf = pet(2.5D);

    click(wolf);

    assertThat(wolf.hasAi()).isTrue();
  }

  @Test
  void aTimedFreezeThatUnloadsLeavesNoInvulnerablePet() {
    withTimedFreeze(() -> {
      FakeLiving wolf = frozenByTime();

      bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.UNLOAD, List.of(wolf)));

      assertThat(wolf.isInvulnerable()).isFalse();
    });
  }

  @Test
  void aPetLoadedStillMarkedFromATimedFreezeIsHealed() {
    withTimedFreeze(() -> {
      FakeLiving wolf = frozenByTime();

      bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD, List.of(wolf)));

      assertThat(wolf.isInvulnerable()).isFalse();
      assertThat(wolf.hasAi()).isTrue();
    });
  }

  @Test
  void aTimedFreezeEndsWhenItsTimeRunsOut() {
    withTimedFreeze(() -> {
      FakeLiving wolf = frozenByTime();

      bench.advance(20 * 60 * 60 + 1);

      assertThat(wolf.isInvulnerable()).isFalse();
    });
  }

  @Test
  void aPetFrozenWithoutTimeScalingStaysHeldThroughALoad() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(GolemItems.crook());
    FakeLiving wolf = pet(2.5D);
    click(wolf);

    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD, List.of(wolf)));

    assertThat(wolf.hasAi()).isFalse();
    assertThat(wolf.isInvulnerable()).isTrue();
  }

  private FakeLiving frozenByTime() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(GolemItems.crook());
    FakeLiving wolf = pet(2.5D);
    click(wolf);
    assertThat(wolf.isInvulnerable()).isTrue();
    return wolf;
  }

  /** Runs {@code body} where pets freeze by time scaling, as on modded servers, with no AI change. */
  private static void withTimedFreeze(Runnable body) {
    AdaptPorts.install(TimePort.class, new TimePort() {
      @Override
      public boolean scale(EntityRef entity, double factor, int ticks) {
        return true;
      }
    });
    try {
      body.run();
    } finally {
      AdaptPorts.uninstall(TimePort.class);
    }
  }

  private FakeLiving pet(double x) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    return bench.world.add(wolf);
  }

  private PlayerInteractEntityEvent click(FakeLiving pet) {
    return bench.adapt.post(new PlayerInteractEntityEvent(bench.player, pet, Hand.MAIN_HAND, new Vec3(0D, 0.5D, 0D)));
  }
}
