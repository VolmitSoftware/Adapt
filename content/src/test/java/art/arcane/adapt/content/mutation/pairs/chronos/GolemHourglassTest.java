package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.engine.addon.GolemData;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.GolemSnapshot;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Chronos leading Golemancy, third ability: Golem Hourglass keeps a fallen golem for a Time in a Bottle. */
class GolemHourglassTest {
  private static final Id INTERACTION = Id.minecraft("interaction");
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final int LEVEL_ONE_WINDOW_TICKS = 60 * 20;

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<GolemancyRuntime> runtime;
  private GolemRegistry registry;
  private final Map<UUID, GolemHandle> handles = new HashMap<>();
  private final List<GolemRegistry.Restore> awakened = new ArrayList<>();
  private final UUID golemId = UUID.randomUUID();
  private GolemHandle revivedHandle;
  private FakeMob body;
  private GolemSnapshot snapshot;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillGolemancy.class));
    GolemData.declare();
    snapshot = snapshot();
    body = golemBody(3.5D);
    registry = mock(GolemRegistry.class);
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any())).thenAnswer((org.mockito.invocation.InvocationOnMock call) -> {
      EntityRef entity = call.getArgument(0);
      return Optional.ofNullable(entity == null ? null : handles.get(entity.uuid()));
    });
    GolemHandle handle = handle(body);
    when(registry.snapshot(handle)).thenReturn(snapshot);
    when(registry.awaken(any(), any(), any(), any())).thenAnswer((org.mockito.invocation.InvocationOnMock call) -> {
      awakened.add(call.getArgument(2));
      FakeMob reborn = golemBody(3.5D);
      revivedHandle = handle(reborn);
      return Optional.of(revivedHandle);
    });
    roster().add(new GolemRoster.Binding(golemId, GolemBody.IRON, GolemCoreType.GUARDIAN, bench.world.uid(),
        GolemRoster.chunkKey(0, 0), 1L));
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void aDeadGolemLeavesAMarkerAndNoDrops() {
    ability(1);

    EntityDeathEvent death = die(body, List.of(new FakeItem(Id.minecraft("iron_ingot"), 3), new FakeItem(Id.minecraft("poppy"), 1)), 7);

    assertThat(death.drops()).isEmpty();
    assertThat(death.droppedExp()).isZero();
    assertThat(markers()).singleElement().satisfies((EntityRef marker) -> {
      assertThat(marker.location().x()).isEqualTo(3.5D);
      assertThat(marker.location().z()).isEqualTo(0.5D);
    });
    assertThat(roster().golem(golemId).orElseThrow().status()).isEqualTo(GolemRoster.Status.SHATTERED);
  }

  @Test
  void theMarkerCueCarriesTheFrameColourAndTheWholeWindow() {
    ability(2);
    List<AdaptEffectEvent> cues = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE || event.type() == AdaptEffectEvent.Type.ATTACH) {
        cues.add(event);
      }
    });

    die(body, List.of(), 0);

    assertThat(cues).filteredOn((AdaptEffectEvent event) -> GolemHourglass.CUE.equals(event.cue())).isNotEmpty()
        .allSatisfy((AdaptEffectEvent event) -> assertThat(event.args().integer("ticks", 0)).isBetween(90 * 20 - 2, 90 * 20));
  }

  @Test
  void revivalRestoresRunesAndCore() {
    ability(1);
    bottle(200D);
    die(body, List.of(new FakeItem(Id.minecraft("iron_ingot"), 3)), 7);

    click(bench.player);

    assertThat(awakened).hasSize(1);
    GolemRegistry.Restore restore = awakened.get(0);
    assertThat(restore.from()).isEqualTo(GolemRoster.Status.SHATTERED);
    GolemSnapshot back = GolemSnapshot.fromJson(restore.item().state()).orElseThrow();
    assertThat(back.runes()).containsExactly(new GolemRune(GolemRuneType.SWIFTNESS, 2));
    assertThat(back.cores()).containsExactly(GolemCoreType.GUARDIAN);
    assertThat(back.masterwork()).isTrue();
    assertThat(back.name()).contains(GolemSnapshot.textName("Rusty"));
    verify(revivedHandle).setCarriedEncoded(List.of("carried-one"));
    verify(revivedHandle).setHeldEncoded("held-tool");
    assertThat(markers()).isEmpty();
    assertThat(bench.world.items()).isEmpty();
    assertThat(bench.world.experience()).isEmpty();
    assertThat(stored()).isCloseTo(80D, within(0.001D));
  }

  @Test
  void aLevelChangeScalesTheWindowAndThePrice() {
    ability(3);
    bottle(200D);
    die(body, List.of(new FakeItem(Id.minecraft("iron_ingot"), 3)), 0);

    bench.advance(LEVEL_ONE_WINDOW_TICKS + 100);
    assertThat(markers()).hasSize(1);
    click(bench.player);

    assertThat(awakened).hasSize(1);
    assertThat(stored()).isCloseTo(140D, within(0.001D));
  }

  @Test
  void expiryDropsTheHeldItems() {
    ability(1);
    die(body, List.of(new FakeItem(Id.minecraft("iron_ingot"), 3), new FakeItem(Id.minecraft("poppy"), 1)), 7);
    assertThat(bench.world.items()).isEmpty();

    bench.advance(LEVEL_ONE_WINDOW_TICKS + 1);

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isEqualTo(3);
    assertThat(bench.count(Id.minecraft("poppy"))).isEqualTo(1);
    assertThat(bench.world.experience()).containsExactly(7);
    assertThat(markers()).isEmpty();
    assertThat(roster().golem(golemId)).isEmpty();
  }

  @Test
  void theMarkerSurvivesARestart() {
    ability(1);
    die(body, List.of(new FakeItem(Id.minecraft("iron_ingot"), 3)), 0);
    assertThat(markers()).hasSize(1);

    bench.restart();
    GolemData.declare();
    assertThat(markers()).isEmpty();
    bench.advance(41);

    assertThat(markers()).hasSize(1);
    assertThat(bench.world.items()).isEmpty();
    bottle(200D);
    click(bench.player);
    assertThat(awakened).hasSize(1);
  }

  @Test
  void thePerGolemCooldownHolds() {
    ability(1);
    bottle(400D);
    die(body, List.of(), 0);
    click(bench.player);
    FakeMob reborn = (FakeMob) revivedHandle.entity();

    EntityDeathEvent again = die(reborn, List.of(new FakeItem(Id.minecraft("iron_ingot"), 2)), 0);

    assertThat(again.drops()).hasSize(1);
    assertThat(markers()).isEmpty();
  }

  @Test
  void aPackedStatueCannotBeRevived() {
    ability(1);
    bottle(200D);
    die(body, List.of(new FakeItem(Id.minecraft("iron_ingot"), 3)), 0);
    GolemRoster roster = roster();
    roster.transition(golemId, GolemRoster.Status.SHATTERED, GolemRoster.Status.ACTIVE);
    roster.stow(golemId, GolemRoster.Status.PACKED, "statue");

    click(bench.player);

    assertThat(awakened).isEmpty();
    assertThat(stored()).isCloseTo(200D, within(0.001D));
    assertThat(bench.count(Id.minecraft("iron_ingot"))).isEqualTo(3);
    assertThat(markers()).isEmpty();
  }

  @Test
  void withoutEnoughStoredTimeNothingReturns() {
    ability(1);
    bottle(100D);
    die(body, List.of(new FakeItem(Id.minecraft("iron_ingot"), 3)), 0);

    click(bench.player);

    assertThat(awakened).isEmpty();
    assertThat(stored()).isCloseTo(100D, within(0.001D));
    assertThat(markers()).hasSize(1);
    assertThat(bench.player.actionBars()).last().asString().contains("120");
  }

  @Test
  void onlyTheOwnerCanUseTheHourglass() {
    ability(1);
    die(body, List.of(), 0);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 4.5D, SignatureBench.Y, 0.5D)));
    bench.platform.host().track(rival);
    rival.inventory().setHand(Hand.MAIN_HAND, ChronoTimeBottle.withStoredSeconds(500D));

    PlayerInteractEntityEvent click = click(rival);

    assertThat(click.isCancelled()).isFalse();
    assertThat(awakened).isEmpty();
    assertThat(markers()).hasSize(1);
  }

  @Test
  void aGolemFarFromYouLeavesNothingBehind() {
    ability(1);
    FakeMob far = golemBody(60.5D);
    GolemHandle farHandle = handle(far);
    when(registry.snapshot(farHandle)).thenReturn(snapshot);

    EntityDeathEvent death = die(far, List.of(new FakeItem(Id.minecraft("iron_ingot"), 3)), 5);

    assertThat(death.drops()).hasSize(1);
    assertThat(death.droppedExp()).isEqualTo(5);
    assertThat(markers()).isEmpty();
  }

  @Test
  void nothingHappensWithoutTheAbility() {
    bench.kit.mutate("chronos", "golemancy");

    EntityDeathEvent death = die(body, List.of(new FakeItem(Id.minecraft("iron_ingot"), 3)), 0);

    assertThat(death.drops()).hasSize(1);
    assertThat(markers()).isEmpty();
  }

  private void ability(int level) {
    bench.ability("chronos", "golemancy", AbilitySlot.THIRD, level);
  }

  private FakeMob golemBody(double x) {
    return FakeMob.at(bench.world, IRON_GOLEM, x, SignatureBench.Y, 0.5D);
  }

  private GolemHandle handle(FakeMob entity) {
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(golemId);
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.body()).thenReturn(GolemBody.IRON);
    when(handle.isValidated()).thenReturn(true);
    when(handle.entity()).thenReturn(entity);
    handles.put(entity.uuid(), handle);
    return handle;
  }

  private GolemSnapshot snapshot() {
    GolemState state = GolemState.create(new GolemState.Seed(golemId, bench.player.uuid(), GolemBody.IRON, GolemCoreType.GUARDIAN,
        GolemAnchor.of(bench.world.uid(), 3, SignatureBench.Y, 0)));
    GolemSnapshot base = GolemSnapshot.capture(state, new GolemSnapshot.Traits(GolemSnapshot.textName("Rusty"), 30D, 0, false, true), 1L);
    return new GolemSnapshot(base.id(), base.owner(), base.body(), base.cores(), List.of(new GolemRune(GolemRuneType.SWIFTNESS, 2)),
        base.channels(), base.mode(), base.home(), base.homeChest(), base.customName(), base.stats(), true, base.snowTrail(),
        base.combatOff(), base.essence(), List.of("carried-one"), "held-tool", Map.of(), base.health(), base.maxHealthMark(),
        base.copperStage(), base.waxed(), base.playerCreated(), base.takenAt());
  }

  private GolemRoster roster() {
    return AdaptApi.players().find(bench.player.uuid()).orElseThrow().section(GolemRoster.section());
  }

  private EntityDeathEvent die(FakeMob golem, List<ItemRef> drops, int experience) {
    return bench.adapt.post(new EntityDeathEvent(golem, null, null, null, DamageCause.ENTITY_ATTACK, drops, experience));
  }

  private List<EntityRef> markers() {
    return bench.world.entities().stream().filter((EntityRef entity) -> entity.isValid() && INTERACTION.equals(entity.type())).toList();
  }

  private PlayerInteractEntityEvent click(FakePlayer who) {
    EntityRef marker = markers().get(0);
    return bench.adapt.post(new PlayerInteractEntityEvent(who, marker, Hand.MAIN_HAND, Vec3.ZERO));
  }

  private void bottle(double seconds) {
    bench.player.inventory().setHand(Hand.MAIN_HAND, ChronoTimeBottle.withStoredSeconds(seconds));
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().hand(Hand.MAIN_HAND));
  }
}
