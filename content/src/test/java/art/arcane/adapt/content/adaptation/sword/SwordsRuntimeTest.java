package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.XpPaid;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SwordsRuntimeTest {
  private static final Id MAGIC = Id.minecraft("magic");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Duelist", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MotionPort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("swords");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("swords").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private FakeLiving zombie() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.trait(EntityTrait.ZOMBIE);
    return zombie;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  @Test
  void swordHitsCountForTheSkill() {
    hit(zombie(), 6D);

    assertThat(profile.getData().getStat("sword.hits")).isEqualTo(1D);
    assertThat(profile.getData().getStat("sword.damage")).isPositive();
  }

  @Test
  void dualWieldRaisesTheHitWithASwordInEachHand() {
    learn(SwordsDualWield.class, 1);
    player.inventory().setOffHand(FakeItem.tool("iron_sword", 250));

    EntityDamageByEntityEvent event = hit(zombie(), 10D);

    assertThat(event.damage()).isGreaterThan(10D);
  }

  @Test
  void bloodyBladeBleedsWithMagicDamageCreditedToTheAttacker() {
    learn(SwordsBloodyBlade.class, 1);
    FakeLiving target = zombie();

    hit(target, 4D);
    platform.scheduler().advance(6);

    assertThat(target.lastDamageType()).isEqualTo(MAGIC);
    assertThat(target.lastDamageSource()).isSameAs(player);
  }

  @Test
  void poisonedBladeBleedsPoisonImmuneTargetsWithoutTheBukkitVisual() {
    learn(SwordsPoisonedBlade.class, 1);
    FakeLiving target = zombie();

    hit(target, 4D);
    platform.scheduler().advance(3);

    assertThat(target.lastDamageType()).isEqualTo(MAGIC);
    assertThat(target.lastDamageSource()).isSameAs(player);
  }

  @Test
  void heirloomEdgeMarksRenamedSwordsAndBanksKillsIntoTheBlade() {
    SwordsHeirloomEdge heirloom = learn(SwordsHeirloomEdge.class, 5);
    FakeItem sword = FakeItem.tool("diamond_sword", 1561);

    PrepareAnvilEvent prepare = adapt.post(new PrepareAnvilEvent(player, InventoryKind.ANVIL,
        List.of(sword.copy()), sword, "Oathkeeper", 1));
    ItemRef result = prepare.result();
    assertThat(result.lore()).hasSize(1);

    player.holding(result);
    for (int kill = 0; kill < heirloom.getConfig().killsPerBank; kill++) {
      adapt.post(new EntityDeathEvent(zombie(), player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0));
      platform.scheduler().advance(1);
    }

    FakeItem held = (FakeItem) player.inventory().mainHand();
    AttributeMod bonus = held.attributeModifier(Attributes.ATTACK_DAMAGE, Id.adapt("heirloom_edge_damage"));
    assertThat(bonus).isNotNull();
    assertThat(bonus.amount()).isPositive();
    assertThat(held.attributeModifierSlot(Id.adapt("heirloom_edge_damage"))).isEqualTo(EquipmentSlot.MAIN_HAND);
    assertThat(held.lore()).hasSize(1);
    assertThat(profile.getData().getStat("swords.heirloom-edge.banks")).isEqualTo(1D);
  }

  @Test
  void lungeStrikeArmsItsKernelOnlyWithASwordInHand() {
    Kernels kernels = new Kernels();
    AdaptPorts.install(MotionPort.class, kernels);
    SwordsLungeStrike lunge = learn(SwordsLungeStrike.class, 5);
    player.holding(FakeItem.tool("diamond_axe", 1561));

    lunge.onTick();

    assertThat(kernels.granted(player)).isTrue();
    assertThat(kernels.state(player, SwordsDeclarations.KERNEL_LUNGE).charges()).isZero();

    player.holding(FakeItem.tool("iron_sword", 250));
    adapt.post(new PlayerItemHeldEvent(player, 0, 1));
    platform.scheduler().advance(2);

    assertThat(kernels.state(player, SwordsDeclarations.KERNEL_LUNGE).charges()).isEqualTo(1);
  }

  @Test
  void lungeStrikesSurgeOutlastsTheSlowdownOfTheSprintHitThatTriggeredIt() {
    SwordsLungeStrike lunge = learn(SwordsLungeStrike.class, 1);
    lunge.getConfig().maxSurge = 0.1D;
    player.setSprinting(true);

    hit(zombie(), 2D);
    // A sprint hit slows its attacker straight after the damage event, to 60% of its ground speed.
    Vec3 hitting = player.velocity();
    player.setVelocity(new Vec3(hitting.x() * 0.6D, hitting.y(), hitting.z() * 0.6D));
    platform.scheduler().advance(1);

    assertThat(player.velocity().withY(0D).length()).isCloseTo(0.1D, within(1.0E-9D));
  }

  @Test
  void macheteCutsBonemealedGrassWithoutPayingXp() {
    AdaptPorts.install(WorldDataPort.class, new Placements());
    SwordsMachete machete = learn(SwordsMachete.class, machete().getMaxLevel());
    platform.world().set(0, 62, 2, "tall_grass");
    XpProvenance.recordBonemeal(platform.world().blockAt(0, 62, 2));

    swing();

    assertThat(XpPaid.by(profile, machete)).isZero();
  }

  @Test
  void machetePaysXpForWildGrass() {
    AdaptPorts.install(WorldDataPort.class, new Placements());
    SwordsMachete machete = learn(SwordsMachete.class, machete().getMaxLevel());
    platform.world().set(0, 62, 2, "tall_grass");

    swing();

    assertThat(XpPaid.by(profile, machete)).isPositive();
  }

  @Test
  void poisonedBladeIgnoresAbilityDamageDealtWithASwordInHand() {
    SwordsPoisonedBlade blade = learn(SwordsPoisonedBlade.class, 4);
    AbilityHitLiving cow = platform.world().add(new AbilityHitLiving(adapt, blade, Id.minecraft("cow"),
        new Loc(platform.world(), 2.5D, 61D, 0.5D)));

    AbilityDamage.deal(cow, 2D, player);

    assertThat(cow.effect(Id.minecraft("poison"))).isNull();
  }

  @Test
  void poisonedBladeLastsAsLongAsItsLoreSays() {
    learn(SwordsPoisonedBlade.class, 4);
    FakeLiving cow = platform.world().add(new FakeLiving(Id.minecraft("cow"), new Loc(platform.world(), 2.5D, 61D, 0.5D)));

    hit(cow, 2D);

    assertThat(cow.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(SwordsPoisonedBlade.poisonTicks(4));
  }

  private SwordsMachete machete() {
    return (SwordsMachete) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("swords").getAdaptations().stream()
        .filter(SwordsMachete.class::isInstance).findFirst().orElseThrow();
  }

  private void swing() {
    ItemRef sword = player.inventory().mainHand();
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, sword, null, null, null, UseResult.DENY, UseResult.DEFAULT));
    platform.scheduler().advance(20);
  }

  private static final class Kernels implements MotionPort {
    private final Map<UUID, MotionState> states = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      states.putIfAbsent(player.uuid(), MotionState.IDLE);
    }

    @Override
    public void revoke(PlayerRef player, Id kernel) {
      states.remove(player.uuid());
    }

    @Override
    public MotionState state(PlayerRef player, Id kernel) {
      return states.getOrDefault(player.uuid(), MotionState.IDLE);
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
      states.computeIfPresent(player.uuid(), (UUID id, MotionState state) -> state.withCharges(charges).withCooldown(cooldownTicks));
    }

    @Override
    public Subscription onAct(Id kernel, MotionListener listener) {
      return Subscription.NONE;
    }

    boolean granted(PlayerRef player) {
      return states.containsKey(player.uuid());
    }
  }

  private static final class Placements implements WorldDataPort {
    private final Map<BlockPos, Placement> placements = new ConcurrentHashMap<>();

    @Override
    public double reportEarnings(BlockRef block) {
      return 1D;
    }

    @Override
    public double getEarningsMultiplier(BlockRef block) {
      return 1D;
    }

    @Override
    public Placement placement(BlockRef block) {
      return placements.get(block.pos());
    }

    @Override
    public void setPlacement(BlockRef block, Placement placement) {
      placements.put(block.pos(), placement);
    }

    @Override
    public void clearPlacement(BlockRef block) {
      placements.remove(block.pos());
    }

    @Override
    public UUID blockOwner(BlockRef block) {
      return null;
    }

    @Override
    public void setBlockOwner(BlockRef block, UUID owner) {
    }
  }
}
