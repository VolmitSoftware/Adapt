package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Architect leading Golemancy, first ability: Stonebound raises a bound golem from any four blocks of one type. */
class StoneboundTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ArchitectRig rig;
  private GolemancyFixture golems;
  private OwnedWorld owned;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "golemancy", SkillGolemancy.class);
    golems = new GolemancyFixture(rig.bench);
    owned = new OwnedWorld();
    rig.bench.platform.items().hardness("obsidian", 50F, 1200F).hardness("cobblestone", 2F, 6F).hardness("deepslate", 3F, 6F);
  }

  @AfterEach
  void stop() {
    owned.close();
    golems.close();
    rig.close();
  }

  @Test
  void fourBlocksOfAnySolidTypeUnderAPumpkinRaiseABoundGolemWithNoCore() {
    rig.learn(AbilitySlot.FIRST, 1, Stonebound.class);
    List<BlockRef> frame = frame("obsidian", 5, 5);

    rig.place(5, Y + 2, 5, "carved_pumpkin");

    assertThat(golemBodies()).hasSize(1);
    assertThat(frame).allSatisfy((BlockRef block) -> assertThat(block.isAir()).isTrue());
    assertThat(rig.bench.world.blockAt(5, Y + 2, 5).isAir()).isTrue();
    verify(golems.registry).bind(any(PlayerRef.class), any(), any(), eq(GolemCoreType.BLANK));
  }

  @Test
  void healthArmorAndAttackFollowTheBlocksHeft() {
    Stonebound stonebound = rig.learn(AbilitySlot.FIRST, 1, Stonebound.class);

    Stonebound.Stats obsidian = stonebound.stats(Id.minecraft("obsidian"));
    Stonebound.Stats deepslate = stonebound.stats(Id.minecraft("deepslate"));
    Stonebound.Stats cobblestone = stonebound.stats(Id.minecraft("cobblestone"));

    assertThat(obsidian.health()).isCloseTo(140D, within(1D));
    assertThat(obsidian.armor()).isCloseTo(12D, within(0.5D));
    assertThat(cobblestone.health()).isCloseTo(100D, within(2D));
    assertThat(cobblestone.armor()).isLessThan(1D);
    assertThat(deepslate.health()).isGreaterThan(cobblestone.health()).isLessThan(obsidian.health());
    assertThat(obsidian.attack()).isGreaterThan(cobblestone.attack());
  }

  @Test
  void theBuiltGolemCarriesTheBlocksStats() {
    Stonebound stonebound = rig.learn(AbilitySlot.FIRST, 1, Stonebound.class);
    frame("obsidian", 5, 5);

    rig.place(5, Y + 2, 5, "carved_pumpkin");

    RigMob golem = golemBodies().get(0);
    assertThat(golem.maxHealth()).isCloseTo(stonebound.stats(Id.minecraft("obsidian")).health(), within(0.01D));
    assertThat(golem.attributeValue(Attributes.ARMOR)).isCloseTo(stonebound.stats(Id.minecraft("obsidian")).armor(), within(0.01D));
  }

  @Test
  void aDeadBuiltGolemDropsItsFourBodyBlocksAndNothingElse() {
    rig.learn(AbilitySlot.FIRST, 1, Stonebound.class);
    frame("obsidian", 5, 5);
    rig.place(5, Y + 2, 5, "carved_pumpkin");
    RigMob golem = golemBodies().get(0);
    List<ItemRef> drops = new ArrayList<>(List.of(new FakeItem(Id.minecraft("iron_ingot"), 4), new FakeItem(Id.minecraft("poppy"), 2)));

    EntityDeathEvent death = rig.bench.adapt.post(new EntityDeathEvent(golem, null, null, null, DamageCause.ENTITY_ATTACK, drops, 5));

    assertThat(death.drops()).hasSize(4).allSatisfy((ItemRef item) -> assertThat(item.type()).isEqualTo(Id.minecraft("obsidian")));
    assertThat(death.droppedExp()).isZero();
  }

  @Test
  void aRefusedBindKeepsTheBlocksAndLeavesNoGolem() {
    rig.learn(AbilitySlot.FIRST, 1, Stonebound.class);
    List<BlockRef> frame = frame("obsidian", 5, 5);
    golems.refuse(GolemRegistry.BindBlock.OWNER_DATA_UNAVAILABLE);

    rig.place(5, Y + 2, 5, "carved_pumpkin");

    assertThat(golemBodies()).isEmpty();
    assertThat(frame).allSatisfy((BlockRef block) -> assertThat(block.type()).isEqualTo(Id.minecraft("obsidian")));
    verify(golems.registry, never()).bind(any(), any(), any(), any());
    assertThat(rig.bench.player.actionBars()).isNotEmpty();
  }

  @Test
  void blocksYouDidNotPlaceDoNotFormAGolem() {
    rig.learn(AbilitySlot.FIRST, 1, Stonebound.class);
    rig.block(5, Y, 5, "obsidian");
    rig.block(5, Y + 1, 5, "obsidian");
    rig.block(4, Y + 1, 5, "obsidian");
    rig.block(6, Y + 1, 5, "obsidian");

    rig.place(5, Y + 2, 5, "carved_pumpkin");

    assertThat(golemBodies()).isEmpty();
  }

  @Test
  void blocksPlacedTooLongAgoDoNotFormAGolem() {
    rig.learn(AbilitySlot.FIRST, 1, Stonebound.class);
    frame("obsidian", 5, 5);

    rig.bench.advance(0);
    Stonebound.Config config = rig.bench.handler("architect", "golemancy", AbilitySlot.FIRST, Stonebound.class).getConfig();
    config.buildWindowMillis = -1L;
    rig.place(5, Y + 2, 5, "carved_pumpkin");

    assertThat(golemBodies()).isEmpty();
  }

  @Test
  void aMixedFrameDoesNotFormAGolem() {
    rig.learn(AbilitySlot.FIRST, 1, Stonebound.class);
    frame("obsidian", 5, 5);
    owned.own(rig.block(6, Y + 1, 5, "cobblestone"), rig.bench.player);

    rig.place(5, Y + 2, 5, "carved_pumpkin");

    assertThat(golemBodies()).isEmpty();
  }

  @Test
  void aClaimThatRefusesBreakingTheBlocksStopsTheBuild() {
    rig.learn(AbilitySlot.FIRST, 1, Stonebound.class);
    frame("obsidian", 5, 5);
    Protector claim = refusing(ProtectionCheck.BLOCK_BREAK, 5, Y + 1, 5);
    art.arcane.adapt.api.AdaptApi.protection().register(claim);
    try {
      rig.place(5, Y + 2, 5, "carved_pumpkin");
    } finally {
      art.arcane.adapt.api.AdaptApi.protection().unregister(claim);
    }

    assertThat(golemBodies()).isEmpty();
  }

  @Test
  void onlyOneGolemRisesEveryFiveSeconds() {
    rig.learn(AbilitySlot.FIRST, 3, Stonebound.class);
    frame("obsidian", 5, 5);
    rig.place(5, Y + 2, 5, "carved_pumpkin");
    frame("obsidian", 12, 12);

    rig.place(12, Y + 2, 12, "carved_pumpkin");

    assertThat(golemBodies()).hasSize(1);
  }

  @Test
  void theLevelsRaiseDamageReductionAndHealing() {
    rig.learn(AbilitySlot.FIRST, 1, Stonebound.class);
    frame("obsidian", 5, 5);
    rig.place(5, Y + 2, 5, "carved_pumpkin");
    RigMob golem = golemBodies().get(0);

    double low = hit(golem, 100D);
    rig.bench.kit.learn("architect", "golemancy", AbilitySlot.FIRST, 3);
    double high = hit(golem, 100D);

    assertThat(low).isCloseTo(90D, within(0.001D));
    assertThat(high).isCloseTo(75D, within(0.001D));
  }

  @Test
  void aBodyBlockHealsTheGolemByAShareOfItsHealthAndIsSpent() {
    rig.learn(AbilitySlot.FIRST, 3, Stonebound.class);
    frame("obsidian", 5, 5);
    rig.place(5, Y + 2, 5, "carved_pumpkin");
    RigMob golem = golemBodies().get(0);
    golem.setHealth(40D);
    rig.bench.player.holding(new FakeItem(Id.minecraft("obsidian"), 3));

    rig.bench.adapt.post(new PlayerInteractEntityEvent(rig.bench.player, golem, Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));

    assertThat(golem.health()).isCloseTo(40D + golem.maxHealth() * 0.35D, within(0.01D));
    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(2);
  }

  @Test
  void aStrangersBlockDoesNotHeal() {
    rig.learn(AbilitySlot.FIRST, 3, Stonebound.class);
    frame("obsidian", 5, 5);
    rig.place(5, Y + 2, 5, "carved_pumpkin");
    RigMob golem = golemBodies().get(0);
    golem.setHealth(40D);
    rig.bench.player.holding(new FakeItem(Id.minecraft("cobblestone"), 3));

    rig.bench.adapt.post(new PlayerInteractEntityEvent(rig.bench.player, golem, Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));

    assertThat(golem.health()).isEqualTo(40D);
  }

  private double hit(RigMob golem, double amount) {
    return rig.bench.adapt.post(new EntityDamageEvent(golem, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), amount,
        FinalDamage.IDENTITY)).damage();
  }

  /** The T of four {@code type} blocks the player placed, body at (x, Y, z), returned body last. */
  private List<BlockRef> frame(String type, int x, int z) {
    List<BlockRef> parts = new ArrayList<>();
    parts.add(rig.block(x + 1, Y + 1, z, type));
    parts.add(rig.block(x - 1, Y + 1, z, type));
    parts.add(rig.block(x, Y + 1, z, type));
    parts.add(rig.block(x, Y, z, type));
    for (BlockRef part : parts) {
      owned.own(part, rig.bench.player);
    }
    return parts;
  }

  private List<RigMob> golemBodies() {
    List<RigMob> found = new ArrayList<>();
    for (EntityRef entity : rig.bench.world.entities()) {
      if (entity instanceof RigMob mob && mob.isValid() && GolemancyFixture.IRON_GOLEM.equals(mob.type())) {
        found.add(mob);
      }
    }
    return found;
  }

  private Protector refusing(ProtectionCheck refused, int x, int y, int z) {
    return new Protector() {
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
        return check != refused || location.blockX() != x || location.blockY() != y || location.blockZ() != z;
      }
    };
  }
}
