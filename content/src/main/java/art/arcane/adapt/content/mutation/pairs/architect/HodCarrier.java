package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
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
 * Architect leading Taming, first ability: when Supply Line has nothing left to refill your last block, your nearest
 * donkey, mule or llama walks over so you can restock from its packs. Chested animals answer first.
 */
public final class HodCarrier extends PairAbility<HodCarrier.Config> {
  private static final Set<String> PACK_ANIMALS = Set.of("donkey", "mule", "llama", "trader_llama");

  public HodCarrier(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chest"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    ItemRef hand = e.itemInHand();
    PlayerRef player = e.player();
    if (e.isCancelled() || hand == null || hand.isEmpty() || hand.amount() > 1 || getActiveLevel(player) <= 0) {
      return;
    }
    ArchitectSupplyLine supply = ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class);
    if (supply == null || Parents.level(supply, player) <= 0) {
      return;
    }
    Hand slot = e.hand();
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef now = player.inventory().hand(slot);
      if (player.isOnline() && (now == null || now.isEmpty())) {
        fire(player, null, player.location(), false);
      }
    }, getConfig().waitTicks);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    MobRef carrier = carrier(player, byLevel(getConfig().reachByLevel, use.level()));
    if (carrier == null) {
      return Outcome.MISSED;
    }
    carrier.pathTo(player.location(), getConfig().walkSpeed);
    fx(carrier.location().add(0D, 1.2D, 0D), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player)
        .particle(Particles.HAPPY_VILLAGER, 6, 0.4D, 0.4D, 0.4D, 0D, 0D)
        .sound(Sounds.ENTITY_HORSE_BREATHE, 0.7F, 1.1F);
    return Outcome.INSTANT;
  }

  /** The nearest owned pack animal within {@code reach} not already beside the player; chested ones first. */
  private @Nullable MobRef carrier(PlayerRef player, double reach) {
    Loc at = player.location();
    AnimalOps animals = AdaptApi.platform().host().animals();
    List<EntityRef> near = player.world().entitiesIn(Box.around(at.position(), reach, reach, reach),
        (EntityRef entity) -> entity instanceof MobRef && PACK_ANIMALS.contains(entity.type().path())
            && entity.type().isMinecraft() && TamePets.isOwnedPet(entity, player.uuid()));
    MobRef best = null;
    double bestScore = Double.MAX_VALUE;
    double beside = getConfig().besideDistance * getConfig().besideDistance;
    for (EntityRef entity : near) {
      double distance = entity.location().distanceSquared(at);
      if (distance > reach * reach) {
        continue;
      }
      if (distance <= beside) {
        return null;
      }
      double score = animals.carriesChest(entity) ? distance : distance + (reach * reach * 4D);
      if (score < bestScore) {
        bestScore = score;
        best = (MobRef) entity;
      }
    }
    return best;
  }

  @ConfigDescription("When Supply Line cannot refill your last block, your nearest donkey, mule or llama walks over.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to the farthest pack animal that answers at levels 1, 2 and 3.", impact = "Higher values call animals from farther away.")
    double[] reachByLevel = {8D, 16D, 24D};
    @ConfigDoc(value = "Blocks within which an animal already counts as beside you, so none is called.", impact = "Higher values call less often.")
    double besideDistance = 3D;
    @ConfigDoc(value = "Walking speed of the called animal, as a pathfinding multiplier.", impact = "Higher values bring it sooner.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Ticks to wait after the placement, so Supply Line refills first.", impact = "Keep it above Supply Line's 1 tick.")
    long waitTicks = 3L;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
