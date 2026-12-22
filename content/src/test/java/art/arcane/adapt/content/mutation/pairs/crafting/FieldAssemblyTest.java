package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.TemporaryGolem;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Golemancy, second ability: Field Assembly builds a temporary iron sentinel from carried ingots where the crook clicks the ground. */
class FieldAssemblyTest {
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final Id INGOT = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private CraftingBench craft;
  private final List<FakeMob> raised = new ArrayList<>();

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillGolemancy.class, "golemancy");
    craft.bench.world.spawns(IRON_GOLEM, (Loc at) -> {
      FakeMob body = new FakeMob(IRON_GOLEM, at);
      raised.add(body);
      return body;
    });
    craft.bench.player.holding(GolemItems.crook());
    craft.bench.player.setSneaking(true);
    craft.bench.world.set(2, SignatureBench.Y - 1, 0, "stone");
  }

  @AfterEach
  void stop() {
    TemporaryGolem.clear();
    craft.close();
  }

  @Test
  void levelOneSpendsNineIngotsOnASentinelThatIsNoBoundGolem() {
    learn(1);
    ingots(12);

    PlayerInteractEvent e = press();

    assertThat(e.isCancelled()).isTrue();
    assertThat(raised).hasSize(1);
    assertThat(craft.bench.count(INGOT)).isEqualTo(3);
    assertThat(TemporaryGolem.is(raised.get(0))).isTrue();
    assertThat(GolemancyRuntime.excluded(raised.get(0))).as("binding, mending and stasis skip it").isTrue();
    assertThat(raised.get(0).attributeBase(Attributes.MAX_HEALTH)).isEqualTo(100D);
    assertThat(raised.get(0).location().blockY()).isEqualTo(SignatureBench.Y);
  }

  @Test
  void levelThreeCostsFiveIngots() {
    learn(3);
    ingots(5);

    press();

    assertThat(raised).hasSize(1);
    assertThat(craft.bench.count(INGOT)).isZero();
  }

  @Test
  void tooFewIngotsBuildNothingAndKeepTheIngots() {
    learn(1);
    ingots(8);

    press();

    assertThat(raised).isEmpty();
    assertThat(craft.bench.count(INGOT)).isEqualTo(8);
  }

  @Test
  void itFallsApartWhenItsLifetimeRunsOut() {
    learn(1);
    ingots(9);
    press();

    craft.bench.advance(390);
    assertThat(raised.get(0).isValid()).isTrue();
    craft.bench.advance(20);

    assertThat(raised.get(0).isValid()).isFalse();
  }

  @Test
  void levelThreeStandsLongerThanLevelOne() {
    learn(3);
    ingots(5);
    press();

    craft.bench.advance(600);

    assertThat(raised.get(0).isValid()).isTrue();
  }

  @Test
  void levelOneAllowsOneSentinelAtATime() {
    configure(learn(1), "cooldownMillisByLevel", new long[] {0L, 0L, 0L});
    ingots(64);

    press();
    pressAgain();

    assertThat(raised).hasSize(1);
  }

  @Test
  void levelThreeAllowsTwoSentinelsAtATime() {
    configure(learn(3), "cooldownMillisByLevel", new long[] {0L, 0L, 0L});
    ingots(64);

    press();
    pressAgain();
    pressAgain();

    assertThat(raised).hasSize(2);
    assertThat(craft.bench.count(INGOT)).isEqualTo(54);
  }

  @Test
  void theCooldownHoldsTheSecondBuild() {
    learn(3);
    ingots(64);

    press();
    pressAgain();

    assertThat(raised).hasSize(1);
    assertThat(craft.bench.count(INGOT)).isEqualTo(59);
  }

  @Test
  void itNeverTargetsOrHurtsPlayers() {
    learn(1);
    ingots(9);
    press();
    FakeMob sentinel = raised.get(0);

    EntityTargetEvent target = craft.bench.adapt.post(new EntityTargetEvent(sentinel, craft.bench.player,
        EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY));
    EntityDamageByEntityEvent hit = craft.bench.adapt.post(new EntityDamageByEntityEvent(craft.bench.player, sentinel,
        sentinel, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 15D, false, FinalDamage.IDENTITY));

    assertThat(target.isCancelled()).isTrue();
    assertThat(hit.isCancelled()).isTrue();
  }

  @Test
  void itFightsHostileMobs() {
    learn(1);
    ingots(9);
    press();
    FakeMob zombie = craft.bench.world.add(new FakeMob(Id.minecraft("zombie"), craft.bench.player.location().add(2D, 0D, 0D)));

    EntityDamageByEntityEvent hit = craft.bench.adapt.post(new EntityDamageByEntityEvent(zombie, raised.get(0),
        raised.get(0), DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 15D, false, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isFalse();
  }

  @Test
  void itDropsNothingWhenKilled() {
    learn(1);
    ingots(9);
    press();
    List<ItemRef> drops = new ArrayList<>(List.of(new FakeItem(INGOT, 4)));

    EntityDeathEvent death = craft.bench.adapt.post(new EntityDeathEvent(raised.get(0), null, null, null,
        DamageCause.ENTITY_ATTACK, drops, 5));

    assertThat(death.drops()).isEmpty();
    assertThat(death.droppedExp()).isZero();
  }

  @Test
  void itGoesWhenTheOwnerLogsOut() {
    learn(1);
    ingots(9);
    press();

    craft.bench.adapt.post(new PlayerQuitEvent(craft.bench.player));

    assertThat(raised.get(0).isValid()).isFalse();
  }

  @Test
  void withoutSneakingOrTheCrookNothingIsBuilt() {
    learn(3);
    ingots(64);
    craft.bench.player.setSneaking(false);
    press();
    craft.bench.player.setSneaking(true);
    craft.bench.player.holding(FakeItem.of("stick"));
    press();

    assertThat(raised).isEmpty();
    assertThat(craft.bench.count(INGOT)).isEqualTo(64);
  }

  private FieldAssembly learn(int level) {
    return craft.ability(AbilitySlot.SECOND, level, FieldAssembly.class);
  }

  private void ingots(int amount) {
    craft.bench.player.inventory().addItem(new FakeItem(INGOT, amount));
  }

  private PlayerInteractEvent press() {
    return craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        craft.bench.player.inventory().mainHand(), craft.bench.world.blockAt(2, SignatureBench.Y - 1, 0), BlockFace.UP, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private void pressAgain() {
    craft.bench.advance(10);
    press();
  }

  private static void configure(Object adaptation, String field, Object value) {
    try {
      Object config = ((art.arcane.adapt.api.content.Adaptation<?>) adaptation).getConfig();
      Class<?> type = config.getClass();
      while (type != null) {
        try {
          Field found = type.getDeclaredField(field);
          found.setAccessible(true);
          found.set(config, value);
          return;
        } catch (NoSuchFieldException missing) {
          type = type.getSuperclass();
        }
      }
      throw new AssertionError("No config field " + field);
    } catch (IllegalAccessException error) {
      throw new AssertionError(error);
    }
  }
}
