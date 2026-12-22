package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.event.EventSubscription;
import art.arcane.adapt.api.event.SkillUnmutateEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MutationStoreTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<EventSubscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    MutationStore.register(registrar());
  }

  @AfterEach
  void stop() {
    for (EventSubscription subscription : subscriptions) {
      subscription.unsubscribe();
    }
    bench.close();
  }

  @Test
  void aPlayerValueRoundTripsAndSurvivesARestart() {
    MutationStore.PlayerSlot<String> slot = MutationStore.player(ability("architect", "chronos", AbilitySlot.FIRST),
        "waystone", DataCodecs.STRING, 64);
    assertThat(slot.get(bench.player)).isNull();
    assertThat(slot.getOr(bench.player, () -> "none")).isEqualTo("none");

    assertThat(slot.set(bench.player, "home")).isTrue();
    bench.restart();
    MutationStore.PlayerSlot<String> again = MutationStore.player(ability("architect", "chronos", AbilitySlot.FIRST),
        "waystone", DataCodecs.STRING, 64);

    assertThat(again.get(bench.player)).isEqualTo("home");
    assertThat(bench.player.data().hasAny(Id.adapt("mut/mutated/architect/adapt/chronos/signature/first/waystone")))
        .isTrue();
  }

  @Test
  void aValueOverTheCapIsRefusedAndTheOldOneKept() {
    MutationStore.PlayerSlot<long[]> slot = MutationStore.player(ability("architect", "chronos", AbilitySlot.FIRST),
        "bank", DataCodecs.LONG_ARRAY, 16);

    assertThat(slot.set(bench.player, new long[] {1L, 2L})).isTrue();
    assertThat(slot.set(bench.player, new long[] {1L, 2L, 3L})).isFalse();
    assertThat(slot.get(bench.player)).containsExactly(1L, 2L);

    assertThat(slot.set(bench.player, null)).isTrue();
    assertThat(slot.get(bench.player)).isNull();
  }

  @Test
  void clearRemovesThePlayerValue() {
    MutationStore.PlayerSlot<Integer> slot = MutationStore.player(ability("architect", "chronos", AbilitySlot.FIRST),
        "count", DataCodecs.INT, 4);
    slot.set(bench.player, 3);

    slot.clear(bench.player);

    assertThat(slot.get(bench.player)).isNull();
  }

  @Test
  void twoAbilitiesWithTheSameKeyDoNotCollide() {
    MutationStore.PlayerSlot<Integer> first = MutationStore.player(ability("architect", "chronos", AbilitySlot.FIRST),
        "count", DataCodecs.INT, 4);
    MutationStore.PlayerSlot<Integer> second = MutationStore.player(ability("architect", "chronos", AbilitySlot.SECOND),
        "count", DataCodecs.INT, 4);

    first.set(bench.player, 1);
    second.set(bench.player, 2);

    assertThat(first.get(bench.player)).isEqualTo(1);
    assertThat(second.get(bench.player)).isEqualTo(2);
  }

  @Test
  void unmutatingWipesOnlyThatPairsPlayerSlots() {
    MutationStore.PlayerSlot<Integer> split = MutationStore.player(ability("architect", "chronos", AbilitySlot.FIRST),
        "count", DataCodecs.INT, 4);
    MutationStore.PlayerSlot<Integer> kept = MutationStore.player(ability("chronos", "architect", AbilitySlot.SECOND),
        "count", DataCodecs.INT, 4);
    MutationStore.ChunkSlot<Integer> chunk = MutationStore.chunk(ability("architect", "chronos", AbilitySlot.FIRST),
        "site", DataCodecs.INT, 4);
    split.set(bench.player, 1);
    kept.set(bench.player, 2);
    chunk.set(bench.world, 0, 0, 3);

    bench.adapt.post(new SkillUnmutateEvent(bench.player, new SkillPair(Id.adapt("architect"), Id.adapt("chronos"))));

    assertThat(split.get(bench.player)).isNull();
    assertThat(kept.get(bench.player)).isEqualTo(2);
    assertThat(chunk.get(bench.world, 0, 0)).isEqualTo(3);
  }

  @Test
  void chunkValuesStayInTheirChunkAndNeedItLoaded() {
    MutationStore.ChunkSlot<String> slot = MutationStore.chunk(ability("architect", "chronos", AbilitySlot.SECOND),
        "owner", DataCodecs.STRING, 64);

    assertThat(slot.set(bench.world, 2, 3, "Builder")).isTrue();
    assertThat(slot.get(bench.world, 2, 3)).isEqualTo("Builder");
    assertThat(slot.get(bench.world, 2, 4)).isNull();
    assertThat(slot.set(bench.world, 2, 3, "x".repeat(65))).isFalse();

    bench.world.unloadChunk(2, 3);
    assertThat(slot.get(bench.world, 2, 3)).isNull();
    assertThat(slot.set(bench.world, 2, 3, "Other")).isFalse();
  }

  @Test
  void worldValuesLiveInTheSpawnChunk() {
    MutationStore.WorldSlot<Long> slot = MutationStore.world(ability("architect", "chronos", AbilitySlot.THIRD),
        "epoch", DataCodecs.LONG, 8);
    bench.world.spawnLocation(new Loc(bench.world, 40.0D, 64.0D, -20.0D));

    assertThat(slot.set(bench.world, 7L)).isTrue();
    assertThat(slot.get(bench.world)).isEqualTo(7L);
    assertThat(bench.world.chunkData(2, -2)
        .hasAny(Id.adapt("mut/mutated/architect/adapt/chronos/signature/third/epoch"))).isTrue();

    bench.world.unloadChunk(2, -2);
    assertThat(slot.get(bench.world)).isNull();
    assertThat(slot.set(bench.world, 8L)).isFalse();
  }

  @Test
  void oneKeyCannotBeTwoKindsOfSlot() {
    PairAbility<?> owner = ability("architect", "chronos", AbilitySlot.FIRST);
    MutationStore.player(owner, "shared", DataCodecs.INT, 4);

    assertThatThrownBy(() -> MutationStore.chunk(owner, "shared", DataCodecs.INT, 4))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private PairAbility<?> ability(String lead, String partner, AbilitySlot slot) {
    return (PairAbility<?>) bench.kit.adaptation(lead, partner, slot).getSignature();
  }

  private ContentRegistrar registrar() {
    return (ContentRegistrar) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {ContentRegistrar.class},
        (Object proxy, Method method, Object[] args) -> {
          if (method.getName().equals("listener")) {
            subscriptions.add(AdaptApi.events().subscribe(args[0]));
            return null;
          }
          throw new UnsupportedOperationException(method.getName());
        });
  }
}
