package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityInsideBlockEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Herbalism, third ability: the biome's plants rise round you and hamper the mobs inside. */
class NativeThicketTest {
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id CACTUS = Id.minecraft("cactus");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private NativeThicket thicket;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHerbalism.class));
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    ground("grass_block");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void biomesPickTheirPlants() {
    assertThat(ThicketPlants.kind(Id.minecraft("snowy_taiga"))).isEqualTo(ThicketPlants.Kind.THORNS);
    assertThat(ThicketPlants.kind(Id.minecraft("desert"))).isEqualTo(ThicketPlants.Kind.CACTUS);
    assertThat(ThicketPlants.kind(Id.minecraft("jungle"))).isEqualTo(ThicketPlants.Kind.VINES);
    assertThat(ThicketPlants.kind(Id.minecraft("warm_ocean"))).isEqualTo(ThicketPlants.Kind.KELP);
    assertThat(ThicketPlants.kind(Id.minecraft("dark_forest"))).isEqualTo(ThicketPlants.Kind.MUSHROOMS);
    assertThat(ThicketPlants.kind(Id.minecraft("plains"))).isEqualTo(ThicketPlants.Kind.GRASS);
    assertThat(ThicketPlants.kind(Id.minecraft("the_end"))).isNull();
  }

  @Test
  void aTaigaThicketRaisesBerryBushes() {
    learn(1);

    assertThat(thicket.raise(bench.player, 1, ThicketPlants.Kind.THORNS)).isTrue();

    assertThat(at(3, 0).type()).isEqualTo(BUSH);
    assertThat(at(0, 0).isAir()).isTrue();
  }

  @Test
  void aDesertThicketRaisesCactus() {
    ground("sand");
    learn(1);

    assertThat(thicket.raise(bench.player, 1, ThicketPlants.Kind.CACTUS)).isTrue();

    assertThat(at(2, 0).type()).isEqualTo(CACTUS);
    assertThat(at(3, 0).isAir()).isTrue();
  }

  @Test
  void theTopLevelReachesFurther() {
    learn(1);
    thicket.raise(bench.player, 1, ThicketPlants.Kind.THORNS);
    assertThat(at(8, 0).isAir()).isTrue();

    thicket.raise(bench.player, 3, ThicketPlants.Kind.THORNS);
    bench.advance(5);

    assertThat(at(8, 0).type()).isEqualTo(BUSH);
  }

  @Test
  void anUnvisitedBiomeRefusesAndAVisitedOneRaises() {
    learn(1);

    swap();
    assertThat(at(3, 0).isAir()).isTrue();

    AdaptApi.players().find(bench.player).orElseThrow().discover(DiscoveryKind.BIOME, "minecraft:plains");
    swap();

    assertThat(at(3, 0).type()).isNotEqualTo(Id.minecraft("air"));
    assertThat(bench.ready(thicket)).isFalse();
  }

  @Test
  void onlyNaturalGroundIsUsed() {
    ground("stone");
    learn(1);

    assertThat(thicket.raise(bench.player, 1, ThicketPlants.Kind.THORNS)).isFalse();

    assertThat(at(3, 0).isAir()).isTrue();
  }

  @Test
  void placedGroundIsLeftAlone() {
    FakePlacements placements = new FakePlacements();
    AdaptPorts.install(WorldDataPort.class, placements);
    BlockRef placed = bench.world.blockAt(3, Y - 1, 0);
    placements.setPlacement(placed, new WorldDataPort.Placement((int) (System.currentTimeMillis() / 1000L), 0, 0));
    learn(1);

    thicket.raise(bench.player, 1, ThicketPlants.Kind.THORNS);

    assertThat(at(3, 0).isAir()).isTrue();
    assertThat(at(4, 0).type()).isEqualTo(BUSH);
  }

  @Test
  void aMobInTheThornsIsSlowedAndCut() {
    learn(1);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 3.5D, 0.5D);

    thicket.raise(bench.player, 1, ThicketPlants.Kind.THORNS);
    bench.advance(25);

    assertThat(zombie.health()).isLessThan(20D);
    assertThat(zombie.effect(SLOWNESS)).isNotNull();
  }

  @Test
  void aPlayerInTheThornsTakesNoDamageAndIsSlowedBriefly() {
    learn(1);
    FakePlayer walker = bench.platform.player("Walker", 3.5D, Y, 0.5D);
    thicket.raise(bench.player, 1, ThicketPlants.Kind.THORNS);
    BlockRef bush = at(3, 0);

    EntityInsideBlockEvent inside = bench.adapt.post(new EntityInsideBlockEvent(walker, bush));
    EntityDamageByBlockEvent prick = bench.adapt.post(new EntityDamageByBlockEvent(walker, bush, DamageCause.CONTACT,
        Id.minecraft("sweet_berry_bush"), 1D, FinalDamage.IDENTITY, BlockedDamage.NONE));
    bench.advance(12);

    assertThat(inside.isCancelled()).isTrue();
    assertThat(prick.isCancelled()).isTrue();
    EffectInstance slow = walker.effect(SLOWNESS);
    assertThat(slow).isNotNull();
    assertThat(slow.amplifier()).isZero();
    assertThat(slow.durationTicks()).isLessThanOrEqualTo(40);
  }

  @Test
  void thePlantsGoWhenTheirTimeIsUp() {
    learn(1);
    thicket.raise(bench.player, 1, ThicketPlants.Kind.THORNS);
    assertThat(at(3, 0).type()).isEqualTo(BUSH);

    bench.advance(130);

    assertThat(at(3, 0).isAir()).isTrue();
  }

  @Test
  void thePlantsGoOnShutdown() {
    learn(1);
    thicket.raise(bench.player, 1, ThicketPlants.Kind.THORNS);

    bench.restart();

    assertThat(at(3, 0).isAir()).isTrue();
  }

  @Test
  void aBrokenPlantDropsNothing() {
    learn(1);
    thicket.raise(bench.player, 1, ThicketPlants.Kind.THORNS);

    BlockBreakEvent broken = bench.breakBlock(at(3, 0));

    assertThat(broken.dropItems()).isFalse();
  }

  @Test
  void aClaimRefusesThePlants() {
    learn(1);
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      assertThat(thicket.raise(bench.player, 1, ThicketPlants.Kind.THORNS)).isFalse();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(at(3, 0).isAir()).isTrue();
  }

  private void learn(int level) {
    bench.ability("discovery", "herbalism", AbilitySlot.THIRD, level);
    thicket = bench.handler("discovery", "herbalism", AbilitySlot.THIRD, NativeThicket.class);
  }

  private void ground(String type) {
    for (int x = -10; x <= 10; x++) {
      for (int z = -10; z <= 10; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of(type));
      }
    }
  }

  private BlockRef at(int x, int z) {
    return bench.world.blockAt(x, Y, z);
  }

  private void swap() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }
}
