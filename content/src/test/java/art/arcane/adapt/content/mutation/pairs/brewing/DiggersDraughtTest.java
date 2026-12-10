package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Excavation, third ability: Digger's Draught makes every shovel dig carve Tunneler's plane. */
class DiggersDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillExcavation.class, SkillHunter.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void afterYourHasteBrewAPlainDigCarvesExtraBlocks() {
    bench.ability("brewing", "excavation", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "excavation", AbilitySlot.THIRD, DiggersDraught.class);
    bench.player.holding(FakeItem.tool("iron_shovel", 250));
    BrewTestKit.drink(bench, haste());

    dig();

    assertThat(dirtLeft()).isLessThan(24);
  }

  @Test
  void aBrewWithoutHasteLeavesDiggingAlone() {
    bench.ability("brewing", "excavation", AbilitySlot.THIRD, 3);
    bench.player.holding(FakeItem.tool("iron_shovel", 250));
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    dig();

    assertThat(dirtLeft()).isEqualTo(24);
  }

  @Test
  void drinkingWithoutAShovelDoesNothing() {
    bench.ability("brewing", "excavation", AbilitySlot.THIRD, 3);
    BrewTestKit.drink(bench, haste());
    bench.player.holding(FakeItem.tool("iron_shovel", 250));

    dig();

    assertThat(dirtLeft()).isEqualTo(24);
  }

  @Test
  void theLidOverAnotherPlayersGoToGroundPitCarvesNothing() {
    bench.ability("brewing", "excavation", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "excavation", AbilitySlot.THIRD, DiggersDraught.class);
    FakePlayer hunter = bench.platform.player("Hunter", 0.5D, SignatureBench.Y, 3.5D);
    hunter.setFoodLevel(20);
    MutationKit hunterKit = new MutationKit(bench.adapt, bench.adapt.join(hunter));
    hunterKit.mutate("hunter", "excavation");
    hunterKit.learn("hunter", "excavation", AbilitySlot.FIRST, 1);
    bench.player.holding(FakeItem.tool("iron_shovel", 250));
    BrewTestKit.drink(bench, haste());
    for (int x = -2; x <= 2; x++) {
      for (int y = SignatureBench.Y - 2; y <= SignatureBench.Y + 2; y++) {
        bench.world.set(x, y, 3, y >= SignatureBench.Y && x == 0 ? "air" : "dirt");
      }
    }
    bench.world.set(0, SignatureBench.Y - 3, 3, "stone");
    bench.adapt.post(new EntityDamageEvent(hunter, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 2D,
        FinalDamage.IDENTITY));
    int before = dirtLeft();

    BlockBreakEvent mined = bench.breakBlock(bench.world.blockAt(0, SignatureBench.Y, 3));
    bench.advance(20);

    assertThat(mined.isCancelled()).isTrue();
    assertThat(dirtLeft()).isEqualTo(before);
  }

  private ItemRef haste() {
    return BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(BrewTestKit.HASTE, 1200, 0));
  }

  private void dig() {
    for (int x = -2; x <= 2; x++) {
      for (int y = SignatureBench.Y - 2; y <= SignatureBench.Y + 2; y++) {
        bench.world.set(x, y, 3, "dirt");
      }
    }
    bench.breakBlock(bench.world.blockAt(0, SignatureBench.Y, 3));
    bench.world.set(0, SignatureBench.Y, 3, "air");
    bench.advance(20);
  }

  private int dirtLeft() {
    int left = 0;
    for (int x = -2; x <= 2; x++) {
      for (int y = SignatureBench.Y - 2; y <= SignatureBench.Y + 2; y++) {
        left += bench.world.blockAt(x, y, 3).type().equals(Id.minecraft("dirt")) ? 1 : 0;
      }
    }
    return left;
  }
}
