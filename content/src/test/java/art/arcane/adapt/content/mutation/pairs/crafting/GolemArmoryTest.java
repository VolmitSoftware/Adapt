package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemEquipRule;
import art.arcane.adapt.content.golem.GolemEquipmentSlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Crafting leading Golemancy, first ability: Golem Armory arms golems with the owner's crafted gear. */
class GolemArmoryTest {
  @TempDir
  Path data;

  private CraftingBench craft;
  private MockedStatic<GolemancyRuntime> runtime;
  private MockedStatic<GolemState> codec;
  private final Map<String, ItemRef> encoded = new HashMap<>();
  private final List<Armed> golems = new ArrayList<>();

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillGolemancy.class, "golemancy");
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef entity = invocation.getArgument(0);
      return golems.stream().filter((Armed a) -> a.mob() == entity).map(Armed::handle).findFirst();
    });
    codec = mockStatic(GolemState.class, CALLS_REAL_METHODS);
    codec.when(() -> GolemState.encodeItem(any(ItemRef.class))).thenAnswer(invocation -> {
      String key = "item-" + encoded.size();
      encoded.put(key, ((ItemRef) invocation.getArgument(0)).copy());
      return key;
    });
    codec.when(() -> GolemState.decodeItem(anyString())).thenAnswer(invocation -> encoded.get((String) invocation.getArgument(0)).copy());
    craft.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    codec.close();
    runtime.close();
    craft.close();
  }

  @Test
  void aMarkedSwordArmsTheGolemAndItsSharpnessAddsToEveryHit() {
    learn(1);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.IRON);
    ItemRef sword = marked(FakeItem.tool("netherite_sword", 2031).enchant("sharpness", 5));

    PlayerInteractEntityEvent e = give(golem, sword);
    EntityDamageByEntityEvent hit = strike(zombie(), golem.mob(), 15D);

    assertThat(e.isCancelled()).isTrue();
    assertThat(golem.mob().equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("netherite_sword"));
    assertThat(craft.bench.player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(hit.damage()).isCloseTo(18D, within(1.0E-6D));
  }

  @Test
  void hitsWearTheWeaponDown() {
    learn(1);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.IRON);
    give(golem, marked(FakeItem.tool("iron_sword", 250)));

    strike(zombie(), golem.mob(), 15D);
    strike(zombie(), golem.mob(), 15D);

    assertThat(stored(golem, GolemEquipmentSlot.MAIN_HAND).damage()).isEqualTo(2);
  }

  @Test
  void fireAspectSetsTheTargetAlight() {
    learn(1);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.IRON);
    give(golem, marked(FakeItem.tool("iron_sword", 250).enchant("fire_aspect", 2)));
    FakeMob zombie = zombie();

    strike(zombie, golem.mob(), 15D);

    assertThat(zombie.fireTicks()).isEqualTo(160);
  }

  @Test
  void levelOneWearsOneArmorPiece() {
    learn(1);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.IRON);

    give(golem, chestplate());
    give(golem, helmet());

    assertThat(golem.equipment()).containsOnlyKeys(GolemEquipmentSlot.CHESTPLATE);
  }

  @Test
  void levelThreeWearsAFullSetOnACopperBody() {
    learn(3);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.COPPER);

    give(golem, chestplate());
    give(golem, helmet());
    give(golem, armor("iron_leggings", EquipmentSlot.LEGS));
    give(golem, armor("iron_boots", EquipmentSlot.FEET));

    assertThat(golem.equipment()).hasSize(4);
  }

  @Test
  void theWornChestplateGivesTheGolemItsArmor() {
    learn(2);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.IRON);

    give(golem, chestplate());

    assertThat(((FakeItem) golem.mob().equipment(EquipmentSlot.CHEST)).armorStats(EquipmentSlot.CHEST).armor()).isEqualTo(6D);
  }

  @Test
  void unmarkedGearIsRefused() {
    learn(3);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.IRON);

    PlayerInteractEntityEvent e = give(golem, FakeItem.tool("diamond_sword", 1561));

    assertThat(golem.equipment()).isEmpty();
    assertThat(craft.bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("diamond_sword"));
    assertThat(e.isCancelled()).isFalse();
  }

  @Test
  void onlyTheOwnerCanArmAGolem() {
    learn(3);
    Armed theirs = golem(UUID.randomUUID(), GolemBody.IRON);

    give(theirs, marked(FakeItem.tool("iron_sword", 250)));

    assertThat(theirs.equipment()).isEmpty();
  }

  @Test
  void anEmptyHandTakesTheGearBack() {
    learn(3);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.IRON);
    give(golem, marked(FakeItem.tool("iron_sword", 250)));
    give(golem, chestplate());
    craft.bench.advance(10);

    give(golem, FakeItem.empty());

    assertThat(golem.equipment()).isEmpty();
    assertThat(craft.bench.count(Id.minecraft("iron_sword"))).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("iron_chestplate"))).isEqualTo(1);
  }

  @Test
  void hitsTakenWearTheArmor() {
    learn(1);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.IRON);
    give(golem, chestplate());

    craft.bench.adapt.post(new EntityDamageEvent(golem.mob(), DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 8D,
        FinalDamage.IDENTITY));

    assertThat(stored(golem, GolemEquipmentSlot.CHESTPLATE).damage()).isEqualTo(2);
  }

  @Test
  void lootingNeverAppliesToAGolemsKill() {
    learn(1);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.IRON);
    give(golem, marked(FakeItem.tool("iron_sword", 250).enchant("looting", 3)));
    List<Integer> rolledAt = new ArrayList<>();
    EntityDeathEvent death = new EntityDeathEvent(zombie(), null, golem.mob(), golem.mob(), DamageCause.ENTITY_ATTACK,
        List.of(new FakeItem(Id.minecraft("rotten_flesh"), 3)), 5);
    death.setLootRoller((int level) -> {
      rolledAt.add(level);
      return List.of(new FakeItem(Id.minecraft("rotten_flesh"), 1));
    });

    craft.bench.adapt.post(death);

    assertThat(rolledAt).containsExactly(0);
    assertThat(death.drops()).hasSize(1);
  }

  @Test
  void theGearRidesInTheGolemsOwnDataForItsDeathDrops() {
    learn(1);
    Armed golem = golem(craft.bench.player.uuid(), GolemBody.IRON);

    give(golem, marked(FakeItem.tool("iron_sword", 250)));

    assertThat(golem.handle().equipmentItems()).extracting(ItemRef::type).containsExactly(Id.minecraft("iron_sword"));
  }

  @Test
  void boneBodiesKeepTheirOwnEquipmentRow() {
    learn(3);
    Armed bone = golem(craft.bench.player.uuid(), GolemBody.BONE);

    PlayerInteractEntityEvent e = give(bone, marked(FakeItem.tool("iron_sword", 250)));

    assertThat(e.isCancelled()).isFalse();
    assertThat(bone.equipment()).isEmpty();
  }

  private void learn(int level) {
    craft.ability(AbilitySlot.FIRST, level, GolemArmory.class);
  }

  private ItemRef marked(FakeItem item) {
    Forging.stamp(item, craft.bench.player);
    return item;
  }

  private ItemRef chestplate() {
    return armor("iron_chestplate", EquipmentSlot.CHEST);
  }

  private ItemRef helmet() {
    return armor("iron_helmet", EquipmentSlot.HEAD);
  }

  private ItemRef armor(String type, EquipmentSlot slot) {
    return marked(FakeItem.tool(type, 240).wornIn(slot).armor(slot, 6D, 0D));
  }

  private FakeMob zombie() {
    return craft.bench.world.add(new FakeMob(Id.minecraft("zombie"), new Loc(craft.bench.world, 4.5D, SignatureBench.Y, 0.5D)));
  }

  private PlayerInteractEntityEvent give(Armed golem, ItemRef item) {
    craft.bench.player.holding(item);
    craft.bench.advance(10);
    return craft.bench.adapt.post(new PlayerInteractEntityEvent(craft.bench.player, golem.mob(), Hand.MAIN_HAND,
        new Vec3(0D, 1D, 0D)));
  }

  private EntityDamageByEntityEvent strike(FakeMob victim, FakeMob golem, double amount) {
    return craft.bench.adapt.post(new EntityDamageByEntityEvent(victim, golem, golem, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), amount, false, FinalDamage.IDENTITY));
  }

  private static ItemRef stored(Armed golem, GolemEquipmentSlot slot) {
    return GolemState.decodeItem(golem.equipment().get(slot));
  }

  private Armed golem(UUID owner, GolemBody body) {
    FakeMob mob = craft.bench.world.add(new FakeMob(body.entityType(), new Loc(craft.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    mob.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    mob.setHealth(100D);
    Map<GolemEquipmentSlot, String> equipment = new EnumMap<>(GolemEquipmentSlot.class);
    GolemState state = mock(GolemState.class);
    when(state.equipment()).thenReturn(equipment);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.owner()).thenReturn(owner);
    when(handle.entity()).thenReturn(mob);
    when(handle.state()).thenReturn(state);
    when(handle.body()).thenReturn(body);
    when(handle.equip(any(GolemEquipmentSlot.class), any(ItemRef.class))).thenAnswer(invocation -> {
      GolemEquipmentSlot slot = invocation.getArgument(0);
      ItemRef item = invocation.getArgument(1);
      if (equipment.containsKey(slot) || !GolemEquipRule.allows(handle, slot, item)) {
        return false;
      }
      equipment.put(slot, GolemState.encodeItem(item));
      mob.setEquipment(slot.slot(), item.copy());
      return true;
    });
    when(handle.unequip(any(GolemEquipmentSlot.class), anyString())).thenAnswer(invocation -> {
      GolemEquipmentSlot slot = invocation.getArgument(0);
      String expected = invocation.getArgument(1);
      if (!expected.equals(equipment.get(slot))) {
        return Optional.empty();
      }
      equipment.remove(slot);
      mob.setEquipment(slot.slot(), null);
      return Optional.of(GolemState.decodeItem(expected));
    });
    when(handle.equipmentItems()).thenAnswer(invocation -> equipment.values().stream().map(GolemState::decodeItem).toList());
    Armed armed = new Armed(mob, handle, equipment);
    golems.add(armed);
    return armed;
  }

  private record Armed(FakeMob mob, GolemHandle handle, Map<GolemEquipmentSlot, String> equipment) {
  }
}
