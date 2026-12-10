package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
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

/** Rift leading Golemancy, second ability: Taglock Swap tags your own golem and swaps places with it on the throw. */
class TaglockSwapTest {
  private static final Id PEARL = Id.minecraft("ender_pearl");

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillGolemancy.class));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.empty());
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void throwingThePearlSwapsYouWithYourTaggedGolem() {
    bench.ability("rift", "golemancy", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "golemancy", AbilitySlot.SECOND, TaglockSwap.class)).isNotNull();
    FakeLiving golem = golem(bench.player.uuid(), 3.5D);

    EntityDamageByEntityEvent hit = tag(golem);
    assertThat(hit.isCancelled()).isTrue();
    golem.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 12.5D));

    PlayerInteractEvent toss = toss();

    assertThat(toss.useItem()).isEqualTo(UseResult.DENY);
    assertThat(bench.player.location().z()).isCloseTo(12.5D, within(1.0E-9D));
    assertThat(golem.location().z()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(bench.count(PEARL)).isZero();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aGolemPastTheFirstLevelRangeIsOnlyReachedAtTheTopLevel() {
    bench.ability("rift", "golemancy", AbilitySlot.SECOND, 1);
    FakeLiving golem = golem(bench.player.uuid(), 3.5D);
    tag(golem);
    golem.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 28.5D));

    toss();
    assertThat(bench.player.location().z()).isCloseTo(0.5D, within(1.0E-9D));

    bench.kit.learn("rift", "golemancy", AbilitySlot.SECOND, 3);
    toss();
    assertThat(bench.player.location().z()).isCloseTo(28.5D, within(1.0E-9D));
  }

  @Test
  void aHitTheGolemGuardAlreadyCancelledStillTagsTheGolem() {
    bench.ability("rift", "golemancy", AbilitySlot.SECOND, 1);
    FakeLiving golem = golem(bench.player.uuid(), 3.5D);
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(PEARL, 1));

    BridgedPost.post(bench.adapt.bus(), () -> {
      EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(golem, bench.player, bench.player,
          DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY);
      hit.setCancelled(true);
      return hit;
    });

    assertThat(RiftTaglockMarks.target(bench.player.inventory().mainHand(), "golem")).isEqualTo(golem.uuid().toString());
  }

  @Test
  void aPearlWhoseGolemIsNoLongerYoursTurnsBackIntoAPlainPearl() {
    bench.ability("rift", "golemancy", AbilitySlot.SECOND, 3);
    FakeLiving golem = golem(bench.player.uuid(), 3.5D);
    tag(golem);
    runtime.when(() -> GolemancyRuntime.handle(golem)).thenReturn(Optional.empty());

    toss();

    assertThat(RiftTaglockMarks.isPlainPearl(bench.player.inventory().mainHand())).isTrue();
    assertThat(bench.count(PEARL)).isEqualTo(1);
  }

  @Test
  void aTaggedPearlTurnsBackIntoAPlainPearlOnceTheAbilityIsGone() {
    bench.ability("rift", "golemancy", AbilitySlot.SECOND, 1);
    tag(golem(bench.player.uuid(), 3.5D));
    bench.kit.learn("rift", "golemancy", AbilitySlot.SECOND, 0);

    toss();

    assertThat(RiftTaglockMarks.isPlainPearl(bench.player.inventory().mainHand())).isTrue();
    assertThat(bench.count(PEARL)).isEqualTo(1);
  }

  @Test
  void aPearlWhoseGolemIsNotLoadedTurnsBackIntoAPlainPearl() {
    bench.ability("rift", "golemancy", AbilitySlot.SECOND, 3);
    FakeLiving golem = bench.world.add(new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D)));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(bench.player.uuid());
    runtime.when(() -> GolemancyRuntime.handle(golem)).thenReturn(Optional.of(handle));
    tag(golem);

    toss();

    assertThat(RiftTaglockMarks.isPlainPearl(bench.player.inventory().mainHand())).isTrue();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aMarkedPearlCanBeMarkedForAnotherGolem() {
    bench.ability("rift", "golemancy", AbilitySlot.SECOND, 3);
    tag(golem(bench.player.uuid(), 3.5D));
    FakeLiving second = golem(bench.player.uuid(), 2.5D);

    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, second, 1D, false);

    assertThat(RiftTaglockMarks.target(bench.player.inventory().mainHand(), "golem")).isEqualTo(second.uuid().toString());
  }

  @Test
  void someoneElsesGolemCannotBeTagged() {
    bench.ability("rift", "golemancy", AbilitySlot.SECOND, 3);
    FakeLiving golem = golem(UUID.randomUUID(), 3.5D);

    tag(golem);

    assertThat(RiftTaglockMarks.target(bench.player.inventory().mainHand(), "golem")).isNull();
  }

  private FakeLiving golem(UUID owner, double z) {
    FakeLiving golem = bench.world.add(new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, 0.5D, SignatureBench.Y, z)));
    bench.platform.host().track(golem);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(owner);
    runtime.when(() -> GolemancyRuntime.handle(golem)).thenReturn(Optional.of(handle));
    return golem;
  }

  private EntityDamageByEntityEvent tag(FakeLiving golem) {
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(PEARL, 1));
    return bench.kit.hit(bench.player, golem, 1D, false);
  }

  private PlayerInteractEvent toss() {
    bench.player.setSneaking(false);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
