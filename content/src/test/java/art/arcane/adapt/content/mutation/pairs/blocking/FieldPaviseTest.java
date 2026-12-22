package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Crafting, third ability: Field Pavise plants a wall that sends shots back. */
class FieldPaviseTest {
  private static final int Y = SignatureBench.Y;
  private static final Id PLANKS = Id.minecraft("spruce_planks");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "crafting", SkillCrafting.class);
    shield.bench.platform.items().durability("shield", 336);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private void learn(int level) {
    shield.ability(AbilitySlot.THIRD, level, FieldPavise.class);
  }

  /** Puts a pavise in hand and right-clicks the ground at {@code z} straight ahead. */
  private void plant(int x, int z) {
    FakePlayer player = shield.bench.player;
    FakeItem item = FakeItem.tool("shield", 336);
    item.setDamage(36);
    player.inventory().setMainHand(FieldPavise.pavise(item));
    shield.bench.adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), shield.bench.world.blockAt(x, Y - 1, z), BlockFace.UP, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private int planks(int x, int z) {
    int count = 0;
    for (int dx = -1; dx <= 1; dx++) {
      for (int dy = 0; dy <= 1; dy++) {
        count += PLANKS.equals(shield.bench.world.blockAt(x + dx, Y + dy, z).type()) ? 1 : 0;
      }
    }
    return count;
  }

  private void step() {
    FakePlayer player = shield.bench.player;
    shield.bench.adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0.1D, 0D, 0D)));
  }

  private FakeProjectile arrow(EntityRef shooter) {
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, Y + 0.5D, 4.1D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0D, 0D, -1.5D));
    return arrow;
  }

  private ProjectileHitEvent shoot(EntityRef shooter) {
    return shield.bench.adapt.post(new ProjectileHitEvent(arrow(shooter), null, shield.bench.world.blockAt(0, Y, 3), BlockFace.SOUTH));
  }

  private List<FakeProjectile> flyingBack() {
    List<FakeProjectile> shots = new ArrayList<>();
    for (EntityRef entity : shield.bench.world.entities()) {
      if (entity instanceof FakeProjectile shot && shot.isValid() && shot.velocity().z() > 0D) {
        shots.add(shot);
      }
    }
    return shots;
  }

  private List<ItemRef> dropped() {
    List<ItemRef> items = new ArrayList<>();
    for (EntityRef entity : shield.bench.world.entities()) {
      if (entity instanceof ItemEntityRef item && item.isValid()) {
        items.add(item.item());
      }
    }
    return items;
  }

  @Test
  void theRecipeMakesAPaviseOnlyWithTheAbility() {
    List<ItemRef> grid = new ArrayList<>(List.of(FakeItem.tool("shield", 336), FakeItem.of("oak_planks"), FakeItem.of("oak_planks"),
        FakeItem.of("oak_planks"), FakeItem.of("iron_ingot"), FakeItem.of("iron_ingot")));
    PrepareItemCraftEvent without = shield.bench.adapt.post(new PrepareItemCraftEvent(shield.bench.player, grid, FieldPavise.RECIPE,
        CraftItemEvent.RecipeKind.SHAPELESS, false, FakeItem.tool("shield", 336)));
    assertThat(FieldPavise.is(without.result())).isFalse();

    learn(1);
    PrepareItemCraftEvent with = shield.bench.adapt.post(new PrepareItemCraftEvent(shield.bench.player, grid, FieldPavise.RECIPE,
        CraftItemEvent.RecipeKind.SHAPELESS, false, FakeItem.tool("shield", 336)));
    assertThat(FieldPavise.is(with.result())).isTrue();
  }

  @Test
  void plantingStandsSixRealBlocksAndUsesTheItem() {
    learn(1);
    plant(0, 3);

    assertThat(planks(0, 3)).isEqualTo(6);
    assertThat(FieldPavise.is(shield.bench.player.inventory().mainHand())).isFalse();
  }

  @Test
  void anArrowFliesBackAtHalfItsDamageAtTheFirstLevel() {
    learn(1);
    plant(0, 3);
    step();
    FakeLiving skeleton = shield.zombie(0.5D, 9.5D);

    ProjectileHitEvent hit = shoot(skeleton);
    FakeProjectile back = flyingBack().get(0);
    EntityDamageByEntityEvent struck = shield.bench.adapt.post(new EntityDamageByEntityEvent(skeleton, back, null,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 8D, false, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(back.shooter()).isNull();
    assertThat(struck.damage()).isEqualTo(4D);
  }

  @Test
  void theTopLevelReturnsTheFullDamage() {
    learn(3);
    plant(0, 3);
    step();
    FakeLiving skeleton = shield.zombie(0.5D, 9.5D);

    shoot(skeleton);
    EntityDamageByEntityEvent struck = shield.bench.adapt.post(new EntityDamageByEntityEvent(skeleton, flyingBack().get(0), null,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 8D, false, FinalDamage.IDENTITY));

    assertThat(struck.damage()).isEqualTo(8D);
  }

  @Test
  void anOwnerFarAwayGetsNoReturn() {
    learn(3);
    plant(0, 3);
    step();
    shield.bench.player.moveTo(new Loc(shield.bench.world, 0.5D, Y, 63.5D));

    ProjectileHitEvent hit = shoot(shield.zombie(0.5D, 9.5D));

    assertThat(hit.isCancelled()).isFalse();
    assertThat(flyingBack()).isEmpty();
  }

  @Test
  void anIdleOwnerGetsNoReturn() {
    learn(3);
    plant(0, 3);

    ProjectileHitEvent hit = shoot(shield.zombie(0.5D, 9.5D));

    assertThat(hit.isCancelled()).isFalse();
    assertThat(flyingBack()).isEmpty();
  }

  @Test
  void breakingOneBlockTakesTheWholePaviseDownAndDropsOneItem() {
    learn(1);
    plant(0, 3);
    BlockRef corner = shield.bench.world.blockAt(1, Y + 1, 3);

    BlockBreakEvent broken = shield.bench.breakBlock(corner);

    assertThat(broken.dropItems()).isFalse();
    assertThat(planks(0, 3)).isLessThanOrEqualTo(1);
    List<ItemRef> items = dropped();
    assertThat(items).hasSize(1);
    assertThat(FieldPavise.is(items.get(0))).isTrue();
    assertThat(items.get(0).damage()).isEqualTo(36);
  }

  @Test
  void theOwnerPicksItUpWithARightClick() {
    learn(1);
    plant(0, 3);
    FakePlayer player = shield.bench.player;
    player.inventory().setMainHand(FakeItem.empty());

    shield.bench.adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), shield.bench.world.blockAt(0, Y, 3), BlockFace.NORTH, null,
        UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(planks(0, 3)).isZero();
    assertThat(FieldPavise.is(player.inventory().mainHand()) || shield.bench.count(Id.minecraft("shield")) == 1).isTrue();
  }

  @Test
  void theCapRisesWithLevel() {
    learn(1);
    plant(0, 3);
    plant(6, 3);
    plant(12, 3);
    assertThat(planks(12, 3)).isZero();

    shield.bench.kit.learn("blocking", "crafting", AbilitySlot.THIRD, 2);
    plant(12, 3);
    assertThat(planks(12, 3)).isEqualTo(6);
  }

  @Test
  void aProtectedFootprintIsRefused() {
    learn(1);
    Protector noBuild = new Protector() {
      @Override
      public String name() {
        return "no-build";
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
    AdaptApi.protection().register(noBuild);
    try {
      plant(0, 3);
      assertThat(planks(0, 3)).isZero();
    } finally {
      AdaptApi.protection().unregister(noBuild);
    }
  }
}
