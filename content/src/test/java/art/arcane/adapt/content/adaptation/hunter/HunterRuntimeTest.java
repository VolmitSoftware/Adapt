package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.engine.platform.EngineLastDamage;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HunterRuntimeTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Hunter", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillHunter.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertTrue(adapt.handlerFailures().isEmpty(), () -> String.valueOf(adapt.handlerFailures()));
  }

  @Test
  void hunterCreditsThePlayersOwnKill() {
    adapt.post(death(zombie(), List.of()));

    assertEquals(1D, profile.getData().getStat("killed.kills"));
    assertEquals(1D, profile.getData().getStat("killed.monsters"));
  }

  @Test
  void hunterPaysNothingForAGolemKill() {
    FakeLiving victim = zombie();
    victim.setLastDamage(new EngineLastDamage(DamageCause.ENTITY_ATTACK, boundGolem(), 4D));

    adapt.post(death(victim, List.of()));

    assertEquals(0D, profile.getData().getStat("killed.kills"));
  }

  @Test
  void blockDropTransferIgnoresAlreadyClaimedDrops() throws Exception {
    Method handler = HunterDropToInventory.class.getDeclaredMethod("on", BlockDropItemEvent.class);
    Handle handle = handler.getAnnotation(Handle.class);

    assertNotNull(handle);
    assertEquals(EventPriority.HIGHEST, handle.priority());
    assertNull(handler.getAnnotation(ReceiveCancelledEvents.class));
  }

  @Test
  void everyDamageHandlerNeverReceivesAlreadyCancelledDamage() throws Exception {
    for (Class<?> adaptationType : List.of(HunterPredatorFocus.class, HunterBigGameHunter.class, HunterBloodTrail.class)) {
      Method handler = adaptationType.getDeclaredMethod("on", EntityDamageByEntityEvent.class);
      assertNotNull(handler.getAnnotation(Handle.class), adaptationType.getSimpleName());
      assertNull(handler.getAnnotation(ReceiveCancelledEvents.class), adaptationType.getSimpleName());
    }
  }

  @Test
  void mobDropsGoToTheKillersInventory() {
    learn(HunterDropToInventory.class, 1);

    EntityDeathEvent event = adapt.post(death(zombie(), List.of(FakeItem.of("leather"))));

    assertTrue(event.drops().isEmpty());
    assertTrue(player.inventory().contains(Id.minecraft("leather"), 1));
    assertEquals(1D, profile.getData().getStat("hunter.drop-to-inv.items-caught"));
  }

  @Test
  void cancelledDeathsNeverFillTheHuntersInventory() {
    learn(HunterDropToInventory.class, 1);
    EntityDeathEvent event = death(zombie(), List.of(FakeItem.of("leather")));
    event.setPlatformCancelled(true);

    adapt.post(event);

    assertEquals(1, event.drops().size());
    assertFalse(player.inventory().contains(Id.minecraft("leather"), 1));
  }

  @Test
  void fakePlayerKillsKeepTheirDrops() {
    learn(HunterDropToInventory.class, 1);
    player.setFakePlayer(true);

    EntityDeathEvent event = adapt.post(death(zombie(), List.of(FakeItem.of("leather"))));

    assertEquals(1, event.drops().size());
    assertFalse(player.inventory().contains(Id.minecraft("leather"), 1));
  }

  @Test
  void resistanceAppliesItsBuff() {
    learn(HunterResistance.class, 1);

    adapt.post(hurt());

    assertTrue(player.hasEffect(Id.minecraft("resistance")));
  }

  @Test
  void resistanceDoesNothingWhenTheEffectIsMissing() {
    learn(HunterResistance.class, 1);
    platform.host().removeRegistryId(RegistryKind.EFFECT, Id.minecraft("resistance"));

    adapt.post(hurt());

    assertFalse(player.hasEffect(Id.minecraft("resistance")));
    assertFalse(player.hasEffect(Id.minecraft("hunger")));
  }

  @Test
  void resistanceAppliesTheStatedLevelAndNeverReachesImmunity() {
    HunterResistance resistance = learn(HunterResistance.class, 1);

    adapt.post(hurt());
    assertEquals(0, player.effect(Id.minecraft("resistance")).amplifier());

    player.removeEffect(Id.minecraft("resistance"));
    player.removeEffect(Id.minecraft("hunger"));
    learn(HunterResistance.class, resistance.getConfig().maxLevel);
    adapt.post(hurt());
    assertTrue(player.effect(Id.minecraft("resistance")).amplifier() < 4);
  }

  @Test
  void regenAppliesTheStatedLevel() {
    learn(HunterRegen.class, 5);

    adapt.post(hurt());

    assertEquals(4, player.effect(Id.minecraft("regeneration")).amplifier());
  }

  @Test
  void aLevelAboveThePenaltyBaseStillPoisonsAStarvingHunter() {
    learn(HunterResistance.class, 1).getConfig().maxLevel = 8;
    learn(HunterResistance.class, 8);
    player.setFoodLevel(0);

    adapt.post(hurt());
    platform.scheduler().advance(2);

    assertTrue(player.hasEffect(Id.minecraft("poison")));
  }

  @Test
  void dropToInventoryPlaysNoCatchWhenNothingWasCaught() {
    learn(HunterDropToInventory.class, 1);

    adapt.post(death(zombie(), new ArrayList<>()));
    platform.scheduler().advance(2);

    assertEquals(0D, profile.getData().getStat("hunter.drop-to-inv.items-caught"));
    assertTrue(platform.fx().particles().stream()
        .noneMatch((RecordingFx.Particle particle) -> particle.spec().type().equals(Particles.WAX_ON.type())));
  }

  @Test
  void whereTheHaulCueIsNotAttachedAClientWithTheModSeesTheGather() {
    learn(HunterDropToInventory.class, 1);
    CueClients clients = CueClients.install(adapt, player);
    clients.plain(2.5D, 61D, 2.5D);
    List<ItemRef> drops = new ArrayList<>();
    for (int i = 0; i < 6; i++) {
      drops.add(FakeItem.of("leather"));
    }

    adapt.post(death(zombie(), drops));

    assertTrue(clients.cues(player).contains(Looks.GATHER));
  }

  @Test
  void whereTheAdrenalineKillCueIsNotAttachedAClientWithTheModSeesTheGather() {
    learn(HunterAdrenaline.class, 1);
    CueClients clients = CueClients.install(adapt, player);
    clients.plain(2.5D, 61D, 2.5D);
    player.setHealth(4D);
    FakeLiving victim = zombie();
    victim.setHealth(1D);

    adapt.post(new EntityDamageByEntityEvent(victim, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));

    assertTrue(clients.cues(player).contains(Looks.GATHER));
  }

  @Test
  void heightsEndsOnDeathAndTheNextHitGrantsItAgain() {
    HunterJumpBoost heights = learn(HunterJumpBoost.class, 5);
    adapt.post(hurt());
    platform.scheduler().advance(2);
    assertTrue(heights.boosted(player));

    adapt.post(new PlayerDeathEvent(player, null, null, null, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0,
        false, false, 0, 0, 0));
    player.removeEffect(Id.minecraft("hunger"));

    assertFalse(heights.boosted(player));
    adapt.post(hurt());
    assertFalse(player.modifiers(Attributes.JUMP_STRENGTH).isEmpty());
  }

  @Test
  void speedTakesAConsumableOnlyForABurstThatStarts() {
    HunterSpeed speed = learn(HunterSpeed.class, 5);
    speed.getConfig().useConsumable = true;
    player.inventory().addItem(new FakeItem(Id.minecraft("rotten_flesh"), 10));

    adapt.post(hurt());
    adapt.post(hurt());
    adapt.post(hurt());

    assertTrue(player.inventory().contains(Id.minecraft("rotten_flesh"), 9));
    assertFalse(player.inventory().contains(Id.minecraft("rotten_flesh"), 10));
  }

  @Test
  void aPredictedSpeedBurstIsNotChargedAgainWhileItRuns() {
    Kernels kernels = new Kernels();
    AdaptPorts.install(MotionPort.class, kernels);
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.MOTION;
      }
    });
    try {
      learn(HunterSpeed.class, 5);

      adapt.post(hurt());
      platform.scheduler().advance(2);
      player.removeEffect(Id.minecraft("hunger"));
      adapt.post(hurt());
      platform.scheduler().advance(2);

      assertEquals(1, kernels.charges);
      assertFalse(player.hasEffect(Id.minecraft("hunger")));
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
      AdaptPorts.uninstall(ClientFeatures.class);
    }
  }

  private EntityDamageEvent hurt() {
    return new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D, base -> base);
  }

  private FakeLiving boundGolem() {
    FakeLiving golem = new FakeLiving(Id.minecraft("iron_golem"), new Loc(platform.world(), 3.5D, 61D, 0.5D));
    golem.data().set(GolemState.KEY, "{}");
    return golem;
  }

  private FakeLiving zombie() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    return zombie;
  }

  private EntityDeathEvent death(FakeLiving victim, List<ItemRef> drops) {
    return new EntityDeathEvent(victim, player, player, player, DamageCause.ENTITY_ATTACK, drops, 0);
  }

  /** A motion port whose burst kernel keeps every charge it is given, as a client still bursting does. */
  private static final class Kernels implements MotionPort {
    private int charges;

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public MotionState state(PlayerRef player, Id kernel) {
      return MotionState.IDLE.withCharges(charges);
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int value, int cooldownTicks) {
      charges += value;
    }
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("hunter");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("hunter").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
