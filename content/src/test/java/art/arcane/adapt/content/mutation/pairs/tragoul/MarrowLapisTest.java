package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Enchanting, second ability: Marrow Lapis turns collected globes into lapis for enchants. */
class MarrowLapisTest {
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCollectedGlobePaysTwoLapisOfTheNextEnchant() {
    bench.ability("tragoul", "enchanting", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "enchanting", AbilitySlot.SECOND, MarrowLapis.class)).isNotNull();
    collect();

    enchant(2);
    bench.advance(2);

    assertThat(bench.count(LAPIS)).isEqualTo(2);
    enchant(2);
    bench.advance(2);
    assertThat(bench.count(LAPIS)).isEqualTo(2);
  }

  @Test
  void theTopLevelBanksSixLapisPerGlobe() {
    bench.ability("tragoul", "enchanting", AbilitySlot.SECOND, 3);
    collect();

    enchant(2);
    bench.advance(2);

    assertThat(bench.count(LAPIS)).isEqualTo(3);
    enchant(2);
    bench.advance(2);
    assertThat(bench.count(LAPIS)).isEqualTo(6);
    enchant(2);
    bench.advance(2);
    assertThat(bench.count(LAPIS)).isEqualTo(6);
  }

  @Test
  void aGlobeLeftOnTheGroundBanksNothing() {
    bench.ability("tragoul", "enchanting", AbilitySlot.SECOND, 3);
    bench.adapt.post(new EntityPickupItemEvent(bench.player, globe(), 0));

    enchant(2);
    bench.advance(2);

    assertThat(bench.count(LAPIS)).isZero();
  }

  private void collect() {
    FakeItemEntity globe = globe();
    globe.remove();
    bench.adapt.post(new EntityPickupItemEvent(bench.player, globe, 0));
  }

  private FakeItemEntity globe() {
    FakeItemEntity globe = bench.world.add(new FakeItemEntity(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D),
        FakeItem.of("snowball")));
    globe.data().set(TragoulBoneHarvest.GLOBE_KEY, (byte) 1);
    return globe;
  }

  private void enchant(int button) {
    bench.adapt.post(new EnchantItemEvent(bench.player, bench.world.blockAt(2, SignatureBench.Y, 0),
        FakeItem.tool("iron_sword", 250), button, Map.of(Id.minecraft("sharpness"), 1), 3));
  }
}
