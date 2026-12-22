package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.PotionContents;
import java.util.List;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Architect leading Brewing, first ability: Tinctured Mortar sets a brew into sneak-placed blocks. */
class TincturedMortarTest {
  private static final int Y = SignatureBench.Y;
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "brewing", SkillBrewing.class);
    rig.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    rig.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    rig.bench.platform.host().effect(Brews.INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    rig.bench.platform.host().effect(Brews.INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBeneficialSoakHealsTheOwnerAndOtherPlayers() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(Brews.INSTANT_HEALTH, 1, 0)));
    rig.place(4, Y - 1, 4, "stone");
    rig.place(5, Y - 1, 4, "stone");
    rig.bench.player.teleport(new Loc(rig.bench.world, 4.5D, Y, 4.5D), TeleportCause.PLUGIN);
    FakePlayer other = rig.bench.platform.player("Other", 5.5D, Y, 4.5D);
    rig.bench.player.setHealth(10D);
    other.setHealth(10D);

    soak(mortar);

    assertThat(rig.bench.player.health()).isEqualTo(14D);
    assertThat(other.health()).isEqualTo(14D);
  }

  @Test
  void aHarmfulSoakReachesHostilesButNotItsOwner() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(POISON, 200, 0)));
    rig.place(4, Y - 1, 4, "stone");
    rig.place(5, Y - 1, 4, "stone");
    FakeLiving zombie = rig.zombie(4.5D, Y, 4.5D);
    rig.bench.player.teleport(new Loc(rig.bench.world, 5.5D, Y, 4.5D), TeleportCause.PLUGIN);

    soak(mortar);

    assertThat(zombie.hasEffect(POISON)).isTrue();
    assertThat(rig.bench.player.hasEffect(POISON)).isFalse();
  }

  @Test
  void aHelpfulSoakSkipsHostiles() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(SPEED, 200, 0)));
    rig.place(4, Y - 1, 4, "stone");
    FakeLiving zombie = rig.zombie(4.5D, Y, 4.5D);

    soak(mortar);

    assertThat(zombie.hasEffect(SPEED)).isFalse();
  }

  @Test
  void placingWithoutSneakingSetsNoBrew() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(SPEED, 200, 0)));
    rig.place(4, Y - 1, 4, "stone");
    rig.bench.player.teleport(new Loc(rig.bench.world, 4.5D, Y, 4.5D), TeleportCause.PLUGIN);

    soak(mortar);

    assertThat(rig.bench.player.hasEffect(SPEED)).isFalse();
  }

  @Test
  void aHarmingSoakSkipsPlayersWherePvpIsOff() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(POISON, 200, 0)));
    rig.place(4, Y - 1, 4, "stone");
    FakePlayer other = rig.bench.platform.player("Other", 4.5D, Y, 4.5D);
    Protector noPvp = new Protector() {
      @Override
      public String name() {
        return "no-pvp";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.PVP;
      }
    };
    AdaptApi.protection().register(noPvp);
    try {
      soak(mortar);
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }
    assertThat(other.hasEffect(POISON)).isFalse();

    soak(mortar);
    assertThat(other.hasEffect(POISON)).isTrue();
  }

  @Test
  void instantEffectsLandAtMostOncePerSpacingPerCreature() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(Brews.INSTANT_HEALTH, 1, 0)));
    rig.place(4, Y - 1, 4, "stone");
    rig.bench.player.teleport(new Loc(rig.bench.world, 4.5D, Y, 4.5D), TeleportCause.PLUGIN);
    rig.bench.player.setHealth(4D);

    soak(mortar);
    soak(mortar);
    assertThat(rig.bench.player.health()).isEqualTo(8D);

    mortar.getConfig().instantSpacingMillis = 0L;
    soak(mortar);
    assertThat(rig.bench.player.health()).isEqualTo(12D);
  }

  @Test
  void spawnerMobsAreSkippedByHarmfulSoaks() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(POISON, 200, 0)));
    rig.place(4, Y - 1, 4, "stone");
    rig.place(6, Y - 1, 4, "stone");
    FakeLiving spawned = rig.zombie(4.5D, Y, 4.5D);
    MobOrigin.record(spawned, CreatureSpawnEvent.Reason.SPAWNER);
    FakeLiving wild = rig.zombie(6.5D, Y, 4.5D);

    soak(mortar);

    assertThat(spawned.hasEffect(POISON)).isFalse();
    assertThat(wild.hasEffect(POISON)).isTrue();
  }

  @Test
  void aMobKilledBySoakDamageDropsNothing() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(Brews.INSTANT_DAMAGE, 1, 0)));
    rig.place(4, Y - 1, 4, "stone");
    FakeLiving soaked = rig.zombie(4.5D, Y, 4.5D);
    FakeLiving other = rig.zombie(9.5D, Y, 9.5D);

    soak(mortar);
    assertThat(soaked.damageTaken()).isPositive();
    EntityDeathEvent soakDeath = rig.bench.adapt.post(new EntityDeathEvent(soaked, null, null, null, DamageCause.MAGIC,
        List.of(FakeItem.of("rotten_flesh")), 5));
    EntityDeathEvent unsoakedDeath = rig.bench.adapt.post(new EntityDeathEvent(other, rig.bench.player, rig.bench.player,
        rig.bench.player, DamageCause.MAGIC, List.of(FakeItem.of("rotten_flesh")), 5));

    assertThat(soakDeath.drops()).isEmpty();
    assertThat(soakDeath.droppedExp()).isZero();
    assertThat(unsoakedDeath.drops()).hasSize(1);
    assertThat(unsoakedDeath.droppedExp()).isEqualTo(5);
  }

  @Test
  void theServerCapOfBrewedBlocksHolds() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 3, TincturedMortar.class);
    mortar.getConfig().maxBlocks = 2;
    rig.bench.player.setSneaking(true);
    for (int x = 0; x < 3; x++) {
      rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(SPEED, 200, 0)));
      rig.place(x * 2, Y - 1, 4, "stone");
    }
    FakePlayer first = rig.bench.platform.player("First", 0.5D, Y, 4.5D);
    FakePlayer third = rig.bench.platform.player("Third", 4.5D, Y, 4.5D);

    soak(mortar);

    assertThat(first.hasEffect(SPEED)).isTrue();
    assertThat(third.hasEffect(SPEED)).isFalse();
  }

  @Test
  void levelOneSpendsAPotionOnFourBlocks() {
    rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(SPEED, 200, 0)));
    for (int x = 0; x < 4; x++) {
      rig.place(x, Y - 1, 4, "stone");
    }

    assertThat(rig.bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void levelTwoStretchesOnePotionOverSixBlocks() {
    rig.learn(AbilitySlot.FIRST, 2, TincturedMortar.class);
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(potion(EffectInstance.of(SPEED, 200, 0)));
    for (int x = 0; x < 5; x++) {
      rig.place(x, Y - 1, 4, "stone");
    }
    assertThat(rig.bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("splash_potion"));

    rig.place(5, Y - 1, 4, "stone");
    assertThat(rig.bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  private void soak(TincturedMortar mortar) {
    mortar.onTick();
    rig.bench.advance(2);
  }

  @Test
  void aSlabOrPathGetsItsStainAtItsOwnTopAndAStairStepOrWallGetsNone() {
    TincturedMortar.Spot slab = TincturedMortar.spot(List.of(new Box(0D, 0D, 0D, 1D, 0.5D, 1D)));
    TincturedMortar.Spot path = TincturedMortar.spot(List.of(new Box(0D, 0D, 0D, 1D, 0.9375D, 1D)));
    TincturedMortar.Spot stair = TincturedMortar.spot(List.of(new Box(0D, 0D, 0D, 1D, 0.5D, 1D), new Box(0D, 0.5D, 0.5D, 1D, 1D, 1D)));

    assertThat(slab.centre().y()).isCloseTo(0.52D, within(1.0E-9D));
    assertThat(slab.radius()).isCloseTo(0.46D, within(1.0E-9D));
    assertThat(path.centre().y()).isCloseTo(0.9575D, within(1.0E-9D));
    assertThat(stair).isNull();
    assertThat(TincturedMortar.spot(List.of(new Box(0.25D, 0D, 0.25D, 0.75D, 1.5D, 0.75D)))).isNull();
    assertThat(TincturedMortar.spot(List.of())).isNull();
  }

  @Test
  void stainsAreGroupedSevenToAnAnchorKeyedByOwnerAndChunk() {
    try (RecordingAnchors anchors = new RecordingAnchors()) {
      rig.learn(AbilitySlot.FIRST, 3, TincturedMortar.class);
      rig.bench.player.setSneaking(true);
      for (int i = 0; i < 8; i++) {
        rig.bench.player.inventory().setOffHand(potion());
        rig.place(i, SignatureBench.Y - 1, 4, "stone");
      }

      List<RecordingAnchors.Placed> live = anchors.live();
      String owner = rig.bench.player.uuid().toString();
      assertThat(live).extracting(RecordingAnchors.Placed::key).containsExactlyInAnyOrder(owner + ":0:0:0", owner + ":0:0:1");
      RecordingAnchors.Placed full = live.stream().filter((RecordingAnchors.Placed a) -> a.key().endsWith(":0")).findFirst().orElseThrow();
      assertThat(full.args.has("p6")).isTrue();
      assertThat(full.args.has("p7")).isFalse();
      assertThat(full.args.vector("p0", null).y()).isCloseTo(SignatureBench.Y + 0.02D, within(1.0E-9D));
      assertThat(full.args.color("c0", null)).isNotNull();
      assertThat(full.args.names().size()).isLessThanOrEqualTo(32);
    }
  }

  @Test
  void aBrokenOrReplacedBlockLosesItsStain() {
    try (RecordingAnchors anchors = new RecordingAnchors()) {
      TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
      rig.bench.player.setSneaking(true);
      rig.bench.player.inventory().setOffHand(potion());
      rig.place(4, SignatureBench.Y - 1, 4, "stone");
      rig.bench.player.inventory().setOffHand(potion());
      rig.place(5, SignatureBench.Y - 1, 4, "stone");
      RecordingAnchors.Placed anchor = anchors.live().get(0);
      assertThat(anchor.args.has("p1")).isTrue();

      rig.bench.world.set(new BlockPos(5, SignatureBench.Y - 1, 4), FakeBlockState.of("dirt"));
      mortar.onTick();
      assertThat(anchor.args.has("p1")).isFalse();
      assertThat(anchor.removed).isFalse();

      rig.bench.world.set(new BlockPos(4, SignatureBench.Y - 1, 4), FakeBlockState.of("air"));
      mortar.onTick();
      assertThat(anchors.live()).isEmpty();
    }
  }

  private FakeItem potion() {
    return potion(EffectInstance.of(SPEED, 200, 0));
  }

  private FakeItem potion(EffectInstance effect) {
    FakeItem potion = FakeItem.of("splash_potion");
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(effect)));
    return potion;
  }
}
