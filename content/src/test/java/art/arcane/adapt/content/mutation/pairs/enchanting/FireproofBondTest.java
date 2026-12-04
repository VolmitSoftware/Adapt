package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Nether, second ability: Fireproof Bond keeps Soul Linked drops from burning. */
class FireproofBondTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aLinkedDropNearYouCannotBurn() {
    bench.ability("enchanting", "nether", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "nether", AbilitySlot.SECOND, FireproofBond.class)).isNotNull();

    assertThat(drop(true).isInvulnerable()).isTrue();
  }

  @Test
  void theFirstLevelCoversOneItemAMinuteAndTheTopThree() {
    bench.ability("enchanting", "nether", AbilitySlot.SECOND, 1);

    drop(true);

    assertThat(drop(true).isInvulnerable()).isFalse();
  }

  @Test
  void aLinkedDropFromYourOwnDeathCannotBurn() {
    bench.ability("enchanting", "nether", AbilitySlot.SECOND, 1);
    bench.player.setDead(true);

    assertThat(drop(true).isInvulnerable()).isTrue();
  }

  @Test
  void anUnlinkedDropBurnsAsUsual() {
    bench.ability("enchanting", "nether", AbilitySlot.SECOND, 3);

    assertThat(drop(false).isInvulnerable()).isFalse();
  }

  private ItemEntityRef drop(boolean linked) {
    ItemRef item = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 1);
    if (linked) {
      EnchantingSoulVault.link(item, "token");
    }
    ItemEntityRef entity = bench.world.createItemEntity(new Vec3(2.5D, SignatureBench.Y, 0.5D), item);
    bench.adapt.post(new ItemSpawnEvent(entity, entity.location()));
    return entity;
  }
}
