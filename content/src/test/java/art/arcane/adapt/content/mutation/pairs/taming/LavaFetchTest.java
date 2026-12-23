package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.adaptation.taming.TameFetcher;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Nether, second ability: wolves wade into lava for your drops. */
class LavaFetchTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillNether.class, "nether", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aWolfWadesInForAnItemInLava() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 3.5D, 61D, 0.5D), FakeItem.of("diamond")));

    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(1);

    assertThat(item.isInvulnerable()).isFalse();
    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isTrue();
    assertThat(wolf.hasEffect(Id.minecraft("fire_resistance"))).isTrue();
  }

  @Test
  void aBurningDropAnOrdinaryFetchRunsForIsStillSaved() {
    pets.learn(1);
    TameFetcher fetcher = new TameFetcher(pets.upgrade("taming", OneMind.class, 1), (PlayerRef owner) -> {
    });
    pets.upgrade("nether", Hellwalker.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 3.5D, 61D, 0.5D), FakeItem.of("diamond")));

    assertThat(fetcher.fetch(pets.player, (int level) ->
        new TameFetcher.Tuning(10D, 1D, 10D, 4, 4, 10D, 1D, 20_000L, 2))).isOne();

    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isTrue();
    assertThat(wolf.hasEffect(Id.minecraft("fire_resistance"))).isTrue();
  }

  @Test
  void aWolfStoppedAtTheShoreWadesOutAndBringsTheItemBack() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    for (int x = 2; x <= 6; x++) {
      pets.bench.world.set(new BlockPos(x, 61, 0), FakeBlockState.of("lava"));
    }
    FakeItemEntity item = pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 4.5D, 61D, 0.5D), FakeItem.of("diamond")));

    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(80);

    assertThat(item.isValid()).isFalse();
    assertThat(pets.bench.world.items()).anySatisfy((FakeItemEntity brought) -> {
      assertThat(brought.item().type()).isEqualTo(Id.minecraft("diamond"));
      assertThat(brought.location().distance(pets.player.location())).isLessThan(2.5D);
    });
  }

  @Test
  void aWolfAtTheShoreOfAPoolFlushWithTheGroundWadesInAndBringsTheItemBack() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
    pets.wolf(1.5D, 0.5D);
    for (int x = 2; x <= 6; x++) {
      pets.bench.world.set(new BlockPos(x, 60, 0), FakeBlockState.of("lava"));
    }
    FakeItemEntity item = pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 4.5D, 60.7D, 0.5D), FakeItem.of("diamond")));

    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(80);

    assertThat(item.isValid()).isFalse();
    assertThat(pets.bench.world.items()).anySatisfy((FakeItemEntity brought) -> {
      assertThat(brought.item().type()).isEqualTo(Id.minecraft("diamond"));
      assertThat(brought.location().distance(pets.player.location())).isLessThan(2.5D);
    });
  }

  @Test
  void aWolfInThePoolClimbsOntoTheShoreWithTheItem() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
    for (int x = 0; x <= 8; x++) {
      pets.bench.world.set(new BlockPos(x, 60, 0), FakeBlockState.of(x <= 3 ? "stone" : "lava"));
    }
    PetMob wolf = pets.wolf(5.5D, 0.5D);
    wolf.moveTo(new Loc(pets.bench.world, 5.5D, 60.2D, 0.5D));
    FakeItemEntity item = pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 7.5D, 60.5D, 0.5D), FakeItem.of("diamond")));

    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(80);

    assertThat(item.isValid()).isFalse();
    assertThat(wolf.location().blockY()).isEqualTo(61);
    assertThat(wolf.location().blockX()).isEqualTo(3);
  }

  @Test
  void anItemCatchingInLavaInReachIsSparedAndAWolfGoesForItAtOnce() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 3.5D, 61D, 0.5D), FakeItem.of("diamond")));

    EntityDamageEvent burn = pets.bench.adapt.post(new EntityDamageEvent(item, DamageCause.LAVA, Id.minecraft("lava"), 4D,
        FinalDamage.IDENTITY));

    assertThat(burn.isCancelled()).isTrue();
    assertThat(item.isInvulnerable()).isFalse();
    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isTrue();
    assertThat(wolf.hasEffect(Id.minecraft("fire_resistance"))).isTrue();
  }

  @Test
  void anItemInLavaWithNoWolfToFetchItBurns() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
    pets.bench.world.set(new BlockPos(3, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 3.5D, 61D, 0.5D), FakeItem.of("diamond")));

    EntityDamageEvent burn = pets.bench.adapt.post(new EntityDamageEvent(item, DamageCause.LAVA, Id.minecraft("lava"), 4D,
        FinalDamage.IDENTITY));

    assertThat(burn.isCancelled()).isFalse();
  }

  @Test
  void anItemOnDryGroundIsLeftToFetch() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 3.5D, 61D, 0.5D), FakeItem.of("diamond")));

    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }
  @Test
  void anItemCatchingFireOnAFireBlockIsSparedAndFetched() {
    ready(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 61, 0), FakeBlockState.of("fire"));
    FakeItemEntity item = item(3.5D, 61D);

    EntityDamageEvent burn = burn(item, DamageCause.FIRE);

    assertThat(burn.isCancelled()).isTrue();
    assertThat(item.isInvulnerable()).isFalse();
    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isTrue();
    assertThat(wolf.hasEffect(Id.minecraft("fire_resistance"))).isTrue();
  }

  @Test
  void anItemBurningTwentyBlocksAwayIsFetchedAtTheTopLevel() {
    ready(3);
    pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(20, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = item(20.5D, 61D);

    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isTrue();
  }

  @Test
  void anItemBurningFifteenBlocksAwayBurnsAtLevelOne() {
    ready(1);
    pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(15, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = item(15.5D, 61D);

    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isFalse();
  }

  @Test
  void anItemInLavaTenBlocksBelowIsLeftToBurn() {
    ready(3);
    pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 51, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = item(3.5D, 51D);

    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isFalse();
  }

  @Test
  void anItemAPlayerThrewBurns() {
    ready(3);
    pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = item(3.5D, 61D);
    item.setThrower(UUID.randomUUID());

    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isFalse();
  }

  @Test
  void anItemYouThrewBurns() {
    ready(3);
    pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = item(3.5D, 61D);
    item.setThrower(pets.player.uuid());

    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isFalse();
  }

  @Test
  void anItemNearerAnotherPlayerBurns() {
    ready(3);
    pets.wolf(1.5D, 0.5D);
    pets.bench.platform.player("Neighbour", 7.5D, 61D, 0.5D);
    pets.bench.world.set(new BlockPos(6, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = item(6.5D, 61D);

    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isFalse();
  }

  @Test
  void anotherPlayersOwnedDropBurns() {
    ready(3);
    pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = item(3.5D, 61D);
    item.setOwner(UUID.randomUUID());

    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isFalse();
  }

  @Test
  void anItemWhoseTripTimedOutIsNotSentAgain() {
    ready(3);
    pets.handler(LavaFetch.class).getConfig().tripMillis = -1L;
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity drop = item(3.5D, 61D);
    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(10);
    assertThat(wolf.pathedTo()).isNotNull();
    assertThat(drop.isInvulnerable()).isFalse();
    assertThat(burn(drop, DamageCause.LAVA).isCancelled()).isFalse();
    wolf.stopPathing();

    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(10);

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aNetheriteItemFloatingOnLavaIsFetchedByTheScan() {
    ready(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.bench.world.set(new BlockPos(10, 61, 0), FakeBlockState.of("lava"));
    FakeItemEntity item = pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 10.5D, 61D, 0.5D),
        FakeItem.of("netherite_ingot")));

    pets.handler(LavaFetch.class).onTick();
    pets.bench.advance(1);

    assertThat(item.isInvulnerable()).isFalse();
    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isTrue();
    assertThat(wolf.pathedTo()).isNotNull();
  }

  private void ready(int level) {
    pets.learn(level);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("nether", Hellwalker.class, 1);
  }

  private FakeItemEntity item(double x, double y) {
    return pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, x, y, 0.5D), FakeItem.of("diamond")));
  }

  private EntityDamageEvent burn(FakeItemEntity item, DamageCause cause) {
    return pets.bench.adapt.post(new EntityDamageEvent(item, cause, Id.minecraft("lava"), 4D, FinalDamage.IDENTITY));
  }
}
