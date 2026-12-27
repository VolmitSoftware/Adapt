package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.adaptation.taming.TameFetcher;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Rift, second ability: fetched drops go to your ender chest. */
class VoidFetchTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillRift.class, "rift", AbilitySlot.SECOND);
    // One Mind's own fetch runs by the real clock and would bring the drop home the ordinary way.
    pets.player.data().set(DataKey.adapt("taming_whistle_fetch", DataCodecs.BOOLEAN), false);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aFetchedDropLandsInYourEnderChest() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("rift", PocketRealm.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 6.5D, 61D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(spot, FakeItem.of("diamond")));

    pets.handler(VoidFetch.class).onTick();
    pets.bench.advance(1);
    trip(wolf, spot);

    assertThat(pets.player.enderChest().contains(Id.minecraft("diamond"), 1)).isTrue();
  }

  @Test
  void theOwnerSeesAndHearsTheDropGoIntoTheEnderChest() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("rift", PocketRealm.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    Loc spot = new Loc(pets.bench.world, 6.5D, 61D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(spot, FakeItem.of("diamond")));

    pets.handler(VoidFetch.class).onTick();
    pets.bench.advance(1);
    trip(wolf, spot);

    assertThat(pets.bench.platform.fx().particles()).anySatisfy((RecordingFx.Particle particle) -> {
      assertThat(particle.spec()).isEqualTo(Particles.REVERSE_PORTAL);
      assertThat(new Vec3(particle.x(), particle.y(), particle.z()).distance(wolf.location().position())).isLessThan(2D);
    });
    assertThat(pets.player.heardSounds()).containsOnlyOnce(Sounds.BLOCK_ENDER_CHEST_OPEN);
  }

  @Test
  void aStackOverTheMinutesAllowanceStays() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("rift", PocketRealm.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 6.5D, 61D, 0.5D), FakeItem.of("cobblestone").copyWithAmount(20)));

    pets.handler(VoidFetch.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aDropAWolfRunsForIsNotFetchedASecondTime() {
    pets.learn(1);
    TameFetcher fetcher = fetcher();
    pets.upgrade("rift", PocketRealm.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 6.5D, 61D, 0.5D), FakeItem.of("diamond")));

    pets.handler(VoidFetch.class).onTick();
    pets.bench.advance(1);
    PetMob second = pets.wolf(3.5D, 0.5D);

    assertThat(wolf.pathedTo()).isNotNull();
    assertThat(fetch(fetcher)).isZero();
    assertThat(second.pathedTo()).isNull();
  }

  @Test
  void aWolfOnAnOrdinaryFetchIsNotSentAgain() {
    pets.learn(1);
    TameFetcher fetcher = fetcher();
    pets.upgrade("rift", PocketRealm.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    Loc stones = new Loc(pets.bench.world, 6.5D, 61D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(stones, FakeItem.of("cobblestone").copyWithAmount(20)));
    assertThat(fetch(fetcher)).isOne();
    Loc gem = new Loc(pets.bench.world, 0.5D, 61D, 4.5D);
    pets.bench.world.add(new FakeItemEntity(gem, FakeItem.of("diamond")));

    pets.handler(VoidFetch.class).onTick();
    pets.bench.advance(1);
    assertThat(wolf.pathedTo()).isEqualTo(stones);

    trip(wolf, stones);
    pets.handler(VoidFetch.class).onTick();
    pets.bench.advance(1);
    trip(wolf, gem);
    assertThat(pets.player.enderChest().contains(Id.minecraft("diamond"), 1)).isTrue();
  }

  /** The ordinary fetch, run by hand instead of by One Mind's clock. */
  private TameFetcher fetcher() {
    return new TameFetcher(pets.upgrade("taming", OneMind.class, 1), (PlayerRef owner) -> {
    });
  }

  private int fetch(TameFetcher fetcher) {
    return fetcher.fetch(pets.player, (int level) ->
        new TameFetcher.Tuning(10D, 1D, 10D, 4, 4, 10D, 1D, 20_000L, 2));
  }

  private void trip(PetMob wolf, Loc spot) {
    wolf.moveTo(spot);
    pets.bench.advance(5);
    wolf.moveTo(pets.player.location());
    pets.bench.advance(5);
  }
}
