package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Pickaxes leading Agility, third ability: Seam Hook mines distant ore into the inventory and reels you to the face. */
class SeamHookTest {
  private static final int Y = SignatureBench.Y;
  private static final int EYE = Y + 1;
  private static final Id IRON_ORE = Id.minecraft("iron_ore");
  private static final Id RAW_IRON = Id.minecraft("raw_iron");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pickaxe;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAgility.class));
    bench.kit.mutate("pickaxe", "agility");
    pickaxe = PickaxeKit.pickaxe(bench);
    bench.upgrade("agility", Skyrunner.class, 1);
    bench.world.drops(IRON_ORE, List.of(new FakeItem(RAW_IRON, 1)));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.kit.learn("pickaxe", "agility", AbilitySlot.THIRD, level);
  }

  /** A stone wall across the player's view at {@code z}, with {@code ore} at eye height in front of them. */
  private BlockRef wall(int z, String ore) {
    for (int x = -2; x <= 2; x++) {
      for (int y = Y - 1; y <= Y + 3; y++) {
        bench.world.set(x, y, z, "stone");
      }
    }
    bench.world.set(0, EYE, z, ore);
    return bench.world.blockAt(0, EYE, z);
  }

  private void hook() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private int carried(Id type) {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  @Test
  void levelOneHooksOreWithinTwelveBlocks() {
    learn(1);
    BlockRef ore = wall(10, "iron_ore");

    hook();

    assertThat(ore.isAir()).isTrue();
    assertThat(carried(RAW_IRON)).isEqualTo(1);
  }

  @Test
  void levelOneCannotReachSixteenBlocksButLevelTwoCan() {
    learn(1);
    BlockRef ore = wall(15, "iron_ore");
    hook();
    assertThat(ore.type()).isEqualTo(IRON_ORE);

    learn(2);
    hook();
    assertThat(ore.isAir()).isTrue();
  }

  @Test
  void oreInsideNormalReachIsLeftToTheSwing() {
    learn(3);
    BlockRef ore = wall(3, "iron_ore");

    hook();

    assertThat(ore.type()).isEqualTo(IRON_ORE);
  }

  @Test
  void motherlodeTakesTheWholeVeinIntoTheInventory() {
    learn(3);
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    BlockRef ore = wall(10, "iron_ore");
    bench.world.set(1, EYE, 10, "iron_ore");
    bench.world.set(1, EYE + 1, 10, "iron_ore");

    hook();

    assertThat(ore.isAir()).isTrue();
    assertThat(bench.world.blockAt(1, EYE, 10).isAir()).isTrue();
    assertThat(bench.world.blockAt(1, EYE + 1, 10).isAir()).isTrue();
    assertThat(carried(RAW_IRON) + carried(Id.minecraft("iron_ingot"))).isEqualTo(3);
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void sneakingAsTheHookSetsStaysPut() {
    learn(1);
    wall(10, "iron_ore");

    hook();
    bench.player.setSneaking(true);
    bench.advance(6);

    assertThat(bench.player.velocity().z()).isZero();
    assertThat(carried(RAW_IRON)).isEqualTo(1);
  }

  @Test
  void withoutSneakTheLineReelsAndLatchesOnTheFace() {
    learn(1);
    wall(10, "stone");
    bench.player.setFallDistance(5F);

    hook();
    bench.advance(5);
    assertThat(bench.player.velocity().z()).isGreaterThan(0D);

    bench.player.setOnGround(false);
    bench.player.teleport(new Loc(bench.world, 0.5D, EYE, 9.5D), TeleportCause.PLUGIN);
    bench.advance(2);

    assertThat(bench.player.fallDistance()).isZero();
    bench.player.setVelocity(bench.player.velocity().withY(-0.6D));
    bench.advance(1);
    assertThat(bench.player.velocity().y()).isGreaterThan(-0.6D);
  }

  @Test
  void aPlacedBlockCannotBeHooked() {
    learn(3);
    BlockRef ore = wall(10, "iron_ore");

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      hook();
      bench.advance(6);
    }

    assertThat(ore.type()).isEqualTo(IRON_ORE);
    assertThat(bench.player.velocity().z()).isZero();
  }

  @Test
  void aBlockedLineHooksNothing() {
    learn(3);
    BlockRef ore = wall(10, "iron_ore");
    bench.world.set(0, EYE, 6, "oak_planks");

    hook();
    bench.advance(6);

    assertThat(ore.type()).isEqualTo(IRON_ORE);
    assertThat(bench.player.velocity().z()).isZero();
  }

  @Test
  void anArrivalInsideAClaimIsRefused() {
    learn(1);
    wall(10, "stone");
    Protector deny = new DenySouthOf(6D);
    AdaptApi.protection().register(deny);
    try {
      hook();
      bench.advance(6);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(bench.player.velocity().z()).isZero();
  }

  @Test
  void skyrunnerGetsAChargeBackInTheAir() {
    learn(1);
    Skyrunner skyrunner = bench.upgrade("agility", Skyrunner.class, 1);
    wall(10, "stone");
    skyrunner.charges.put(bench.player.uuid(), 0);
    bench.player.setOnGround(false);

    hook();

    assertThat(skyrunner.charges.get(bench.player.uuid())).isEqualTo(1);
  }

  @Test
  void skyrunnerGetsNoChargeBackOnTheGround() {
    learn(1);
    Skyrunner skyrunner = bench.upgrade("agility", Skyrunner.class, 1);
    wall(10, "stone");
    skyrunner.charges.put(bench.player.uuid(), 0);
    bench.player.setOnGround(true);

    hook();

    assertThat(skyrunner.charges.get(bench.player.uuid())).isZero();
  }

  @Test
  void theCooldownBlocksASecondHookAndPaysDurability() {
    learn(1);
    BlockRef first = wall(10, "iron_ore");
    List<AdaptEffectEvent> lines = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_SEAM_HOOK);

    hook();
    bench.player.setSneaking(true);
    bench.advance(6);
    bench.player.setSneaking(false);
    bench.world.set(0, EYE, 10, "iron_ore");
    hook();

    assertThat(first.type()).isEqualTo(IRON_ORE);
    assertThat(lines).hasSize(1);
    assertThat(lines.getFirst().args().id("block", null)).isEqualTo(IRON_ORE);
    assertThat(pickaxe.damage()).isEqualTo(2);
    assertThat(bench.ready(bench.handler("pickaxe", "agility", AbilitySlot.THIRD, SeamHook.class))).isFalse();
  }

  @Test
  void nothingHooksWithoutAPickaxe() {
    learn(3);
    BlockRef ore = wall(10, "iron_ore");
    bench.player.holding(FakeItem.of("stick"));

    hook();

    assertThat(ore.type()).isEqualTo(IRON_ORE);
  }

  /** Refuses interaction south of a line. */
  private record DenySouthOf(double z) implements Protector {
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
      return check != ProtectionCheck.INTERACT || location == null || location.z() <= z;
    }
  }
}
