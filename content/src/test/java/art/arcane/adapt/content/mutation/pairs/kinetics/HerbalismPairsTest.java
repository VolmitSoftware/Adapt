package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.KineticsTerminalToggle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Herbalism: Seeding Smash, Aerial Sowing and Bramble Shove. */
class HerbalismPairsTest {
  private static final int Y = SignatureBench.Y;
  private static final Id WHEAT = Id.minecraft("wheat");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "herbalism", SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void seedingSmashGrowsCropsAndSowsEmptyFarmland() {
    k.learn(AbilitySlot.FIRST, 1, SeedingSmash.class);
    k.holdMace();
    k.bench.player.inventory().setItem(5, FakeItem.of("wheat_seeds").copyWithAmount(4));
    k.ground("farmland");
    k.bench.world.set(1, Y - 1, 0, "farmland");
    k.bench.world.set(new BlockPos(1, Y, 0), FakeBlockState.of("wheat").with("age", "0"));
    k.bench.world.set(0, Y - 1, 2, "farmland");

    k.smash(k.zombie(3.5D, 3.5D), 4F);

    assertThat(k.bench.world.blockAt(1, Y, 0).state().age()).isEqualTo(1);
    assertThat(k.bench.world.blockAt(0, Y, 2).type()).isEqualTo(WHEAT);
  }

  @Test
  void seedingSmashNeedsSoil() {
    k.learn(AbilitySlot.FIRST, 3, SeedingSmash.class);
    k.holdMace();
    k.ground("stone");
    k.bench.world.set(1, Y - 1, 0, "farmland");
    k.bench.world.set(new BlockPos(1, Y, 0), FakeBlockState.of("wheat").with("age", "0"));

    k.smash(k.zombie(3.5D, 3.5D), 4F);

    assertThat(k.bench.world.blockAt(1, Y, 0).state().age()).isZero();
  }

  @Test
  void aerialSowingPlantsTheFarmlandBelowWhileHanging() {
    k.learn(AbilitySlot.SECOND, 1, AerialSowing.class);
    k.bench.player.inventory().setItem(5, FakeItem.of("wheat_seeds").copyWithAmount(4));
    k.bench.world.set(0, Y - 4, 0, "farmland");
    k.bench.player.setOnGround(false);
    hang();

    move();

    assertThat(k.bench.world.blockAt(0, Y - 3, 0).type()).isEqualTo(WHEAT);
  }

  @Test
  void aerialSowingNeedsTheHang() {
    k.learn(AbilitySlot.SECOND, 1, AerialSowing.class);
    k.bench.player.inventory().setItem(5, FakeItem.of("wheat_seeds").copyWithAmount(4));
    k.bench.world.set(0, Y - 4, 0, "farmland");
    k.bench.player.setOnGround(false);

    move();

    assertThat(k.bench.world.blockAt(0, Y - 3, 0).isAir()).isTrue();
  }

  @Test
  void brambleShoveSproutsABushThatWithers() {
    k.learn(AbilitySlot.THIRD, 1, BrambleShove.class);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 2D);
    k.bench.world.set(0, Y - 1, 2, "grass_block");

    k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    k.bench.advance(11);
    Id sprouted = k.bench.world.blockAt(0, Y, 2).type();
    k.bench.advance(61);

    assertThat(sprouted).isEqualTo(Id.minecraft("sweet_berry_bush"));
    assertThat(k.bench.world.blockAt(0, Y, 2).isAir()).isTrue();
  }

  @Test
  void brambleShoveNeedsASpear() {
    k.learn(AbilitySlot.THIRD, 1, BrambleShove.class);
    FakeLiving zombie = k.zombie(0.5D, 2D);
    k.bench.world.set(0, Y - 1, 2, "grass_block");

    k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    k.bench.advance(11);

    assertThat(k.bench.world.blockAt(0, Y, 2).isAir()).isTrue();
  }

  private void hang() {
    AdaptAttributeService.get().apply(k.bench.player, KineticsTerminalToggle.ID.toString(), "terminal-gravity",
        Attributes.GRAVITY, -0.4D, AttributeOperation.ADD_MULTIPLIED_TOTAL);
  }

  private void move() {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.1D, 0D, 0D)));
  }
}
