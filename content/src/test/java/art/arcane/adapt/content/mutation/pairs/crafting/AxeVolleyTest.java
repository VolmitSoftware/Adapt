package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Axes, first ability: Axe Volley throws the crafter's marked hotbar axes with a Worldsplitter throw. */
class AxeVolleyTest {
  private static final Id IRON_AXE = Id.minecraft("iron_axe");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAxes.class, "axes");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aThrowTakesOneMarkedHotbarAxeAtTheFirstLevel() {
    learn(1);
    holdMarked();
    marked(2);
    marked(3);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.AXE_VOLLEY);

    throwAxe();

    assertThat(flying()).hasSize(2);
    assertThat(craft.bench.player.inventory().item(2).isEmpty()).isTrue();
    assertThat(craft.bench.player.inventory().item(3).type()).isEqualTo(IRON_AXE);
    assertThat(cues).hasSize(1);
  }

  @Test
  void theTopLevelTakesThreeAxes() {
    learn(3);
    holdMarked();
    for (int slot = 2; slot <= 5; slot++) {
      marked(slot);
    }

    throwAxe();

    assertThat(flying()).hasSize(4);
    assertThat(craft.bench.player.inventory().item(5).type()).isEqualTo(IRON_AXE);
  }

  @Test
  void theExtraAxesFanAroundTheAim() {
    Vec3 aim = new Vec3(0D, 0D, 1D);

    assertThat(AxeVolley.fan(aim, 0, 10D).x()).isCloseTo(-Math.sin(Math.toRadians(10D)), within(1.0E-9D));
    assertThat(AxeVolley.fan(aim, 1, 10D).x()).isCloseTo(Math.sin(Math.toRadians(10D)), within(1.0E-9D));
    assertThat(AxeVolley.fan(aim, 2, 10D).x()).isCloseTo(-Math.sin(Math.toRadians(20D)), within(1.0E-9D));
  }

  @Test
  void unmarkedHotbarAxesNeverFly() {
    learn(3);
    holdMarked();
    craft.bench.player.inventory().setItem(2, FakeItem.tool("iron_axe", 250));
    ItemRef someoneElses = FakeItem.tool("iron_axe", 250);
    Forging.stamp(someoneElses, craft.bench.platform.player("Smith", 5D, 61D, 5D));
    craft.bench.player.inventory().setItem(3, someoneElses);

    throwAxe();

    assertThat(flying()).hasSize(1);
    assertThat(craft.bench.player.inventory().item(2).type()).isEqualTo(IRON_AXE);
    assertThat(craft.bench.player.inventory().item(3).type()).isEqualTo(IRON_AXE);
  }

  @Test
  void eachExtraPaysThreeDurabilityAndComesBackToItsSlot() {
    learn(1);
    holdMarked();
    marked(4);

    throwAxe();
    List<ProjectileRef> axes = flying();
    assertThat(axes).hasSize(2).allSatisfy((ProjectileRef axe) -> assertThat(axe.item().damage()).isEqualTo(3));
    landAll(new Loc(craft.bench.world, 0.5D, 61D, 4.5D));

    assertThat(craft.bench.player.inventory().item(4).type()).isEqualTo(IRON_AXE);
    assertThat(craft.bench.player.inventory().mainHand().type()).isEqualTo(IRON_AXE);
  }

  @Test
  void aFilledSourceSlotSendsTheAxeToTheInventory() {
    learn(1);
    holdMarked();
    marked(4);

    throwAxe();
    craft.bench.player.inventory().setItem(4, FakeItem.of("stick"));
    landAll(new Loc(craft.bench.world, 0.5D, 61D, 4.5D));

    assertThat(craft.bench.player.inventory().item(4).type()).isEqualTo(Id.minecraft("stick"));
    assertThat(axesCarried()).isEqualTo(2);
  }

  @Test
  void theVolleyWaitsItsSpacingWhileTheMainThrowKeepsItsOwnCooldown() {
    AxeVolley volley = learn(1);
    Worldsplitter splitter = craft.bench.upgrade("axes", Worldsplitter.class, 1);
    holdMarked();
    marked(4);
    marked(5);

    throwAxe();
    assertThat(flying()).hasSize(2);
    assertThat(craft.bench.ready(volley)).isFalse();

    splitter.clearCooldown(craft.bench.player);
    holdMarked();
    throwAxe();

    assertThat(flying()).hasSize(3);
    assertThat(craft.bench.player.inventory().item(5).type()).isEqualTo(IRON_AXE);
  }

  @Test
  void aPlayerTakesAtMostOneSmashFromAVolley() {
    learn(3);
    holdMarked();
    marked(2);
    FakePlayer victim = craft.bench.platform.player("Victim", 0.5D, 61D, 8.5D);

    throwAxe();

    assertThat(abilityHit(victim).isCancelled()).isFalse();
    assertThat(abilityHit(victim).isCancelled()).isTrue();
  }

  @Test
  void aPlayerHitOutsideAVolleyIsNotCapped() {
    learn(3);
    FakePlayer victim = craft.bench.platform.player("Victim", 0.5D, 61D, 8.5D);

    assertThat(abilityHit(victim).isCancelled()).isFalse();
    assertThat(abilityHit(victim).isCancelled()).isFalse();
  }

  @Test
  void creaturesTakeEverySmashOfAVolley() {
    learn(1);
    holdMarked();
    marked(2);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 1.5D, 61D, 8.5D);
    Loc impact = new Loc(craft.bench.world, 1.0D, 61D, 8.5D);

    throwAxe();
    List<ProjectileRef> axes = flying();
    land(axes.get(0), impact);
    double first = zombie.damageTaken();
    land(axes.get(1), impact);

    assertThat(first).isPositive();
    assertThat(zombie.damageTaken()).isGreaterThan(first);
  }

  @Test
  void anOwnPetIsSkippedByTheVolley() {
    learn(1);
    holdMarked();
    marked(2);
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(craft.bench.world, 0.5D, 61D, 8.5D));
    wolf.trait(EntityTrait.ANIMAL);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(craft.bench.player.uuid());
    craft.bench.world.add(wolf);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 1.5D, 61D, 8.5D);

    throwAxe();
    landAll(new Loc(craft.bench.world, 1.0D, 61D, 8.5D));

    assertThat(wolf.damageTaken()).isZero();
    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void noVolleyWithoutTheAbility() {
    craft.mutateOnly();
    craft.bench.upgrade("axes", Worldsplitter.class, 1);
    holdMarked();
    marked(2);

    throwAxe();

    assertThat(flying()).hasSize(1);
  }

  private AxeVolley learn(int level) {
    AxeVolley volley = craft.ability(AbilitySlot.FIRST, level, AxeVolley.class);
    craft.bench.upgrade("axes", Worldsplitter.class, 1);
    return volley;
  }

  private void holdMarked() {
    ItemRef axe = FakeItem.tool("iron_axe", 250);
    Forging.stamp(axe, craft.bench.player);
    craft.bench.player.holding(axe);
  }

  private void marked(int slot) {
    ItemRef axe = FakeItem.tool("iron_axe", 250);
    Forging.stamp(axe, craft.bench.player);
    craft.bench.player.inventory().setItem(slot, axe);
  }

  private void throwAxe() {
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        craft.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    craft.bench.advance(1);
  }

  private List<ProjectileRef> flying() {
    List<ProjectileRef> axes = new ArrayList<>();
    for (EntityRef entity : craft.bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && ball.isValid() && craft.bench.player.uuid().equals(ball.shooterId())) {
        axes.add(ball);
      }
    }
    return axes;
  }

  private void landAll(Loc at) {
    for (ProjectileRef axe : flying()) {
      land(axe, at);
    }
  }

  private void land(ProjectileRef axe, Loc at) {
    axe.teleport(at, TeleportCause.PLUGIN);
    craft.bench.adapt.post(new ProjectileHitEvent(axe, null, craft.bench.world.blockAt(at.blockX(), 60, at.blockZ()),
        BlockFace.UP));
    craft.bench.advance(6);
  }

  private int axesCarried() {
    int count = 0;
    for (int slot = 0; slot < craft.bench.player.inventory().size(); slot++) {
      ItemRef item = craft.bench.player.inventory().item(slot);
      if (item != null && IRON_AXE.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  /** Ability damage from the bench player landing on {@code victim} through the damage event, as a platform posts it. */
  private EntityDamageByEntityEvent abilityHit(LivingRef victim) {
    List<EntityDamageByEntityEvent> posted = new ArrayList<>();
    FakeLiving relay = new FakeLiving(Id.minecraft("marker"), victim.location()) {
      @Override
      public void damage(double amount, EntityRef source) {
        posted.add(craft.bench.adapt.post(new EntityDamageByEntityEvent(victim, source, source, DamageCause.ENTITY_ATTACK,
            Id.minecraft("player_attack"), amount, false, FinalDamage.IDENTITY)));
      }
    };
    AbilityDamage.deal(relay, 4D, craft.bench.player);
    return posted.getFirst();
  }

}
