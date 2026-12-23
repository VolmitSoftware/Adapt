package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter's base snare and kill abilities: farmed mobs pay nothing, and a snare lives exactly as long as its block. */
class HunterSnareRuntimeTest {
  private static final Id SNARE_BLOCK = Id.adapt("test_snare");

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
    AdaptPorts.uninstall(DeclaredContent.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void snareLinePaysForANaturalMobOnly() {
    HunterSnareLine line = learn(HunterSnareLine.class, 5);
    placeSnare(2, 0);
    FakeLiving spawned = zombie(2.5D, 0.5D);
    MobOrigin.record(spawned, CreatureSpawnEvent.Reason.SPAWNER);

    line.onTick();
    platform.scheduler().advance(3);

    assertThat(spawned.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
    assertThat(XpPaid.by(profile, line)).isZero();

    zombie(2.5D, 0.6D);
    line.onTick();
    platform.scheduler().advance(3);
    assertThat(XpPaid.by(profile, line)).isPositive();
  }

  @Test
  void predatorFocusPaysNothingForASpawnerMob() {
    HunterPredatorFocus focus = learn(HunterPredatorFocus.class, 5);
    FakeLiving spawned = zombie(1.5D, 0.5D);
    MobOrigin.record(spawned, CreatureSpawnEvent.Reason.SPAWNER);

    for (int hit = 0; hit < 3; hit++) {
      hit(spawned, 1D);
    }

    assertThat(profile.getData().getStat("hunter.predator-focus.ramped-hits")).isPositive();
    assertThat(XpPaid.by(profile, focus)).isZero();
  }

  @Test
  void bloodTrailPaysNothingForASpawnerMob() {
    HunterBloodTrail trail = learn(HunterBloodTrail.class, 5);
    FakeLiving spawned = zombie(1.5D, 0.5D);
    spawned.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    spawned.setHealth(12D);
    MobOrigin.record(spawned, CreatureSpawnEvent.Reason.SPAWNER);

    hit(spawned, 4D);

    assertThat(trail.hasTickDemand()).isTrue();
    assertThat(XpPaid.by(profile, trail)).isZero();
  }

  @Test
  void trophySkinnerAddsNothingForASpawnerMob() {
    HunterTrophySkinner skinner = learn(HunterTrophySkinner.class, 5);
    skinner.getConfig().dropChanceBase = 1D;
    player.setSneaking(true);
    FakeLiving spawned = zombie(1.5D, 0.5D);
    MobOrigin.record(spawned, CreatureSpawnEvent.Reason.SPAWNER);

    EntityDeathEvent death = adapt.post(new EntityDeathEvent(spawned, player, player, player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 0));

    assertThat(death.drops()).isEmpty();
    assertThat(XpPaid.by(profile, skinner)).isZero();
  }

  @Test
  void whereTheMarkCueIsNotAttachedAClientWithTheModSeesTheGather() {
    learn(HunterTrophySkinner.class, 5);
    player.setSneaking(true);
    CueClients clients = CueClients.install(adapt, player);
    clients.plain(2.5D, 61D, 2.5D);

    adapt.post(new EntityDeathEvent(zombie(1.5D, 0.5D), player, player, player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 0));

    assertThat(clients.cues(player)).containsOnlyOnce(Looks.GATHER);
  }

  @Test
  void aBrokenSnareBlockEndsTheSnare() {
    HunterSnareLine line = learn(HunterSnareLine.class, 1);
    ItemRef snare = HunterSnares.buildSnareItem(1);
    registerBlocks();
    placeSnare(snare, 2, 0);
    BlockRef block = platform.world().blockAt(2, 61, 0);
    assertThat(block.type()).isEqualTo(SNARE_BLOCK);

    block.setType(Id.minecraft("air"), false);
    line.onTick();
    platform.scheduler().advance(3);
    FakeLiving zombie = zombie(2.5D, 0.5D);
    line.onTick();
    platform.scheduler().advance(3);

    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
    assertThat(line.hasTickDemand()).isFalse();
  }

  @Test
  void aSnareForgottenOnQuitTakesItsBlockWithIt() {
    learn(HunterSnareLine.class, 1);
    ItemRef snare = HunterSnares.buildSnareItem(1);
    registerBlocks();
    placeSnare(snare, 2, 0);

    adapt.post(new PlayerQuitEvent(player));
    platform.scheduler().advance(3);

    assertThat(platform.world().blockAt(2, 61, 0).type()).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void aSnareClickWithoutSnareLineSaysWhatItNeeds() {
    ItemRef snare = HunterSnares.buildSnareItem(1);
    player.setSneaking(true);
    player.holding(snare);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, snare,
        platform.world().blockAt(2, 60, 0), BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs Snare Line or Stalker's Trail"));
  }

  @Test
  void aSnareClickOnACraftingTableWithoutSneakingOpensTheTable() {
    HunterSnareLine line = learn(HunterSnareLine.class, 1);
    ItemRef snare = HunterSnares.buildSnareItem(1);
    platform.world().set(2, 60, 0, "crafting_table");
    player.holding(snare);

    PlayerInteractEvent click = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, snare, platform.world().blockAt(2, 60, 0), BlockFace.UP, null, UseResult.DEFAULT,
        UseResult.DEFAULT));

    assertThat(click.useBlock()).isEqualTo(UseResult.DEFAULT);
    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
    assertThat(line.hasTickDemand()).isFalse();
  }

  @Test
  void noSnareIsSetWhereThePlayerMayNotPlaceBlocks() {
    HunterSnareLine line = learn(HunterSnareLine.class, 1);
    ItemRef snare = HunterSnares.buildSnareItem(1);
    Protector noBuilding = new NoBuilding();
    AdaptApi.protection().register(noBuilding);
    try {
      player.setSneaking(true);
      player.holding(snare);
      adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, snare,
          platform.world().blockAt(2, 60, 0), BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
    } finally {
      AdaptApi.protection().unregister(noBuilding);
    }

    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
    assertThat(line.hasTickDemand()).isFalse();
  }

  private void placeSnare(int x, int z) {
    placeSnare(HunterSnares.buildSnareItem(1), x, z);
  }

  private void placeSnare(ItemRef snare, int x, int z) {
    player.setSneaking(true);
    player.holding(snare);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, snare,
        platform.world().blockAt(x, 60, z), BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
    assertThat(player.inventory().mainHand().isEmpty()).isTrue();
  }

  private void registerBlocks() {
    AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
      @Override
      public boolean registered() {
        return true;
      }

      @Override
      public <D> boolean placeBlock(CustomBlock.Definition<D> definition, BlockRef block, int lifetimeTicks) {
        block.setType(SNARE_BLOCK, false);
        return true;
      }

      @Override
      public boolean isBlock(CustomBlock.Definition<?> definition, BlockRef block) {
        return SNARE_BLOCK.equals(block.type());
      }

      @Override
      public boolean setBlockState(CustomBlock.Definition<?> definition, BlockRef block, String property, int value) {
        return isBlock(definition, block);
      }

      @Override
      public boolean removeBlock(CustomBlock.Definition<?> definition, BlockRef block) {
        block.setType(Id.minecraft("air"), false);
        return true;
      }
    });
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    platform.world().add(zombie);
    platform.host().track(zombie);
    return zombie;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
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

  /** A claim where the player may use things but not build. */
  private static final class NoBuilding implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
