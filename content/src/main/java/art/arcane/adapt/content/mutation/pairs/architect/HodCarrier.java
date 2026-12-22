package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInRig;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * Architect leading Taming, first ability: when your last block runs out, your chested donkey, mule or llama nearby
 * restocks your hand from its packs with the same block.
 */
public final class HodCarrier extends PairAbility<HodCarrier.Config> {
  private static final Set<String> PACK_ANIMALS = Set.of("donkey", "mule", "llama", "trader_llama");

  public HodCarrier(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chest"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().blocksByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    ItemRef hand = e.itemInHand();
    PlayerRef player = e.player();
    if (e.isCancelled() || e.hand() != Hand.MAIN_HAND || hand == null || hand.isEmpty() || hand.amount() > 1
        || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef template = hand.copyWithAmount(1);
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef now = player.inventory().mainHand();
      if (player.isOnline() && (now == null || now.isEmpty())) {
        fire(player, null, player.location(), false, new Restock(template));
      }
    }, getConfig().waitTicks);
  }

  /** The block that ran out. */
  private record Restock(ItemRef template) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Restock restock = context(Restock.class);
    PlayerRef player = use.player();
    if (restock == null) {
      return Outcome.MISSED;
    }
    ItemRef template = restock.template();
    EntityRef carrier = carrier(player, byLevel(getConfig().reachByLevel, use.level()), template);
    InventoryRef pack = carrier == null ? null : AdaptApi.platform().host().animals().packInventory(carrier);
    if (pack == null) {
      return Outcome.MISSED;
    }
    int most = byLevel(getConfig().blocksByLevel, use.level());
    HandTopUp.later(player, template, (int room) -> {
      int taken = HandTopUp.pull(pack, template, Math.min(most, room));
      if (taken > 0) {
        haul(player, carrier, template, taken);
      }
      return taken;
    });
    return Outcome.INSTANT;
  }

  /** The animal calls and a few of the {@code moved} blocks fly from its chest pack to the player's main hand. */
  private void haul(PlayerRef player, EntityRef carrier, ItemRef template, int moved) {
    Loc flank = flank(carrier);
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND).add(0D, -0.1D, 0D);
    int count = flown(moved);
    int travel = travel(flank.position().distance(hand.position()));
    Id voice = voice(carrier.type());
    FxArgs args = FxArgs.builder().id("species", carrier.type()).id("item", template.type()).integer("count", count)
        .integer("travel", travel).entity("player", player.uuid()).vector("to", hand.position()).build();
    cue(flank, new FxCue(ArchitectDeclarations.Cues.HOD_CALL, args), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
        (FxEmitter fallback) -> fallback.sound(voice, 0.5F, 1F));
    FlyInRig.fly(this, template.copyWithAmount(1), flank, player,
        new FlyInSpec(count, travel, 0.6D, Sounds.ITEM_BUNDLE_INSERT), player, DisplayRig::fallbackViewer);
  }

  /** The chest flank of a pack animal: 0.9 up and half a block to its side. */
  static Loc flank(EntityRef carrier) {
    Loc at = carrier.location();
    double yaw = Math.toRadians(at.yaw());
    return at.add(-Math.cos(yaw) * 0.5D, 0.9D, -Math.sin(yaw) * 0.5D);
  }

  /** How many blocks are seen flying for {@code moved} restocked: one per 16, at least one, at most four. */
  static int flown(int moved) {
    return Math.max(1, Math.min(4, (moved + 15) / 16));
  }

  /** Flight ticks over {@code distance} blocks: a tick a block, between 8 and 20. */
  static int travel(double distance) {
    return (int) Math.max(8L, Math.min(20L, Math.round(distance)));
  }

  /** The pack animal's own call: a llama's for llamas and trader llamas, a mule's for mules, else a donkey's. */
  static Id voice(Id species) {
    return switch (species.path()) {
      case "llama", "trader_llama" -> Id.minecraft("entity.llama.ambient");
      case "mule" -> Id.minecraft("entity.mule.ambient");
      default -> Id.minecraft("entity.donkey.ambient");
    };
  }

  /** The nearest pack animal the player owns within {@code reach} whose chest holds blocks like {@code template}. */
  private static @Nullable EntityRef carrier(PlayerRef player, double reach, ItemRef template) {
    Loc at = player.location();
    AnimalOps animals = AdaptApi.platform().host().animals();
    List<EntityRef> near = player.world().entitiesIn(Box.around(at.position(), reach, reach, reach),
        (EntityRef entity) -> PACK_ANIMALS.contains(entity.type().path()) && entity.type().isMinecraft()
            && TamePets.isOwnedPet(entity, player.uuid()));
    EntityRef best = null;
    double bestDistance = reach * reach;
    for (EntityRef entity : near) {
      double distance = entity.location().distanceSquared(at);
      InventoryRef pack = distance <= bestDistance ? animals.packInventory(entity) : null;
      if (pack != null && HandTopUp.stored(pack, template)) {
        best = entity;
        bestDistance = distance;
      }
    }
    return best;
  }

  @ConfigDescription("When your last block runs out, your chested donkey, mule or llama restocks your hand from its packs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to the farthest pack animal that restocks you at levels 1, 2 and 3.", impact = "Higher values reach animals farther away.")
    double[] reachByLevel = {8D, 16D, 24D};
    @ConfigDoc(value = "Most blocks one restock brings at levels 1, 2 and 3.", impact = "Higher values refill more of the stack.")
    int[] blocksByLevel = {16, 32, 64};
    @ConfigDoc(value = "Ticks to wait after the placement, so Supply Line refills first.", impact = "Keep it above Supply Line's 1 tick.")
    long waitTicks = 3L;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
