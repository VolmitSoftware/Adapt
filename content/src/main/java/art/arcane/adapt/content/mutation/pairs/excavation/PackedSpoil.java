package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Excavation leading Crafting, first ability: your shovel's drops arrive already worked at their crafting yield: four
 * sand make a sandstone, four clay balls a clay block, mud with a wheat from your inventory packed mud from level 2,
 * and gravel sometimes comes out as flint. Partial batches wait for the next dig, and come back as sand and clay balls
 * when you leave, lose the ability or Adapt stops.
 */
public final class PackedSpoil extends PairAbility<PackedSpoil.Config> {
  private static final Id SAND = Id.minecraft("sand");
  private static final Id CLAY_BALL = Id.minecraft("clay_ball");
  private static final Id MUD = Id.minecraft("mud");
  private static final Id GRAVEL = Id.minecraft("gravel");
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final long MERGE_TICKS = 10L;
  private final Map<UUID, Map<Id, Integer>> batches = new ConcurrentHashMap<>();

  public PackedSpoil(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sandstone"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= getConfig().mudLevel ? "1" : "0", 1);
    statLore(v, "1 / " + byLevel(getConfig().flintOneInByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      giveBack(player, batches.remove(player.uuid()));
      return;
    }
    if (ItemKinds.isShovel(player.inventory().mainHand()) && !e.items().isEmpty()) {
      fire(player, null, e.block().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    giveBack(e.player(), batches.remove(e.player().uuid()));
  }

  @Override
  public void unregister() {
    for (UUID id : new ArrayList<>(batches.keySet())) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      Map<Id, Integer> batch = batches.remove(id);
      if (player != null && player.isOnline()) {
        giveBack(player, batch);
      }
    }
    super.unregister();
  }

  /** Hands a partial batch back as the sand and clay balls it was made of. */
  private static void giveBack(PlayerRef player, @Nullable Map<Id, Integer> batch) {
    if (batch == null) {
      return;
    }
    for (Map.Entry<Id, Integer> held : batch.entrySet()) {
      if (held.getValue() <= 0) {
        continue;
      }
      for (ItemRef left : player.inventory().addItem(AdaptApi.platform().host().items().create(held.getKey(), held.getValue()))) {
        player.world().dropItemNaturally(player.location().position(), left);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Map<Id, Integer> batch = batches.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    boolean worked = false;
    for (ItemEntityRef drop : new ArrayList<>(e.items())) {
      ItemRef item = drop.item();
      Id type = item.type();
      Id result = null;
      int amount = item.amount();
      if (SAND.equals(type) || CLAY_BALL.equals(type)) {
        int total = batch.getOrDefault(type, 0) + amount;
        batch.put(type, total % 4);
        if (total / 4 > 0) {
          result = SAND.equals(type) ? Id.minecraft("sandstone") : Id.minecraft("clay");
          amount = total / 4;
        }
        e.items().remove(drop);
        drop.remove();
        worked = true;
      } else if (MUD.equals(type) && use.level() >= getConfig().mudLevel
          && player.inventory().contains(WHEAT, amount)) {
        player.inventory().removeItem(WHEAT, amount);
        result = Id.minecraft("packed_mud");
      } else if (GRAVEL.equals(type)
          && ThreadLocalRandom.current().nextInt(byLevel(getConfig().flintOneInByLevel, use.level())) == 0) {
        result = Id.minecraft("flint");
      }
      if (result == null) {
        continue;
      }
      worked = true;
      ItemRef made = AdaptApi.platform().host().items().create(result, amount);
      if (ExcavationFidelity.flies()) {
        ItemRef parts = item.copy();
        if (SAND.equals(type) || CLAY_BALL.equals(type)) {
          parts.setAmount(Math.min(64, amount * 4));
        }
        if (e.items().contains(drop)) {
          e.items().remove(drop);
          drop.remove();
        }
        mergeInFlight(player, e.block().center(), parts, made);
        continue;
      }
      if (e.items().contains(drop)) {
        drop.setItem(made);
      } else {
        e.block().world().dropItemNaturally(e.block().center().position(), made);
      }
    }
    return worked ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** The raw drops fly up toward the player, close into the worked item halfway, and the worked item flies in. */
  private void mergeInFlight(PlayerRef player, Loc from, ItemRef parts, ItemRef made) {
    Loc eye = player.eyeLocation();
    Loc meet = new Loc(from.world(), (from.x() + eye.x()) / 2D, Math.max(from.y(), eye.y()) + 0.6D,
        (from.z() + eye.z()) / 2D, 0F, 0F);
    ExcavationFidelity.flyTo(parts, from, meet, null);
    AdaptApi.scheduler().runEntity(player, () -> {
      ExcavationFidelity.cue(this, meet, "spoil_merge", FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter ignored) -> {
          });
      if (!ExcavationFidelity.pocket(player, made, meet, Sounds.ENTITY_ITEM_PICKUP)) {
        for (ItemRef left : player.inventory().addItem(made)) {
          player.world().dropItemNaturally(player.location().position(), left);
        }
      }
    }, MERGE_TICKS);
  }

  @ConfigDescription("Shovel drops arrive worked: sandstone, clay, packed mud and flint.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which mud packs with a wheat from your inventory.", impact = "Lower values pack mud sooner; above 3 turns it off.")
    int mudLevel = 2;
    @ConfigDoc(value = "One gravel drop in this many comes out as flint at levels 1, 2 and 3.", impact = "Lower values give more flint.")
    int[] flintOneInByLevel = {4, 3, 2};
  }
}
