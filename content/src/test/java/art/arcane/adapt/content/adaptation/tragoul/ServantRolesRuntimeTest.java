package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.EngineTestBase;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.content.minion.ServantPack;
import art.arcane.adapt.engine.attribute.AdaptAttributeService;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.minion.MinionBurdens;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.MemoryData;
import art.arcane.adapt.testkit.TestContent;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ServantRolesRuntimeTest extends EngineTestBase {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000005b2");
  private static final DataKey<String> SERVANT_KEY = DataKey.adapt("tragoul_servant_owner", DataCodecs.STRING);
  private static final Id SKELETON = Id.minecraft("skeleton");

  private final List<Runnable> timers = new ArrayList<>();
  private final List<Runnable> immediate = new ArrayList<>();
  private final WorldRef world = mock(WorldRef.class);
  private final PlayerRef owner = mock(PlayerRef.class);
  private final Map<PlayerPreference<ServantRole>, ServantRole> loadout = new HashMap<>();
  private final Map<EquipmentSlot, Id> worn = new EnumMap<>(EquipmentSlot.class);
  private MockedStatic<Tasks> scheduling;
  private MockedStatic<AdaptAttributeService> attributeStatics;
  private AdaptAttributeService attributes;
  private TragoulSkeletalServant original;
  private TragoulSkeletalServant adaptation;
  private MobRef lastSpawned;

  @BeforeEach
  void construct() throws ReflectiveOperationException {
    lenient().when(core.getPlatform().host().registries()).thenReturn(mock(RegistryLookup.class));
    ItemOps items = mock(ItemOps.class);
    lenient().when(items.create(any(Id.class), anyInt())).thenAnswer(invocation -> item(invocation.getArgument(0)));
    lenient().when(items.create(any(Id.class))).thenAnswer(invocation -> item(invocation.getArgument(0)));
    lenient().when(core.getPlatform().host().items()).thenReturn(items);
    MinionBurdens.install();
    scheduling = SchedulerForwarding.mockTasks();
    scheduling.when(() -> Tasks.runEntity(any(EntityRef.class), any(Runnable.class), anyInt())).thenAnswer(invocation -> timers.add(invocation.getArgument(1)));
    scheduling.when(() -> Tasks.runEntity(any(EntityRef.class), any(Runnable.class))).thenAnswer(invocation -> immediate.add(invocation.getArgument(1)));
    attributes = mock(AdaptAttributeService.class);
    attributeStatics = mockStatic(AdaptAttributeService.class);
    attributeStatics.when(AdaptAttributeService::get).thenReturn(attributes);
    lenient().when(owner.uuid()).thenReturn(OWNER);
    lenient().when(owner.world()).thenReturn(world);
    lenient().when(owner.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    lenient().when(world.spawn(eq(SKELETON), any(Loc.class), any())).thenAnswer(invocation -> {
      MobRef spawned = skeleton();
      Consumer<EntityRef> prepare = invocation.getArgument(2);
      prepare.accept(spawned);
      lastSpawned = spawned;
      return spawned;
    });
    original = TestContent.adaptation(Id.adapt("tragoul"), TragoulSkeletalServant::new);
    adaptation = spy(original);
    lenient().doNothing().when(adaptation).crumbleFx(any(MobRef.class));
    lenient().doNothing().when(adaptation).playSummonRitual(any(Loc.class), any());
    lenient().doNothing().when(adaptation).shieldBlockFx(any(Loc.class));
    lenient().doAnswer(invocation -> {
      PlayerPreference<?> preference = invocation.getArgument(1);
      ServantRole role = loadout.get(preference);
      return role != null ? role : preference.defaultValue();
    }).when(adaptation).preference(any(PlayerRef.class), any(PlayerPreference.class));
  }

  @AfterEach
  void close() throws ReflectiveOperationException {
    attributeStatics.close();
    scheduling.close();
    MinionBurdens.uninstall();
  }

  @Test
  void eachOfTheFiveSlotsSetsItsOwnServantsRoleWhateverTheOthersHold() {
    for (int slot = 0; slot < TragoulPreferences.SLOTS.size(); slot++) {
      for (ServantRole role : ServantRole.values()) {
        loadout.clear();
        loadout.put(TragoulPreferences.SLOTS.get(slot), role);
        List<ServantRole> raised = raise(slot + 1);
        assertThat(raised.get(slot)).as("slot %d", slot + 1).isEqualTo(role);
        for (int other = 0; other < slot; other++) {
          assertThat(raised.get(other)).isEqualTo(TragoulPreferences.SLOTS.get(other).defaultValue());
        }
      }
    }
  }

  @Test
  void representativeLoadoutsRaiseExactlyTheirRolesAndFewerServantsUseTheFirstSlots() {
    List<List<ServantRole>> loadouts = List.of(
        List.of(ServantRole.GUARD, ServantRole.GUARD, ServantRole.GUARD, ServantRole.GUARD, ServantRole.GUARD),
        List.of(ServantRole.BOWMAN, ServantRole.BOWMAN, ServantRole.BOWMAN, ServantRole.BOWMAN, ServantRole.BOWMAN),
        List.of(ServantRole.BERSERKER, ServantRole.BERSERKER, ServantRole.BERSERKER, ServantRole.BERSERKER, ServantRole.BERSERKER),
        List.of(ServantRole.BERSERKER, ServantRole.GUARD, ServantRole.BOWMAN, ServantRole.BOWMAN, ServantRole.GUARD),
        List.of(ServantRole.BOWMAN, ServantRole.BERSERKER, ServantRole.BERSERKER, ServantRole.GUARD, ServantRole.BERSERKER));
    for (List<ServantRole> roles : loadouts) {
      for (int slot = 0; slot < roles.size(); slot++) {
        loadout.put(TragoulPreferences.SLOTS.get(slot), roles.get(slot));
      }
      for (int count = 1; count <= roles.size(); count++) {
        assertThat(raise(count)).containsExactlyElementsOf(roles.subList(0, count));
      }
    }
  }

  @Test
  void servantsPastTheFifthTakeTheRolesOfSlotsOneAndTwo() {
    List<ServantRole> roles = List.of(ServantRole.BERSERKER, ServantRole.BOWMAN, ServantRole.GUARD, ServantRole.GUARD, ServantRole.GUARD);
    for (int slot = 0; slot < roles.size(); slot++) {
      loadout.put(TragoulPreferences.SLOTS.get(slot), roles.get(slot));
    }
    adaptation.getConfig().servantCapPerLevel = 2D;
    assertThat(raise(7).subList(5, 7)).containsExactly(ServantRole.BERSERKER, ServantRole.BOWMAN);
  }

  private List<ServantRole> raise(int count) {
    List<ServantRole> raised = new ArrayList<>();
    for (int index = 0; index < count; index++) {
      raised.add(adaptation.role(adaptation.raise(owner, owner.location(), 5, 600)));
    }
    adaptation.on(new PlayerQuitEvent(owner));
    runImmediate();
    assertThat(adaptation.servants(OWNER)).isEmpty();
    return raised;
  }

  @Test
  void aServantRaisedIntoAFreedSlotTakesThatSlotsRole() {
    loadout.put(TragoulPreferences.SLOT_ONE, ServantRole.BOWMAN);
    loadout.put(TragoulPreferences.SLOT_TWO, ServantRole.BERSERKER);
    MobRef first = adaptation.raise(owner, owner.location(), 2, 600);
    adaptation.raise(owner, owner.location(), 2, 600);
    adaptation.surrender(first);

    assertThat(adaptation.role(adaptation.raise(owner, owner.location(), 2, 600))).isEqualTo(ServantRole.BOWMAN);
  }

  @Test
  void eachRoleCarriesItsOwnWeaponsAndAttributeShift() {
    loadout.put(TragoulPreferences.SLOT_ONE, ServantRole.GUARD);
    adaptation.raise(owner, owner.location(), 3, 600);
    assertThat(worn.get(EquipmentSlot.MAIN_HAND).path()).endsWith("_sword");
    assertThat(worn.get(EquipmentSlot.OFF_HAND)).isEqualTo(Id.minecraft("shield"));
    verifyShift(lastSpawned, Attributes.MAX_HEALTH, "role-health", 0.2D);
    verifyShift(lastSpawned, Attributes.ATTACK_DAMAGE, "role-attack", -0.25D);
    adaptation.on(new PlayerQuitEvent(owner));
    runImmediate();

    loadout.put(TragoulPreferences.SLOT_ONE, ServantRole.BOWMAN);
    adaptation.raise(owner, owner.location(), 3, 600);
    assertThat(worn.get(EquipmentSlot.MAIN_HAND)).isEqualTo(Id.minecraft("bow"));
    assertThat(worn).doesNotContainKey(EquipmentSlot.OFF_HAND);
    verifyShift(lastSpawned, Attributes.MAX_HEALTH, "role-health", -0.25D);
    adaptation.on(new PlayerQuitEvent(owner));
    runImmediate();

    loadout.put(TragoulPreferences.SLOT_ONE, ServantRole.BERSERKER);
    adaptation.raise(owner, owner.location(), 3, 600);
    assertThat(worn.get(EquipmentSlot.MAIN_HAND).path()).endsWith("_axe");
    assertThat(worn).doesNotContainKey(EquipmentSlot.OFF_HAND);
    verifyShift(lastSpawned, Attributes.MAX_HEALTH, "role-health", -0.2D);
    verifyShift(lastSpawned, Attributes.MOVEMENT_SPEED, "role-speed", 0.15D);
    verifyShift(lastSpawned, Attributes.FOLLOW_RANGE, "role-reach", 0.5D);
  }

  @Test
  void rearmingSwapsTheHandsAndShiftAndKeepsTheHealthShare() {
    loadout.put(TragoulPreferences.SLOT_ONE, ServantRole.GUARD);
    MobRef servant = adaptation.raise(owner, owner.location(), 3, 600);
    when(servant.attributeValue(Attributes.MAX_HEALTH)).thenReturn(40D, 30D);
    when(servant.health()).thenReturn(20D);
    loadout.put(TragoulPreferences.SLOT_ONE, ServantRole.BOWMAN);

    adaptation.onPlayerPreferencesChanged(profile());
    runImmediate();

    assertThat(adaptation.role(servant)).isEqualTo(ServantRole.BOWMAN);
    assertThat(worn.get(EquipmentSlot.MAIN_HAND)).isEqualTo(Id.minecraft("bow"));
    assertThat(worn).doesNotContainKey(EquipmentSlot.OFF_HAND);
    verify(servant).setHealth(15D);
  }

  @Test
  void aGuardsShieldTakesPartOfHitsFromTheFrontOnly() {
    loadout.put(TragoulPreferences.SLOT_ONE, ServantRole.GUARD);
    MobRef guard = adaptation.raise(owner, owner.location(), 3, 600);
    lenient().when(guard.location()).thenReturn(new Loc(world, 0D, 64D, 0D, 0F, 0F));

    EntityDamageByEntityEvent front = hit(guard, attackerAt(0D, 3D), 10D);
    adaptation.onRoleDamage(front);
    EntityDamageByEntityEvent behind = hit(guard, attackerAt(0D, -3D), 10D);
    adaptation.onRoleDamage(behind);

    assertThat(front.damage()).isCloseTo(6D, within(1.0e-9D));
    assertThat(behind.damage()).isCloseTo(10D, within(1.0e-9D));
  }

  @Test
  void bowmenShootHarderAndLifetimeBonusAddsToEveryRolesDamage() throws ReflectiveOperationException {
    TragoulSkeletalServant.Config config = new TragoulSkeletalServant.Config();
    assertThat(TragoulSkeletalServant.outgoingMultiplier(ServantRole.BOWMAN, 0D, true, config)).isCloseTo(1.25D, within(1.0e-9D));
    assertThat(TragoulSkeletalServant.outgoingMultiplier(ServantRole.BOWMAN, 0.1D, true, config)).isCloseTo(1.375D, within(1.0e-9D));
    assertThat(TragoulSkeletalServant.outgoingMultiplier(ServantRole.GUARD, 0.1D, false, config)).isCloseTo(1.1D, within(1.0e-9D));
    assertThat(TragoulSkeletalServant.outgoingMultiplier(ServantRole.BERSERKER, 0D, true, config)).isEqualTo(1D);

    loadout.put(TragoulPreferences.SLOT_ONE, ServantRole.BOWMAN);
    MobRef bowman = adaptation.raise(owner, owner.location(), 3, 600);
    ProjectileRef arrow = mock(ProjectileRef.class);
    lenient().when(arrow.shooter()).thenReturn(bowman);
    lenient().when(arrow.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    EntityDamageByEntityEvent shot = hit(mock(LivingRef.class), arrow, 4D);
    adaptation.onRoleDamage(shot);
    assertThat(shot.damage()).isCloseTo(5D, within(1.0e-9D));
  }

  @Test
  void onlyABerserkersLandedMeleeHitQueuesASecondBlow() {
    loadout.put(TragoulPreferences.SLOT_ONE, ServantRole.BERSERKER);
    loadout.put(TragoulPreferences.SLOT_TWO, ServantRole.GUARD);
    MobRef berserker = adaptation.raise(owner, owner.location(), 3, 600);
    MobRef guard = adaptation.raise(owner, owner.location(), 3, 600);
    LivingRef victim = mock(LivingRef.class);
    lenient().when(victim.isValid()).thenReturn(true);
    lenient().when(berserker.target()).thenReturn(victim);
    lenient().when(guard.target()).thenReturn(victim);
    timers.clear();

    adaptation.onCombatPerks(hit(victim, guard, 8D));
    assertThat(timers).isEmpty();
    adaptation.onCombatPerks(hit(victim, berserker, 8D));
    assertThat(timers).hasSize(1);

    timers.get(0).run();
    runImmediate();
    verify(berserker).swingHand(Hand.MAIN_HAND);
    verify(victim).damage(eq(8D * 0.35D), eq((EntityRef) berserker));
  }

  @Test
  void permanentServantsHaveNoExpiryTimerAndStillLeaveOnLogoutAndWorldChange() {
    MobRef timed = skeleton();
    timed.data().set(SERVANT_KEY, OWNER.toString());
    adaptation.track(owner, timed, 0, ServantRole.GUARD, new ServantLifetime(600, false, 0D), System.currentTimeMillis());
    int timedTimers = timers.size();
    timers.clear();
    MobRef permanent = skeleton();
    permanent.data().set(SERVANT_KEY, OWNER.toString());
    adaptation.track(owner, permanent, 1, ServantRole.GUARD, new ServantLifetime(0, true, 0D), System.currentTimeMillis());

    assertThat(adaptation.expiresAt(permanent)).isEqualTo(ServantPack.NEVER_EXPIRES);
    assertThat(timers).hasSize(timedTimers - 1);
    verify(permanent, never()).remove();

    adaptation.on(new PlayerChangedWorldEvent(owner, world));
    runImmediate();
    verify(permanent).remove();
    assertThat(adaptation.servants(OWNER)).isEmpty();

    MobRef again = adaptation.raise(owner, owner.location(), 3, 600);
    adaptation.on(new PlayerQuitEvent(owner));
    runImmediate();
    verify(again).remove();
  }

  @Test
  void lockedOrLevelGatedSlotsFallBackToTheServerDefault() throws ReflectiveOperationException {
    assertThat(original.preferenceFor(3, "BERSERKER", TragoulPreferences.SLOT_TWO)).isEqualTo(ServantRole.BERSERKER);
    assertThat(original.preferenceFor(1, "BERSERKER", TragoulPreferences.SLOT_TWO)).isEqualTo(ServantRole.BOWMAN);
    String locked = "[playerPreferences.servant-slot-1]\nplayerEditable = false\ndefaultValue = \"BOWMAN\"\n"
        + "allowedValues = [\"GUARD\", \"BOWMAN\", \"BERSERKER\"]\n";
    assertThat(ComponentHost.of(original).reloadConfigSnapshot(locked, dataFolder.toPath().resolve("locked.toml").toFile(), false)).isTrue();
    assertThat(original.preferenceFor(3, "BERSERKER", TragoulPreferences.SLOT_ONE)).isEqualTo(ServantRole.BOWMAN);
  }

  private void verifyShift(MobRef servant, Id attribute, String slot, double amount) {
    ArgumentCaptor<Double> captured = ArgumentCaptor.forClass(Double.class);
    verify(attributes, atLeastOnce()).apply(eq(servant), eq(original.getId().toString()), eq(slot), eq(attribute),
        captured.capture(), eq(AttributeOperation.ADD_MULTIPLIED_TOTAL));
    assertThat(captured.getValue()).isCloseTo(amount, within(1.0e-9D));
  }

  private PlayerProfile profile() {
    PlayerProfile profile = mock(PlayerProfile.class);
    when(profile.player()).thenReturn(owner);
    lenient().doReturn(3).when(adaptation).getActiveLevel(owner);
    return profile;
  }

  private EntityDamageByEntityEvent hit(EntityRef victim, EntityRef damager, double damage) {
    return new EntityDamageByEntityEvent(victim, damager, null, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        damage, false, FinalDamage.IDENTITY);
  }

  private LivingRef attackerAt(double x, double z) {
    LivingRef attacker = mock(LivingRef.class);
    lenient().when(attacker.location()).thenReturn(new Loc(world, x, 64D, z));
    return attacker;
  }

  private void runImmediate() {
    while (!immediate.isEmpty()) {
      List<Runnable> batch = List.copyOf(immediate);
      immediate.clear();
      batch.forEach(Runnable::run);
    }
  }

  private ItemRef item(Id type) {
    ItemRef item = mock(ItemRef.class);
    lenient().when(item.type()).thenReturn(type);
    return item;
  }

  private MobRef skeleton() {
    MobRef skeleton = mock(MobRef.class);
    MemoryData data = new MemoryData();
    lenient().when(skeleton.data()).thenReturn(data);
    lenient().when(skeleton.type()).thenReturn(SKELETON);
    lenient().when(skeleton.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(skeleton.isValid()).thenReturn(true);
    lenient().when(skeleton.world()).thenReturn(world);
    lenient().when(skeleton.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    lenient().when(skeleton.attributeValue(any(Id.class))).thenReturn(Double.NaN);
    doAnswer(invocation -> {
      ItemRef item = invocation.getArgument(1);
      if (item == null) {
        worn.remove(invocation.<EquipmentSlot>getArgument(0));
      } else {
        worn.put(invocation.getArgument(0), item.type());
      }
      return null;
    }).when(skeleton).setEquipment(any(EquipmentSlot.class), any());
    worn.clear();
    return skeleton;
  }
}
