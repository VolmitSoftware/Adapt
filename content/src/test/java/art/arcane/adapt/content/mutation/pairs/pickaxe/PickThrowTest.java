package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Pickaxes leading Axes, first ability: Pick Throw hurls the pickaxe, mines or smashes at the far end and brings it home. */
class PickThrowTest {
  private static final int Y = SignatureBench.Y;
  private static final int EYE = Y + 1;
  private static final Id IRON_ORE = Id.minecraft("iron_ore");
  private static final Id RAW_IRON = Id.minecraft("raw_iron");
  private static final Id PICKAXE = Id.minecraft("diamond_pickaxe");
  private static final Id SNOWBALL = Id.minecraft("snowball");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAxes.class));
    bench.kit.mutate("pickaxe", "axes");
    pickaxe = PickaxeKit.pickaxe(bench);
    bench.upgrade("axes", Worldsplitter.class, 1);
    bench.world.drops(IRON_ORE, List.of(new FakeItem(RAW_IRON, 1)));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.kit.learn("pickaxe", "axes", AbilitySlot.FIRST, level);
  }

  private BlockRef wall(int z, String center) {
    for (int x = -3; x <= 3; x++) {
      for (int y = Y - 1; y <= Y + 4; y++) {
        bench.world.set(x, y, z, "stone");
      }
    }
    bench.world.set(0, EYE, z, center);
    return bench.world.blockAt(0, EYE, z);
  }

  private boolean swap() {
    PlayerSwapHandItemsEvent event = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    return event.isCancelled();
  }

  private ProjectileRef flying() {
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef projectile && projectile.isValid() && SNOWBALL.equals(projectile.type())) {
        return projectile;
      }
    }
    throw new AssertionError("Nothing is flying");
  }

  private void landOn(BlockRef block) {
    bench.adapt.post(new ProjectileHitEvent(flying(), null, block, BlockFace.UP));
    bench.advance(12);
  }

  private void landOn(FakeLiving target) {
    ProjectileRef pick = flying();
    pick.teleport(target.location(), TeleportCause.PLUGIN);
    bench.adapt.post(new ProjectileHitEvent(pick, target, null, null));
    bench.advance(12);
  }

  private int carried(Id type) {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, x, 61D, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  @Test
  void throwsThePickaxeAndItReturnsToTheSameSlot() {
    learn(1);
    BlockRef ore = wall(10, "iron_ore");
    int slot = bench.player.inventory().heldSlot();

    assertThat(swap()).isTrue();
    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
    landOn(ore);

    assertThat(bench.player.inventory().item(slot).type()).isEqualTo(PICKAXE);
    assertThat(ore.isAir()).isTrue();
  }

  @Test
  void anOreHitMinesTheWholeVeinWithMotherlode() {
    learn(1);
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    BlockRef ore = wall(10, "iron_ore");
    bench.world.set(1, EYE, 10, "iron_ore");
    bench.world.set(1, EYE + 1, 10, "iron_ore");

    swap();
    landOn(ore);

    assertThat(ore.isAir()).isTrue();
    assertThat(bench.world.blockAt(1, EYE, 10).isAir()).isTrue();
    assertThat(bench.world.blockAt(1, EYE + 1, 10).isAir()).isTrue();
    assertThat(carried(RAW_IRON) + carried(Id.minecraft("iron_ingot"))).isEqualTo(3);
  }

  @Test
  void withoutMotherlodeOnlyTheStruckOreBreaks() {
    learn(1);
    BlockRef ore = wall(10, "iron_ore");
    bench.world.set(1, EYE, 10, "iron_ore");

    swap();
    landOn(ore);

    assertThat(ore.isAir()).isTrue();
    assertThat(bench.world.blockAt(1, EYE, 10).type()).isEqualTo(IRON_ORE);
  }

  @Test
  void aRockHitBoresTheThreeByThreeFace() {
    learn(1);
    BlockRef center = wall(10, "stone");

    swap();
    landOn(center);

    for (int x = -1; x <= 1; x++) {
      for (int y = EYE - 1; y <= EYE + 1; y++) {
        assertThat(bench.world.blockAt(x, y, 10).isAir()).as("%d %d", x, y).isTrue();
      }
    }
    assertThat(bench.world.blockAt(2, EYE, 10).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(bench.world.blockAt(0, EYE + 2, 10).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void theDropsComeBackWithThePickaxeNotOnTheFloorOfTheWall() {
    learn(1);
    BlockRef ore = wall(10, "iron_ore");

    swap();
    bench.adapt.post(new ProjectileHitEvent(flying(), null, ore, BlockFace.UP));
    bench.advance(1);
    assertThat(bench.world.items()).isEmpty();
    bench.advance(12);

    assertThat(carried(RAW_IRON)).isEqualTo(1);
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void eachBlockItBrokeWearsThePickaxeOnceItIsBack() {
    learn(1);
    BlockRef center = wall(10, "stone");

    swap();
    landOn(center);

    ItemRef back = bench.player.inventory().item(bench.player.inventory().heldSlot());
    assertThat(back.damage()).isGreaterThanOrEqualTo(9);
  }

  @Test
  void aCreatureHitSmashesTheHostilesAroundTheImpactForHalf() {
    learn(2);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 8D);
    FakeLiving struck = zombie(0.5D, 10.5D);
    FakeLiving near = zombie(3.0D, 10.5D);
    FakeLiving far = zombie(6.0D, 10.5D);

    swap();
    landOn(struck);

    assertThat(struck.damageTaken()).isGreaterThanOrEqualTo(8D);
    assertThat(near.damageTaken()).isCloseTo(4D, within(1.0E-6D));
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void theSmashRadiusGrowsWithTheLevel() {
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 8D);
    learn(1);
    FakeLiving struck = zombie(0.5D, 10.5D);
    FakeLiving edge = zombie(3.0D, 10.5D);
    swap();
    landOn(struck);
    assertThat(edge.damageTaken()).isZero();
    assertThat(bench.handler("pickaxe", "axes", AbilitySlot.FIRST, PickThrow.class).cooldownMillis(1)).isEqualTo(4_000L);
    assertThat(bench.handler("pickaxe", "axes", AbilitySlot.FIRST, PickThrow.class).cooldownMillis(3)).isEqualTo(2_000L);
  }

  @Test
  void eachCreatureItStrikesGainsAShredStackWithSunderingCleave() {
    learn(2);
    bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving struck = zombie(0.5D, 10.5D);
    FakeLiving near = zombie(2.5D, 10.5D);

    swap();
    landOn(struck);

    assertThat(AxesKit.sunderStacks(bench.player, struck)).isGreaterThanOrEqualTo(1);
    assertThat(AxesKit.sunderStacks(bench.player, near)).isEqualTo(1);
  }

  @Test
  void thePickaxeSurvivesALogoutInFlight() {
    learn(1);
    wall(10, "iron_ore");

    swap();
    ProjectileRef pick = flying();
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.adapt.post(new ProjectileHitEvent(pick, null, bench.world.blockAt(0, EYE, 10), BlockFace.UP));
    bench.advance(12);

    int held = carried(PICKAXE);
    long lying = bench.world.items().stream().filter((EntityRef item) -> item.isValid()).count();
    assertThat(held + lying).isEqualTo(1);
  }

  @Test
  void aPlacedBlockIsNotMined() {
    learn(1);
    BlockRef ore = wall(10, "iron_ore");

    swap();
    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      landOn(ore);
    }

    assertThat(ore.type()).isEqualTo(IRON_ORE);
    assertThat(bench.player.inventory().item(bench.player.inventory().heldSlot()).type()).isEqualTo(PICKAXE);
  }

  @Test
  void aSecondThrowWaitsForTheCooldown() {
    learn(1);
    BlockRef ore = wall(10, "iron_ore");
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_PICK_THROW);

    swap();
    landOn(ore);
    bench.world.set(0, EYE, 10, "iron_ore");
    swap();

    assertThat(cues).hasSize(2);
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(PICKAXE);
    assertThat(bench.ready(bench.handler("pickaxe", "axes", AbilitySlot.FIRST, PickThrow.class))).isFalse();
  }

  @Test
  void sneakingOrAnotherToolDoesNotThrow() {
    learn(1);
    bench.player.setSneaking(true);
    swap();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(PICKAXE);
    bench.player.setSneaking(false);
    bench.player.holding(FakeItem.of("stick"));
    swap();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("stick"));
  }
}
