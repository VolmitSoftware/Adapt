package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeDisplay;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Discovery, second ability: wolves sniff out suspicious blocks and bring a find. */
class RelicHoundTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillDiscovery.class, "discovery", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void anIdleWolfBringsAFindAndLeavesTheRelic() {
    ready(1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 60, 0), FakeBlockState.of("suspicious_sand"));

    fetch(wolf, new Loc(pets.bench.world, 5.5D, 61D, 0.5D));

    assertThat(pets.bench.world.blockAt(5, 60, 0).type()).isEqualTo(Id.minecraft("suspicious_sand"));
    assertThat(DiscoveryArchaeologist.companionFound(pets.bench.world.blockAt(5, 60, 0))).isTrue();
    assertThat(carried()).isPositive();
  }

  @Test
  void theFindIsSeenInTheWolfsMouthOnTheWayHome() {
    ready(1);
    pets.bench.world.spawnDisplays();
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 60, 0), FakeBlockState.of("suspicious_sand"));
    tick();
    assertThat(pets.bench.world.displays()).isEmpty();
    wolf.moveTo(new Loc(pets.bench.world, 5.5D, 61D, 0.5D));
    pets.bench.advance(5);

    assertThat(pets.bench.world.displays()).anyMatch(FakeDisplay::isValid);

    wolf.moveTo(pets.player.location());
    pets.bench.advance(5);
    assertThat(pets.bench.world.displays()).noneMatch(FakeDisplay::isValid);
    assertThat(carried()).isPositive();
  }

  @Test
  void plainSandIsLeftAlone() {
    ready(3);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 60, 0), FakeBlockState.of("sand"));

    tick();

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aWolfSniffsOutSuspiciousGravelBuriedUnderFourBlocks() {
    ready(1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 56, 0), FakeBlockState.of("suspicious_gravel"));
    for (int y = 57; y <= 60; y++) {
      pets.bench.world.set(new BlockPos(5, y, 0), FakeBlockState.of("dirt"));
    }

    tick();

    assertThat(wolf.pathedTo()).isEqualTo(new Loc(pets.bench.world, 5.5D, 61D, 0.5D));
  }

  @Test
  void aSniffedRelicIsNotWorkedTwice() {
    ready(3);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 60, 0), FakeBlockState.of("suspicious_sand"));
    DiscoveryArchaeologist.markCompanionFound(pets.bench.world.blockAt(5, 60, 0));

    tick();

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aRelicUnderASealedPocketIsSkipped() {
    ready(3);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 58, 0), FakeBlockState.of("suspicious_sand"));
    pets.bench.world.set(new BlockPos(5, 60, 0), FakeBlockState.of("stone"));

    tick();

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aRelicDeeperThanTheSniffDepthIsLeftAlone() {
    ready(3);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 54, 0), FakeBlockState.of("suspicious_sand"));
    for (int y = 55; y <= 60; y++) {
      pets.bench.world.set(new BlockPos(5, y, 0), FakeBlockState.of("dirt"));
    }

    tick();

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aRelicWhereTheOwnerMayNotBreakIsLeftAlone() {
    ready(3);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 60, 0), FakeBlockState.of("suspicious_sand"));
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                            @Nullable Id adaptation) {
        return check != ProtectionCheck.BLOCK_BREAK;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      tick();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aTripThatTimesOutBurnsNoCooldownAndIsNotResent() {
    ready(3);
    pets.handler(RelicHound.class).getConfig().tripMillis = -1L;
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 60, 0), FakeBlockState.of("suspicious_sand"));
    tick();
    assertThat(wolf.pathedTo()).isEqualTo(new Loc(pets.bench.world, 5.5D, 61D, 0.5D));
    pets.bench.advance(10);
    wolf.stopPathing();

    tick();
    assertThat(wolf.pathedTo()).isNull();

    pets.bench.world.set(new BlockPos(6, 60, 0), FakeBlockState.of("suspicious_gravel"));
    tick();
    assertThat(wolf.pathedTo()).isEqualTo(new Loc(pets.bench.world, 6.5D, 61D, 0.5D));
  }

  @Test
  void theWolfDoesNotDigAgainBeforeTheCooldown() {
    ready(3);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 60, 0), FakeBlockState.of("suspicious_sand"));
    fetch(wolf, new Loc(pets.bench.world, 5.5D, 61D, 0.5D));
    assertThat(carried()).isPositive();
    wolf.stopPathing();
    pets.bench.world.set(new BlockPos(6, 60, 0), FakeBlockState.of("suspicious_gravel"));

    tick();

    assertThat(wolf.pathedTo()).isNull();
  }

  private void ready(int level) {
    pets.learn(level);
    pets.upgrade("taming", OneMind.class, 1);
  }

  private void tick() {
    pets.handler(RelicHound.class).onTick();
    pets.bench.advance(1);
  }

  /** Runs one trip: the wolf is sent to {@code spot}, reaches it, then comes back to its owner. */
  private void fetch(PetMob wolf, Loc spot) {
    tick();
    assertThat(wolf.pathedTo()).isEqualTo(spot);
    wolf.moveTo(spot);
    pets.bench.advance(5);
    wolf.moveTo(pets.player.location());
    pets.bench.advance(5);
  }

  private long carried() {
    return pets.player.inventory().contents().stream().filter((ItemRef item) -> item != null && !item.isEmpty()).count();
  }
}
