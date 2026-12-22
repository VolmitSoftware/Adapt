package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.FireworkPort;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Crafting, third ability: Powder Gallery golems fire starred rockets at the owner's fights. */
class PowderGalleryTest extends GolemAbilityTest {
  private Rockets rockets;
  private GolemRig.Golem last;

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillCrafting.class;
  }

  @Override
  String partner() {
    return "crafting";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @BeforeEach
  void installRockets() {
    rockets = new Rockets();
    AdaptPorts.install(FireworkPort.class, rockets);
  }

  @AfterEach
  void removeRockets() {
    AdaptPorts.uninstall(FireworkPort.class);
  }

  @Test
  void aCopperGolemWithStarredRocketsFiresAtTheOwnersTarget() {
    learn(1);
    assertThat(handler(PowderGallery.class)).isNotNull();
    FakeContainer chest = gunner(GolemBody.COPPER, 3.5D, 0.5D, 4, 2);
    chest.setItem(0, rocket(true, 3));
    FakeLiving zombie = mob("zombie", 13.5D, 0.5D);
    rig.hit(zombie, bench.player, 1D);

    pulse();

    assertThat(rockets.launched).hasSize(1);
    assertThat(((FakeProjectile) rockets.launched.get(0)).shooter()).isNotNull();
    assertThat(chest.item(0).amount()).isEqualTo(2);
  }

  @Test
  void starlessRocketsAreNeverFired() {
    learn(3);
    FakeContainer chest = gunner(GolemBody.COPPER, 3.5D, 0.5D, 4, 2);
    chest.setItem(0, rocket(false, 3));
    FakeLiving zombie = mob("zombie", 13.5D, 0.5D);
    rig.hit(zombie, bench.player, 1D);

    pulse();

    assertThat(rockets.launched).isEmpty();
    assertThat(chest.item(0).amount()).isEqualTo(3);
  }

  @Test
  void noFireAtIdleMobs() {
    learn(3);
    FakeContainer chest = gunner(GolemBody.IRON, 3.5D, 0.5D, 4, 2);
    chest.setItem(0, rocket(true, 3));
    mob("zombie", 13.5D, 0.5D);

    pulse();

    assertThat(rockets.launched).isEmpty();
  }

  @Test
  void aCombatGolemsTargetIsFiredAt() {
    learn(1);
    FakeContainer chest = gunner(GolemBody.COPPER, 3.5D, 0.5D, 4, 2);
    chest.setItem(0, rocket(true, 3));
    FakeLiving zombie = mob("zombie", 13.5D, 0.5D);
    GolemRig.Golem guard = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 12.5D, 0.5D);
    guard.mob().setTarget(zombie);

    pulse();

    assertThat(rockets.launched).hasSize(1);
  }

  @Test
  void aMobTooCloseIsSafe() {
    learn(3);
    FakeContainer chest = gunner(GolemBody.IRON, 3.5D, 0.5D, 4, 2);
    chest.setItem(0, rocket(true, 3));
    FakeLiving near = mob("zombie", 6.5D, 0.5D);
    rig.hit(near, bench.player, 1D);

    pulse();

    assertThat(rockets.launched).isEmpty();
  }

  @Test
  void aMobOutOfSightIsSafe() {
    learn(3);
    FakeContainer chest = gunner(GolemBody.IRON, 3.5D, 0.5D, 4, 2);
    chest.setItem(0, rocket(true, 3));
    last.mob().setLineOfSight(false);
    FakeLiving hidden = mob("zombie", 15.5D, 0.5D);
    rig.hit(hidden, bench.player, 1D);

    pulse();

    assertThat(rockets.launched).isEmpty();
  }

  @Test
  void twoGolemsFireAtOnceOnLevelOne() {
    learn(1);
    assertThat(volley()).isEqualTo(2);
  }

  @Test
  void fourGolemsFireAtOnceOnLevelThree() {
    learn(3);
    assertThat(volley()).isEqualTo(4);
  }

  @Test
  void theBlastHitsHostileMobsHarderByLevel() {
    learn(3);
    FakeLiving zombie = mob("zombie", 13.5D, 0.5D);
    ProjectileRef shot = firedAt(zombie, rocket(true, 1));

    EntityDamageByEntityEvent blast = blast(zombie, shot, 5D);

    assertThat(blast.isCancelled()).isFalse();
    assertThat(blast.damage()).isEqualTo(7.5D);
  }

  @Test
  void theBlastSparesTheOwnerPetsAndGolems() {
    learn(3);
    FakeLiving zombie = mob("zombie", 13.5D, 0.5D);
    ProjectileRef shot = firedAt(zombie, rocket(true, 1));
    FakeLiving wolf = mob("wolf", 12.5D, 1.5D);
    wolf.setTameOwner(bench.player.uuid());

    assertThat(blast(bench.player, shot, 5D).isCancelled()).isTrue();
    assertThat(blast(wolf, shot, 5D).isCancelled()).isTrue();
    assertThat(blast(last.mob(), shot, 5D).isCancelled()).isTrue();
  }

  @Test
  void aCraftedRocketRollsItsMasterworkStarOnceAndFiringDoesNotReroll() {
    learn(1);
    bench.upgrade("crafting", GrandArtisan.class, 1);
    ItemRef landed = null;
    for (int attempt = 0; attempt < 400 && landed == null; attempt++) {
      ItemRef crafted = craft(rocket(true, 1));
      Byte star = crafted.data().get(PowderGallery.STAR);
      assertThat(star).isNotNull();
      if (star == 1) {
        landed = crafted;
      }
    }
    assertThat(landed).isNotNull();
    ItemRef again = craft(landed);
    assertThat(again.data().get(PowderGallery.STAR)).isEqualTo((byte) 1);
    assertThat(again.lore()).hasSize(landed.lore().size());

    FakeLiving zombie = mob("zombie", 13.5D, 0.5D);
    ProjectileRef shot = firedAt(zombie, landed);
    assertThat(blast(zombie, shot, 5D).damage()).isEqualTo(7D);
  }

  @Test
  void aStarlessCraftIsNeverStamped() {
    learn(1);
    bench.upgrade("crafting", GrandArtisan.class, 1);
    CraftItemEvent e = bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, rocket(false, 3), FakeItem.empty(), Id.minecraft("firework_rocket"), CraftItemEvent.RecipeKind.SHAPELESS,
        List.of(FakeItem.of("paper"), FakeItem.of("gunpowder"))));

    assertThat(e.currentItem().data().get(PowderGallery.STAR)).isNull();
  }

  private int volley() {
    for (int index = 0; index < 5; index++) {
      FakeContainer chest = gunner(GolemBody.COPPER, 3.5D + index, 0.5D, 4 + index, 2);
      chest.setItem(0, rocket(true, 3));
    }
    FakeLiving zombie = mob("zombie", 16.5D, 0.5D);
    rig.hit(zombie, bench.player, 1D);
    pulse();
    return rockets.launched.size();
  }

  private ProjectileRef firedAt(FakeLiving target, ItemRef ammo) {
    FakeContainer chest = gunner(GolemBody.IRON, 3.5D, 0.5D, 4, 2);
    chest.setItem(0, ammo);
    rig.hit(target, bench.player, 1D);
    pulse();
    assertThat(rockets.launched).hasSize(1);
    return rockets.launched.get(0);
  }

  private EntityDamageByEntityEvent blast(EntityRef victim, ProjectileRef shot, double amount) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, shot, shot.shooter(), DamageCause.ENTITY_EXPLOSION,
        Id.minecraft("fireworks"), amount, false, FinalDamage.IDENTITY));
  }

  private ItemRef craft(ItemRef result) {
    CraftItemEvent e = bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty(), Id.minecraft("firework_rocket"), CraftItemEvent.RecipeKind.SHAPELESS,
        List.of(FakeItem.of("paper"), FakeItem.of("gunpowder"), FakeItem.of("firework_star"))));
    return e.currentItem();
  }

  private FakeContainer gunner(GolemBody body, double x, double z, int chestX, int chestZ) {
    last = rig.golem(body, GolemCoreType.GATHERER, x, z);
    return rig.homeChest(last, chestX, chestZ);
  }

  private void pulse() {
    handler(PowderGallery.class).pulse(bench.player);
    bench.advance(2);
  }

  /** A rocket of flight 1; the fake port tells starred ones apart by a lore line, as the real one does by its bursts. */
  private static FakeItem rocket(boolean starred, int amount) {
    FakeItem rocket = FakeItem.of("firework_rocket");
    rocket.setLore(starred ? List.of("flight 1", "star") : List.of("flight 1"));
    rocket.setAmount(amount);
    return rocket;
  }

  private final class Rockets implements FireworkPort {
    final List<ProjectileRef> launched = new ArrayList<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public ItemRef rocket(int flight, List<Burst> bursts) {
      FakeItem rocket = FakeItem.of("firework_rocket");
      rocket.setLore(bursts.isEmpty() ? List.of("flight " + flight) : List.of("flight " + flight, "star"));
      return rocket;
    }

    @Override
    public ProjectileRef launch(Loc at, Vec3 velocity, ItemRef rocket, EntityRef shooter) {
      FakeProjectile shot = bench.world.add(new FakeProjectile(Id.minecraft("firework_rocket"), at));
      shot.setShooter(shooter);
      shot.setVelocity(velocity);
      launched.add(shot);
      return shot;
    }
  }
}
