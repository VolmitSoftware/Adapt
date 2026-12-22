package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Gravekeeper;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Excavation, third ability: a shovel digs natural rock like gravel and it crumbles to gravel. */
class WeatheredRockTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");
  private static final Id GRAVEL = Id.minecraft("gravel");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillExcavation.class));
    bench.world.drops(STONE, List.of(new FakeItem(COBBLESTONE, 1)));
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    bench.player.holding(FakeItem.tool("iron_shovel", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private WeatheredRock learn(int level) {
    bench.ability("chronos", "excavation", AbilitySlot.THIRD, level);
    return bench.handler("chronos", "excavation", AbilitySlot.THIRD, WeatheredRock.class);
  }

  private AttributeMod speed(WeatheredRock ability) {
    return bench.player.modifier(Attributes.BLOCK_BREAK_SPEED,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "weathered_rock"));
  }

  private BlockRef startDigging(String type) {
    BlockRef block = bench.world.set(0, Y, 3, type).blockAt(0, Y, 3);
    bench.adapt.post(new BlockDamageEvent(bench.player, block, bench.player.inventory().mainHand(), false));
    return block;
  }

  private void dig(BlockRef block) {
    bench.platform.protection().attemptBreak(bench.player, block);
    bench.advance(2);
  }

  @Test
  void shovelBreaksStoneAtGravelSpeed() {
    WeatheredRock ability = learn(1);

    BlockRef stone = startDigging("stone");

    assertThat(speed(ability)).isNotNull();
    double expected = (6D * Math.max(0.1D, stone.hardness()) / 0.6D * 100D / 30D) - 1D;
    assertThat(speed(ability).amount()).isCloseTo(expected, within(1.0E-6D));
  }

  @Test
  void anUnmutatedShovelStaysVanilla() {
    bench.kit.mutate("chronos", "excavation");

    dig(bench.world.set(0, Y, 3, "stone").blockAt(0, Y, 3));

    assertThat(bench.count(COBBLESTONE)).isEqualTo(1);
    assertThat(bench.count(GRAVEL)).isZero();
  }

  @Test
  void weatheredStoneDropsGravel() {
    learn(1);

    dig(bench.world.set(0, Y, 3, "stone").blockAt(0, Y, 3));
    dig(bench.world.set(0, Y, 3, "netherrack").blockAt(0, Y, 3));

    assertThat(bench.count(GRAVEL)).isEqualTo(1);
    assertThat(bench.count(COBBLESTONE)).isZero();
    assertThat(bench.count(Id.minecraft("soul_soil"))).isEqualTo(1);
  }

  @Test
  void oresAndPlacedBlocksAreNotWeathered() {
    WeatheredRock ability = learn(3);
    startDigging("iron_ore");
    assertThat(speed(ability)).isNull();

    PlacedBlocks marks = PlacedBlocks.install();
    try {
      BlockRef placed = bench.world.set(0, Y, 3, "stone").blockAt(0, Y, 3);
      XpProvenance.recordPlacement(placed, bench.player);
      bench.adapt.post(new BlockDamageEvent(bench.player, placed, bench.player.inventory().mainHand(), false));
      assertThat(speed(ability)).isNull();
      dig(placed);
    } finally {
      marks.uninstall();
    }
    assertThat(bench.count(GRAVEL)).isZero();
    assertThat(bench.count(COBBLESTONE)).isEqualTo(1);
  }

  @Test
  void landshaperPlaneIncludesRock() {
    learn(1);
    bench.upgrade("excavation", Landshaper.class, 1);
    bench.world.set(1, Y, 3, "stone");
    bench.world.set(-1, Y, 3, "iron_ore");

    dig(bench.world.set(0, Y, 3, "dirt").blockAt(0, Y, 3));
    bench.advance(10);

    assertThat(bench.world.blockAt(1, Y, 3).isAir()).as("natural stone carved").isTrue();
    assertThat(bench.world.blockAt(-1, Y, 3).type().path()).isEqualTo("iron_ore");
  }

  @Test
  void erosionIncludesRock() {
    learn(1);
    bench.kit.learn("chronos", "excavation", AbilitySlot.FIRST, 1);
    WatchBench.learnTimeLord(bench);
    bench.player.inventory().setHand(Hand.OFF_HAND, ChronoTimeBottle.withStoredSeconds(20D));
    for (int z = 4; z <= 6; z++) {
      bench.world.set(0, Y + 1, z, "stone");
    }

    dig(bench.world.set(0, Y + 1, 3, "dirt").blockAt(0, Y + 1, 3));
    bench.advance(25);

    assertThat(bench.world.blockAt(0, Y + 1, 4).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y + 1, 5).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y + 1, 6).type()).isEqualTo(STONE);
  }

  @Test
  void noTreasureRollsOnWeatheredRock() {
    learn(1);
    Gravekeeper keeper = bench.upgrade("excavation", Gravekeeper.class, 3);
    ErosionTest.configure(keeper, "treasureChanceBase", 1D);
    ErosionTest.configure(keeper, "boneChanceBase", 1D);
    ErosionTest.configure(keeper, "bonusChanceBase", 1D);

    dig(bench.world.set(0, Y, 3, "stone").blockAt(0, Y, 3));

    assertThat(bench.profile.getData().getStat("excavation.gravekeeper.finds")).isZero();
    assertThat(bench.count(GRAVEL)).isEqualTo(1);
  }

  @Test
  void protectedRockIsUntouched() {
    learn(1);
    bench.upgrade("excavation", Landshaper.class, 1);
    BlockRef claimed = bench.world.set(1, Y, 3, "stone").blockAt(1, Y, 3);
    Protector claim = refusing(claimed);
    AdaptApi.protection().register(claim);
    try {
      dig(bench.world.set(0, Y, 3, "dirt").blockAt(0, Y, 3));
      bench.advance(10);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(claimed.type()).isEqualTo(STONE);
    assertThat(bench.count(GRAVEL)).isZero();
  }

  private static Protector refusing(BlockRef at) {
    return new Protector() {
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
        return check != ProtectionCheck.BLOCK_BREAK || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }
}
