package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Steps the Discovery ability tests share. */
final class DiscoveryBench {
  private static final Set<Id> CUE = Set.of(Id.minecraft("block.lodestone.hit"), Id.minecraft("item.spyglass.use"),
      Id.minecraft("item.spyglass.stop_using"), Id.minecraft("entity.item_frame.rotate_item"));

  private DiscoveryBench() {
  }

  /** Sets a parent adaptation of {@code skill} to {@code level}, as if learned. */
  static Adaptation<?> learn(SignatureBench bench, String skill, Id adaptation, int level) {
    Adaptation<?> parent = bench.registry.getAdaptation(adaptation);
    bench.profile.getData().getSkillLine(skill).setAdaptation(parent, level);
    return parent;
  }

  /** A sneaking right click with the compass in the main hand, as a Cartographer Pulse is sent. */
  static void pulse(SignatureBench bench) {
    bench.player.holding(new FakeItem(Id.minecraft("compass"), 1));
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** Whether the pair's sound cue played: a Discovery ability landed. */
  static boolean cued(SignatureBench bench) {
    for (Id sound : bench.player.heardSounds()) {
      if (CUE.contains(sound)) {
        return true;
      }
    }
    return false;
  }

  /** Items of every type in the player's inventory. */
  static int carried(SignatureBench bench) {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty()) {
        count += item.amount();
      }
    }
    return count;
  }

  /** The last brush stroke on a suspicious sand block at {@code (x, y, z)}, turning it into sand. */
  static void finishBrush(SignatureBench bench, int x, int y, int z) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("suspicious_sand"));
    bench.adapt.post(new BlockBrushEvent(bench.player, bench.world.blockAt(x, y, z), FakeBlockState.of("sand")));
  }

  /** A left click taking {@code result} out of a crafting grid that held {@code matrix}. */
  static CraftItemEvent craft(SignatureBench bench, ItemRef result, List<ItemRef> matrix) {
    return bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty(), Id.minecraft(result.type().path()),
        CraftItemEvent.RecipeKind.SHAPED, matrix));
  }

  /** A right click into the air with the item in the main hand. */
  static PlayerInteractEvent use(SignatureBench bench) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** Marks the first-visit record of {@code name} as seeded, so the next check sees the current biome as new. */
  static void seeded(SignatureBench bench, String name) {
    PlayerApi.profile(bench.profile).addStat("discovery.pairs." + name + ".seeded", 1);
  }

  /** A 15 damage hit on the 20 health bench player, deep enough to set off Experimental Resistance. */
  static EntityDamageEvent nearlyFatal(SignatureBench bench) {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 15D,
        FinalDamage.IDENTITY));
  }

  /** The effects of the cue {@code discovery/<name>} posted from now on, cues and attachments alike. */
  static List<AdaptEffectEvent> cues(SignatureBench bench, String name) {
    Id cue = Id.adapt("discovery/" + name);
    List<AdaptEffectEvent> cues = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if ((event.type() == AdaptEffectEvent.Type.CUE || event.type() == AdaptEffectEvent.Type.ATTACH) && cue.equals(event.cue())) {
        cues.add(event);
      }
    });
    return cues;
  }
}
