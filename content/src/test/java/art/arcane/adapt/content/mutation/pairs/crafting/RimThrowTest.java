package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Blocking, third ability: Rim Throw hurls the crafted shield as a rebounding disc. */
class RimThrowTest {
  private static final int FLIGHT = 24;

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theDiscHitsTwoCreaturesAtTheFirstLevelForFourEach() {
    learn(1);
    List<FakeLiving> line = line(4);
    marked(0);

    throwDisc();
    craft.bench.advance(FLIGHT + 2);

    assertThat(hit(line)).isEqualTo(2);
    assertThat(line.get(0).damageTaken()).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void theTopLevelChainsToFourCreaturesForEightEach() {
    learn(3);
    List<FakeLiving> line = line(5);
    marked(0);

    throwDisc();
    craft.bench.advance(FLIGHT + 2);

    assertThat(hit(line)).isEqualTo(4);
    assertThat(line.get(0).damageTaken()).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void theMasterworkBonusIsCapped() {
    RimThrow rim = learn(1);

    assertThat(rim.bonus(Forging.mark(FakeItem.tool("shield", 336), 80))).isCloseTo(2D, within(1.0E-6D));
    assertThat(rim.bonus(Forging.mark(FakeItem.tool("shield", 336), 1000))).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void aShieldCraftedWithTheAbilityCarriesTheCrafterMark() {
    learn(1);

    ItemRef result = craft.prepare(FakeItem.tool("shield", 336), Id.minecraft("shield"), CraftingBench.item("oak_planks"),
        CraftingBench.item("iron_ingot"), CraftingBench.item("oak_planks")).result();

    assertThat(Forging.craftedBy(result, craft.bench.player)).isTrue();
  }

  @Test
  void aShieldYouDidNotCraftIsNotThrown() {
    learn(3);
    List<FakeLiving> line = line(2);
    craft.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));

    throwDisc();
    craft.bench.advance(FLIGHT + 2);

    assertThat(hit(line)).isZero();
    assertThat(craft.bench.player.hasCooldown(BlockingShields.SHIELD)).isFalse();
  }

  @Test
  void theShieldCannotBlockInFlightCostsDurabilityAndComesBack() {
    learn(1);
    line(2);
    marked(10);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.RIM_THROW);

    throwDisc();

    assertThat(craft.bench.player.hasCooldown(BlockingShields.SHIELD)).isTrue();
    assertThat(craft.bench.player.inventory().offHand().damage()).isEqualTo(16);
    craft.bench.advance(FLIGHT + 2);
    assertThat(cues).anyMatch((AdaptEffectEvent cue) -> cue.args() != null && "caught".equals(cue.args().text("kind", "")));
  }

  @Test
  void theCooldownHoldsTheNextThrow() {
    learn(1);
    List<FakeLiving> line = line(1);
    marked(0);

    throwDisc();
    craft.bench.advance(FLIGHT + 2);
    craft.bench.player.setCooldown(BlockingShields.SHIELD, 0);
    throwDisc();
    craft.bench.advance(FLIGHT + 2);

    assertThat(line.get(0).damageTaken()).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void aPlayerWhereFightingIsProtectedIsNotHit() {
    learn(3);
    marked(0);
    FakePlayer other = craft.bench.platform.player("Other", 0.5D, 61D, 4.5D);
    Protector claim = new NoFighting();
    AdaptApi.protection().register(claim);
    try {
      throwDisc();
      craft.bench.advance(FLIGHT + 2);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(other.damageTaken()).isZero();
  }

  private RimThrow learn(int level) {
    return craft.ability(AbilitySlot.THIRD, level, RimThrow.class);
  }

  private void marked(int damage) {
    ItemRef shield = FakeItem.tool("shield", 336);
    shield.setDamage(damage);
    Forging.stamp(shield, craft.bench.player);
    craft.bench.player.inventory().setOffHand(shield);
  }

  private List<FakeLiving> line(int count) {
    List<FakeLiving> zombies = new ArrayList<>();
    for (int index = 0; index < count; index++) {
      zombies.add(MutationKit.zombie(craft.bench.world, 0.5D, 61D, 4.5D + index * 3D));
    }
    return zombies;
  }

  private static int hit(List<FakeLiving> zombies) {
    int hit = 0;
    for (FakeLiving zombie : zombies) {
      hit += zombie.damageTaken() > 0D ? 1 : 0;
    }
    return hit;
  }

  private void throwDisc() {
    craft.bench.player.setSneaking(true);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private static final class NoFighting implements Protector {
    @Override
    public String name() {
      return "nofighting";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVP;
    }
  }
}
